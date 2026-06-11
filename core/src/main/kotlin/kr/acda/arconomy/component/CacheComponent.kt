package kr.acda.arconomy.component

import kr.acda.arccore.api.di.ArcComponent
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * 플레이어 잔액 인메모리 캐시.
 *
 * - 읽기: ConcurrentHashMap → 잠금 없이 읽기 가능
 * - 쓰기: dirty set 에 UUID 추가 → 주기적 플러시 시 DB 반영
 * - 플러시: drainDirty() 로 더티 데이터를 원자적으로 추출
 */
@ArcComponent
class CacheComponent : AutoCloseable {

    private val cache = ConcurrentHashMap<UUID, Long>()
    private val dirty: MutableSet<UUID> = Collections.synchronizedSet(mutableSetOf())

    fun get(uuid: UUID): Long? = cache[uuid]

    fun put(uuid: UUID, amount: Long) {
        cache[uuid] = amount
        dirty.add(uuid)
    }

    fun invalidate(uuid: UUID) {
        cache.remove(uuid)
        dirty.remove(uuid)
    }

    fun invalidateAll() {
        cache.clear()
        dirty.clear()
    }

    /**
     * 더티 항목을 원자적으로 추출하고 캐시 스냅샷을 반환.
     * 이후 호출에서 동일 항목이 중복 플러시 되지 않도록 dirty set 을 즉시 초기화.
     */
    fun drainDirty(): Map<UUID, Long> {
        val snapshot: Set<UUID> = synchronized(dirty) {
            dirty.toHashSet().also { dirty.clear() }
        }
        return snapshot.mapNotNull { uuid ->
            cache[uuid]?.let { uuid to it }
        }.toMap()
    }

    val size: Int get() = cache.size

    /**
     * 현재 캐시에 올라온 모든 잔액의 스냅샷.
     * DB 스냅샷 위에 덮어쓰면(아직 플러시 안 된 dirty 값 포함) 일관된 전체 잔액을 얻는다.
     */
    fun snapshot(): Map<UUID, Long> = HashMap(cache)

    override fun close() = invalidateAll()
}
