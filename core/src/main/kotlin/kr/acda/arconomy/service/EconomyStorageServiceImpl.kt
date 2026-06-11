package kr.acda.arconomy.service

import kr.acda.arconomy.api.service.EconomyStorageService
import kr.acda.arconomy.component.CacheComponent
import kr.acda.arconomy.component.DatabaseComponent
import java.util.UUID

/**
 * [EconomyStorageService] 구현.
 *
 * DB 에 즉시 영속하면서도 [EconomyService][kr.acda.arconomy.api.service.EconomyService]
 * 의 인메모리 캐시와 일관성을 유지한다. 쓰기는 DB 와 캐시를 함께 갱신하고, 읽기는 아직
 * 플러시되지 않은 dirty 캐시 값을 우선 반영한다. 따라서 두 API 를 같은 UUID 에 섞어 써도
 * 플러시 타이밍 때문에 값이 덮어써지거나 stale 하게 읽히지 않는다.
 *
 * onEnable() 에서 ServiceRegistry 에 등록되어 외부 모듈이 require() 로 가져다 쓴다.
 */
class EconomyStorageServiceImpl(
    private val databaseComponent: DatabaseComponent,
    private val cacheComponent: CacheComponent
) : EconomyStorageService {

    /** 캐시에 올라와 있으면 그 값(아직 미플러시 dirty 포함), 없으면 DB. */
    override fun read(uuid: UUID): Long =
        cacheComponent.get(uuid) ?: databaseComponent.getBalance(uuid) ?: 0L

    override fun write(uuid: UUID, amount: Long) {
        require(amount >= 0) { "잔액은 음수가 될 수 없습니다" }
        // DB 먼저 영속(실패 시 캐시는 건드리지 않음) → 캐시 갱신으로 EconomyService 와 일치.
        databaseComponent.upsertBalance(uuid, amount)
        cacheComponent.put(uuid, amount)
    }

    override fun writeAll(balances: Map<UUID, Long>) {
        balances.values.forEach { require(it >= 0) { "잔액은 음수가 될 수 없습니다" } }
        databaseComponent.batchUpsertBalances(balances)
        balances.forEach { (uuid, amount) -> cacheComponent.put(uuid, amount) }
    }

    override fun delete(uuid: UUID) {
        cacheComponent.invalidate(uuid)
        databaseComponent.deleteBalance(uuid)
    }

    /** DB 전체 스냅샷 위에 캐시(미플러시 dirty 포함)를 덮어써 일관된 전체 잔액 반환. */
    override fun readAll(): Map<UUID, Long> =
        databaseComponent.readAllBalances() + cacheComponent.snapshot()
}
