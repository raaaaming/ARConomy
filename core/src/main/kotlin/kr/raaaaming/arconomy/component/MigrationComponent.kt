package kr.raaaaming.arconomy.component

import cc.arccore.api.di.ArcComponent
import kr.raaaaming.arconomy.api.model.CurrencyUnit

/**
 * 화폐 체계 변경 시 DB 데이터 무손실 마이그레이션을 담당한다.
 *
 * 마이그레이션 절차:
 *   1. currency_meta 에서 이전 화폐 단위 읽기
 *   2. player_balance 전체 읽기
 *   3. 플레이어별 총액을 최소 단위 기준 Long 으로 환산
 *   4. 새 스키마로 DB 재생성
 *   5. 새 화폐 체계로 잔액 재분배 후 일괄 삽입
 */
@ArcComponent
class MigrationComponent(
    private val databaseComponent: DatabaseComponent,
    private val currencyComponent: CurrencyComponent
) {

    /**
     * 새 화폐 체계 [newCurrencies] 로 마이그레이션.
     * 이미 동일 스키마라면 스킵.
     * 첫 번째 실행(currency_meta 가 비어있음)이면 초기화만 수행.
     */
    fun migrate(newCurrencies: List<CurrencyUnit>) {
        val oldCurrencies = databaseComponent.readCurrencyMeta()

        if (oldCurrencies.isEmpty()) {
            databaseComponent.initializeSchema(newCurrencies)
            return
        }

        if (schemasMatch(oldCurrencies, newCurrencies)) return

        // 기존 잔액 → 최소 단위 총액 계산
        val rawBalances = databaseComponent.readAllBalances(oldCurrencies)
        val baseBalances: Map<java.util.UUID, Long> = rawBalances.mapValues { (_, dist) ->
            dist.entries.sumOf { (name, amount) ->
                val unit = oldCurrencies.find { it.name == name }
                (unit?.value ?: 0L) * amount
            }
        }

        // 새 스키마로 재생성
        databaseComponent.dropAndRecreateSchema(newCurrencies)

        // 새 화폐 체계로 재분배 후 일괄 삽입
        if (baseBalances.isNotEmpty()) {
            val migrated = baseBalances.mapValues { (_, base) ->
                currencyComponent.distribute(base)
            }
            databaseComponent.batchUpsertBalances(migrated, newCurrencies)
        }
    }

    private fun schemasMatch(a: List<CurrencyUnit>, b: List<CurrencyUnit>): Boolean {
        if (a.size != b.size) return false
        return a.sortedBy { it.name } == b.sortedBy { it.name }
    }
}
