package kr.acda.arconomy.service

import kr.acda.arconomy.api.model.CurrencyUnit
import kr.acda.arconomy.api.service.EconomyService
import kr.acda.arconomy.component.CacheComponent
import kr.acda.arconomy.component.CurrencyComponent
import kr.acda.arconomy.component.DatabaseComponent
import java.util.UUID

class EconomyServiceImpl(
    private val databaseComponent: DatabaseComponent,
    private val currencyComponent: CurrencyComponent,
    private val cacheComponent: CacheComponent
) : EconomyService {

    override fun getBalance(uuid: UUID): Long {
        cacheComponent.get(uuid)?.let { return it }
        // 잔액은 이미 최소 단위로 저장되므로 분배/합산 변환이 필요 없다.
        val base = databaseComponent.getBalance(uuid) ?: return 0L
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
     * 더티 캐시를 DB 에 플러시. 잔액은 최소 단위로 그대로 저장.
     * 주기 스케줄러 및 서버 종료 시 호출. EconomyService 인터페이스엔 노출되지 않음.
     */
    internal fun flush() {
        val dirty = cacheComponent.drainDirty()
        if (dirty.isEmpty()) return
        databaseComponent.batchUpsertBalances(dirty)
    }
}
