package kr.raaaaming.arconomy.component

import cc.arccore.api.di.ArcComponent
import kr.raaaaming.arconomy.api.model.CurrencyUnit
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.util.UUID

/**
 * SQLite 데이터 접근 레이어.
 *
 * 테이블 구조:
 *   currency_meta  — 현재 화폐 단위 정의 (이름, value, 정렬 순서)
 *   player_balance — 플레이어별 잔액 (uuid + 화폐별 컬럼, config 에 따라 동적 생성)
 *
 * 스레드 안전: 모든 public 메서드는 connection 에 synchronized.
 */
@ArcComponent
class DatabaseComponent(private val dataFolder: Path) : AutoCloseable {

    private lateinit var connection: Connection

    fun open() {
        // Minecraft 플러그인 ClassLoader 는 DriverManager 의 ServiceLoader 탐색 범위 밖에 있어
        // 드라이버 자동 등록이 되지 않는다. 명시적으로 로드해 static 블록의 registerDriver() 실행.
        Class.forName("org.sqlite.JDBC")
        dataFolder.toFile().mkdirs()
        val url = "jdbc:sqlite:${dataFolder.resolve("vault.db").toAbsolutePath()}"
        connection = DriverManager.getConnection(url)
        synchronized(connection) {
            connection.createStatement().use { it.execute("PRAGMA journal_mode=WAL") }
            connection.createStatement().use { it.execute("PRAGMA foreign_keys=ON") }
            createMetaTable()
        }
    }

    private fun createMetaTable() {
        connection.createStatement().use { stmt ->
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS currency_meta (
                    name       TEXT    NOT NULL PRIMARY KEY,
                    value      INTEGER NOT NULL,
                    sort_order INTEGER NOT NULL
                )
            """.trimIndent())
        }
    }

    fun readCurrencyMeta(): List<CurrencyUnit> = synchronized(connection) {
        buildList {
            connection.createStatement().use { stmt ->
                stmt.executeQuery(
                    "SELECT name, value, sort_order FROM currency_meta ORDER BY sort_order ASC"
                ).use { rs ->
                    while (rs.next()) {
                        add(CurrencyUnit(rs.getString("name"), rs.getLong("value"), rs.getInt("sort_order")))
                    }
                }
            }
        }
    }

    fun tableExists(name: String): Boolean = synchronized(connection) {
        connection.prepareStatement(
            "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name=?"
        ).use { stmt ->
            stmt.setString(1, name)
            stmt.executeQuery().use { rs -> rs.next() && rs.getInt(1) > 0 }
        }
    }

    /** 최초 스키마 생성 (DB 에 테이블이 없을 때). */
    fun initializeSchema(currencies: List<CurrencyUnit>) = synchronized(connection) {
        val colDefs = currencies.columnDefs()
        connection.createStatement().use { stmt ->
            stmt.execute("""
                CREATE TABLE IF NOT EXISTS player_balance (
                    uuid TEXT NOT NULL PRIMARY KEY,
                    $colDefs
                )
            """.trimIndent())
        }
        upsertCurrencyMeta(currencies)
    }

    /**
     * 기존 player_balance 와 currency_meta 를 삭제하고 새 스키마로 재생성.
     * 트랜잭션 보장 — 실패 시 rollback.
     */
    fun dropAndRecreateSchema(newCurrencies: List<CurrencyUnit>) = synchronized(connection) {
        connection.autoCommit = false
        try {
            connection.createStatement().use { it.execute("DROP TABLE IF EXISTS player_balance") }
            connection.createStatement().use { it.execute("DELETE FROM currency_meta") }

            val colDefs = newCurrencies.columnDefs()
            connection.createStatement().use { stmt ->
                stmt.execute("""
                    CREATE TABLE player_balance (
                        uuid TEXT NOT NULL PRIMARY KEY,
                        $colDefs
                    )
                """.trimIndent())
            }
            upsertCurrencyMeta(newCurrencies)
            connection.commit()
        } catch (e: Exception) {
            runCatching { connection.rollback() }
            throw e
        } finally {
            connection.autoCommit = true
        }
    }

    /** 전체 player_balance 조회. 컬럼이 없는 경우 0 으로 처리. */
    fun readAllBalances(currencies: List<CurrencyUnit>): Map<UUID, Map<String, Long>> =
        synchronized(connection) {
            if (!tableExists("player_balance")) return emptyMap()
            buildMap {
                connection.createStatement().use { stmt ->
                    stmt.executeQuery("SELECT * FROM player_balance").use { rs ->
                        while (rs.next()) {
                            val uuid = UUID.fromString(rs.getString("uuid"))
                            val balances = currencies.associate { c ->
                                c.name to runCatching { rs.getLong(c.name) }.getOrDefault(0L)
                            }
                            put(uuid, balances)
                        }
                    }
                }
            }
        }

    fun getBalance(uuid: UUID, currencies: List<CurrencyUnit>): Map<String, Long>? =
        synchronized(connection) {
            if (!tableExists("player_balance")) return null
            connection.prepareStatement("SELECT * FROM player_balance WHERE uuid = ?").use { stmt ->
                stmt.setString(1, uuid.toString())
                stmt.executeQuery().use { rs ->
                    if (!rs.next()) return null
                    currencies.associate { c ->
                        c.name to runCatching { rs.getLong(c.name) }.getOrDefault(0L)
                    }
                }
            }
        }

    fun upsertBalance(uuid: UUID, distribution: Map<String, Long>, currencies: List<CurrencyUnit>) =
        synchronized(connection) {
            val colNames = currencies.quotedNames()
            val placeholders = currencies.placeholders()
            connection.prepareStatement(
                "INSERT OR REPLACE INTO player_balance (uuid, $colNames) VALUES (?, $placeholders)"
            ).use { stmt ->
                stmt.setString(1, uuid.toString())
                currencies.forEachIndexed { i, c -> stmt.setLong(i + 2, distribution[c.name] ?: 0L) }
                stmt.executeUpdate()
            }
        }

    /**
     * 여러 플레이어 잔액을 배치로 업서트. 트랜잭션 보장.
     * 마이그레이션 및 주기적 플러시에 사용.
     */
    fun batchUpsertBalances(
        balances: Map<UUID, Map<String, Long>>,
        currencies: List<CurrencyUnit>
    ): Unit = synchronized(connection) {
        if (balances.isEmpty()) return@synchronized
        val colNames = currencies.quotedNames()
        val placeholders = currencies.placeholders()
        val sql = "INSERT OR REPLACE INTO player_balance (uuid, $colNames) VALUES (?, $placeholders)"

        connection.autoCommit = false
        try {
            connection.prepareStatement(sql).use { stmt ->
                balances.forEach { (uuid, dist) ->
                    stmt.setString(1, uuid.toString())
                    currencies.forEachIndexed { i, c -> stmt.setLong(i + 2, dist[c.name] ?: 0L) }
                    stmt.addBatch()
                }
                stmt.executeBatch()
            }
            connection.commit()
        } catch (e: Exception) {
            runCatching { connection.rollback() }
            throw e
        } finally {
            connection.autoCommit = true
        }
    }

    fun deleteBalance(uuid: UUID) = synchronized(connection) {
        connection.prepareStatement("DELETE FROM player_balance WHERE uuid = ?").use { stmt ->
            stmt.setString(1, uuid.toString())
            stmt.executeUpdate()
        }
    }

    private fun upsertCurrencyMeta(currencies: List<CurrencyUnit>) {
        connection.prepareStatement(
            "INSERT OR REPLACE INTO currency_meta (name, value, sort_order) VALUES (?, ?, ?)"
        ).use { stmt ->
            currencies.forEach { c ->
                stmt.setString(1, c.name)
                stmt.setLong(2, c.value)
                stmt.setInt(3, c.sortOrder)
                stmt.addBatch()
            }
            stmt.executeBatch()
        }
    }

    override fun close() {
        if (::connection.isInitialized && !connection.isClosed) {
            connection.close()
        }
    }

    // ── DSL helpers ─────────────────────────────────────────────────────────
    private fun List<CurrencyUnit>.columnDefs() =
        joinToString(", ") { "\"${it.name}\" INTEGER NOT NULL DEFAULT 0" }

    private fun List<CurrencyUnit>.quotedNames() =
        joinToString(", ") { "\"${it.name}\"" }

    private fun List<CurrencyUnit>.placeholders() =
        joinToString(", ") { "?" }
}
