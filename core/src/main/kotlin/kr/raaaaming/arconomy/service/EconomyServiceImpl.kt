package kr.raaaaming.arconomy.service

import kr.raaaaming.arconomy.api.model.CurrencyUnit
import kr.raaaaming.arconomy.api.service.EconomyService
import kr.raaaaming.arconomy.component.CacheComponent
import kr.raaaaming.arconomy.component.CurrencyComponent
import kr.raaaaming.arconomy.component.DatabaseComponent
import java.util.UUID

class EconomyServiceImpl(
    private val databaseComponent: DatabaseComponent,
    private val currencyComponent: CurrencyComponent,
    private val cacheComponent: CacheComponent
) : EconomyService {

    override fun getBalance(uuid: UUID): Long {
        cacheComponent.get(uuid)?.let { return it }
        val currencies = currencyComponent.getCurrencies()
        val distribution = databaseComponent.getBalance(uuid, currencies) ?: return 0L
        val base = currencyComponent.toBaseUnits(distribution)
        cacheComponent.put(uuid, base)
        return base
    }

    override fun set(uuid: UUID, amount: Long) {
        require(amount >= 0) { "잔액은 음수가 될 수 없습니다" }
        cacheComponent.put(uuid, amount)
    }

    override fun add(uuid: UUID, amount: Long): Long {
        require(amount >= 0) { "추가 금액은 음수가 될 수 없습니다" }
        val newBalance = getBalance(uuid) + amount
        cacheComponent.put(uuid, newBalance)
        return newBalance
    }

    override fun remove(uuid: UUID, amount: Long): Long {
        require(amount >= 0) { "차감 금액은 음수가 될 수 없습니다" }
        val newBalance = (getBalance(uuid) - amount).coerceAtLeast(0L)
        cacheComponent.put(uuid, newBalance)
        return newBalance
    }

    override fun delete(uuid: UUID) {
        cacheComponent.invalidate(uuid)
        databaseComponent.deleteBalance(uuid)
    }

    override fun format(amount: Long): String = currencyComponent.format(amount)

    override fun getCurrencies(): List<CurrencyUnit> = currencyComponent.getCurrencies()

    /**
     * 더티 캐시를 DB 에 플러시. 주기적 스케줄러 및 서버 종료 시 호출.
     * 내부 전용 — EconomyService 인터페이스에 노출되지 않음.
     */
    internal fun flush() {
        val dirty = cacheComponent.drainDirty()
        if (dirty.isEmpty()) return
        val currencies = currencyComponent.getCurrencies()
        val distributions = dirty.mapValues { (_, base) -> currencyComponent.distribute(base) }
        databaseComponent.batchUpsertBalances(distributions, currencies)
    }
}
