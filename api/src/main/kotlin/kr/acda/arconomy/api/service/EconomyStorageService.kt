package kr.acda.arconomy.api.service

import java.util.UUID

/**
 * ARConomy 의 돈 데이터(잔액 영속 계층)를 외부 모듈에 공개하는 서비스.
 *
 * [EconomyService] 가 캐시·분배·포맷을 포함한 "비즈니스" API 라면, 이 인터페이스는
 * 잔액을 DB(ARCPosed SQLite) 에 즉시 영속하는 저수준 영속 API 다.
 * 다른 모듈이 잔액 데이터를 백업/집계/배치 처리 등에 쓰려고 할 때 사용한다.
 *
 * 모든 금액은 최소 단위(value=1 화폐) 기준의 Long.
 *
 * 사용 예:
 *   val storage = context.api.serviceRegistry.require(EconomyStorageService::class)
 *   val all = storage.readAll()                 // 전체 플레이어 잔액 스냅샷
 *   storage.write(player.uniqueId, 1500L)        // 즉시 DB 반영
 *
 * 일관성: 이 API 는 [EconomyService] 의 인메모리 캐시와 동기화된다. 쓰기는 DB 와 캐시를
 *         함께 갱신하고, 읽기는 아직 플러시되지 않은 캐시 값을 우선 반영하므로 두 API 를
 *         같은 UUID 에 섞어 써도 값이 덮어써지거나 stale 하게 읽히지 않는다. 다만 가감산·
 *         포맷이 필요한 일반 로직은 여전히 [EconomyService] 를 쓰는 편이 편리하다.
 */
interface EconomyStorageService {

    /** DB 에 저장된 잔액(최소 단위)을 조회. 행이 없으면 0. */
    fun read(uuid: UUID): Long

    /** 잔액(최소 단위)을 DB 에 즉시 기록(없으면 삽입, 있으면 갱신). amount 는 0 이상. */
    fun write(uuid: UUID, amount: Long)

    /** 여러 플레이어 잔액을 한 트랜잭션으로 일괄 기록. */
    fun writeAll(balances: Map<UUID, Long>)

    /** 플레이어 행을 DB 에서 삭제. */
    fun delete(uuid: UUID)

    /** 저장된 모든 플레이어 잔액(최소 단위) 스냅샷. */
    fun readAll(): Map<UUID, Long>
}
