package kr.acda.arconomy.component

import kr.acda.arccore.api.di.ArcComponent
import kr.acda.arconomy.api.model.CurrencyUnit

/**
 * 화폐 체계 변경 처리.
 *
 * 잔액이 최소 단위(base)로 저장되므로, 화폐 정의가 바뀌어도 잔액 데이터는 환산 불필요다.
 * (분배·포맷은 조회 시점에 CurrencyComponent 가 계산한다.)
 * 따라서 마이그레이션은 currency_meta 테이블만 새 정의로 교체하면 된다.
 */
@ArcComponent
class MigrationComponent(
    private val databaseComponent: DatabaseComponent,
    private val currencyComponent: CurrencyComponent
) {

    /** 새 화폐 체계로 메타를 갱신. 동일하면 스킵. */
    fun migrate(newCurrencies: List<CurrencyUnit>) {
        val oldCurrencies = databaseComponent.readCurrencyMeta()

        if (oldCurrencies.isEmpty()) {
            databaseComponent.initializeSchema(newCurrencies)
            return
        }

        if (schemasMatch(oldCurrencies, newCurrencies)) return

        databaseComponent.replaceCurrencyMeta(newCurrencies)
    }

    private fun schemasMatch(a: List<CurrencyUnit>, b: List<CurrencyUnit>): Boolean {
        if (a.size != b.size) return false
        return a.sortedBy { it.name } == b.sortedBy { it.name }
    }
}
