package kr.raaaaming.arconomy.component

import cc.arccore.api.di.ArcComponent
import kr.raaaaming.arconomy.api.model.CurrencyUnit

/**
 * 현재 활성 화폐 단위를 관리하고 환산 로직을 제공한다.
 * 스레드 안전: currencies 는 @Volatile + 교체(copy-on-write) 패턴으로 보호.
 */
@ArcComponent
class CurrencyComponent {

    @Volatile
    private var currencies: List<CurrencyUnit> = emptyList()

    fun update(newCurrencies: List<CurrencyUnit>) {
        currencies = newCurrencies.sortedByDescending { it.value }
    }

    fun getCurrencies(): List<CurrencyUnit> = currencies

    /**
     * 최소 단위 기준 총액을 각 화폐 단위별 수량으로 분배 (탐욕 알고리즘).
     * 예: distribute(1500) → {"다이아몬드": 1, "골드": 500}
     */
    fun distribute(baseAmount: Long): Map<String, Long> {
        var remaining = baseAmount.coerceAtLeast(0L)
        val result = linkedMapOf<String, Long>()
        for (currency in currencies) {
            result[currency.name] = remaining / currency.value
            remaining %= currency.value
        }
        return result
    }

    /**
     * 화폐별 수량 맵을 최소 단위 총액으로 합산.
     * 예: toBaseUnits({"다이아몬드": 1, "골드": 500}) → 1500
     */
    fun toBaseUnits(distribution: Map<String, Long>): Long {
        val snapshot = currencies
        return distribution.entries.sumOf { (name, amount) ->
            val unit = snapshot.find { it.name == name } ?: return@sumOf 0L
            unit.value * amount
        }
    }

    /**
     * 총액을 "1다이아몬드 500골드" 형태의 문자열로 포맷.
     * 모든 단위가 0이면 최소 단위 이름으로 "0{unit}" 반환.
     */
    fun format(baseAmount: Long): String {
        val snapshot = currencies
        val dist = distribute(baseAmount)
        val parts = snapshot
            .filter { (dist[it.name] ?: 0L) > 0L }
            .joinToString(" ") { "${dist[it.name]}${it.name}" }
        return parts.ifEmpty { "0${snapshot.lastOrNull()?.name ?: ""}" }
    }
}
