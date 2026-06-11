package kr.acda.arconomy.component

import kr.acda.arccore.api.di.ArcComponent
import kr.acda.arconomy.api.model.CurrencyUnit
import kr.acda.arconomy.persistence.CurrencyMeta
import kr.acda.arconomy.persistence.PlayerBalance
import kr.arcadia.arcposed.service.SqliteDatabase
import kr.arcadia.arcposed.service.SqliteStorageService
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update
import java.util.UUID

/**
 * 데이터 접근 레이어. 더 이상 자체 JDBC 연결을 열지 않고, ARCPosed 의
 * [SqliteStorageService] 가 연 [SqliteDatabase] 핸들 위에서 Exposed DSL 로 동작한다.
 *
 * 잔액은 최소 단위(base) 하나의 [PlayerBalance.amount] 로 저장한다. 화폐별 분배/합산은
 * [CurrencyComponent] 가 담당하므로 화폐 체계가 바뀌어도 컬럼/스키마는 그대로다.
 *
 * 트랜잭션·스레드 컨텍스트·커밋/롤백은 ARCPosed 의 transaction { } 이 처리한다.
 */
@ArcComponent
class DatabaseComponent(private val storage: SqliteStorageService) {

    @Volatile
    private lateinit var db: SqliteDatabase

    /** ARCPosed 로 economy 파일을 열고 두 테이블 스키마를 보장한다. */
    fun open() {
        db = storage.open("economy", PlayerBalance, CurrencyMeta)
    }

    // ── 화폐 메타 ────────────────────────────────────────────────────────────

    fun readCurrencyMeta(): List<CurrencyUnit> = db.transaction {
        CurrencyMeta.selectAll()
            .map {
                CurrencyUnit(
                    name = it[CurrencyMeta.name],
                    value = it[CurrencyMeta.value],
                    sortOrder = it[CurrencyMeta.sortOrder]
                )
            }
            .sortedBy { it.sortOrder }
    }

    /** 화폐 메타를 통째로 교체(전체 삭제 후 재삽입). 한 트랜잭션으로 처리. */
    fun replaceCurrencyMeta(currencies: List<CurrencyUnit>) = db.transaction {
        CurrencyMeta.deleteWhere { CurrencyMeta.name neq "" }  // 전체 삭제
        currencies.forEach { c ->
            CurrencyMeta.insert {
                it[name] = c.name
                it[value] = c.value
                it[sortOrder] = c.sortOrder
            }
        }
    }

    /** 최초 스키마 세팅: 테이블은 open() 에서 보장되므로 메타만 채운다. */
    fun initializeSchema(currencies: List<CurrencyUnit>) {
        replaceCurrencyMeta(currencies)
    }

    // ── 잔액 ────────────────────────────────────────────────────────────────

    /** 단일 잔액(최소 단위) 조회. 행 없으면 null. */
    fun getBalance(uuid: UUID): Long? = db.transaction {
        PlayerBalance.selectAll()
            .where { PlayerBalance.uuid eq uuid.toString() }
            .firstOrNull()
            ?.get(PlayerBalance.amount)
    }

    /** 전체 잔액(최소 단위) 스냅샷. */
    fun readAllBalances(): Map<UUID, Long> = db.transaction {
        PlayerBalance.selectAll().associate {
            UUID.fromString(it[PlayerBalance.uuid]) to it[PlayerBalance.amount]
        }
    }

    /** 단일 잔액 업서트(없으면 insert, 있으면 update). */
    fun upsertBalance(uuid: UUID, amount: Long) = db.transaction {
        val key = uuid.toString()
        val updated = PlayerBalance.update({ PlayerBalance.uuid eq key }) {
            it[PlayerBalance.amount] = amount
        }
        if (updated == 0) {
            PlayerBalance.insert {
                it[PlayerBalance.uuid] = key
                it[PlayerBalance.amount] = amount
            }
        }
    }

    /** 여러 잔액을 한 트랜잭션으로 업서트. 주기 플러시·마이그레이션용. */
    fun batchUpsertBalances(balances: Map<UUID, Long>) {
        if (balances.isEmpty()) return
        db.transaction {
            balances.forEach { (uuid, amount) ->
                val key = uuid.toString()
                val updated = PlayerBalance.update({ PlayerBalance.uuid eq key }) {
                    it[PlayerBalance.amount] = amount
                }
                if (updated == 0) {
                    PlayerBalance.insert {
                        it[PlayerBalance.uuid] = key
                        it[PlayerBalance.amount] = amount
                    }
                }
            }
        }
    }

    fun deleteBalance(uuid: UUID) = db.transaction {
        PlayerBalance.deleteWhere { PlayerBalance.uuid eq uuid.toString() }
    }
}
