package kr.raaaaming.arconomy.api.model

/**
 * 화폐 단위 정의.
 * value는 최소 단위(value=1) 기준의 배수.
 * 예: 다이아몬드(value=1000), 골드(value=1)
 */
data class CurrencyUnit(
    val name: String,
    val value: Long,
    val sortOrder: Int
) : Comparable<CurrencyUnit> {
    override fun compareTo(other: CurrencyUnit): Int =
        other.value.compareTo(this.value)
}
