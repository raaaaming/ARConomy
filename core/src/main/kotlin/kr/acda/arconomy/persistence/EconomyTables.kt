package kr.acda.arconomy.persistence

import org.jetbrains.exposed.v1.core.Table

/**
 * ARConomy 의 Exposed 테이블 정의. 동적 컬럼 대신 정적 스키마.
 *
 * - [PlayerBalance] : uuid → 최소 단위(base) 잔액. 화폐 분배는 런타임에 CurrencyComponent 가 계산.
 * - [CurrencyMeta]  : 현재 화폐 단위 정의(이름/배수/정렬). 진단·외부 참조용 메타.
 *
 * 컬럼 타입이 곧 스키마이므로 오타·타입 오류가 컴파일 단계에서 잡힌다.
 */
object PlayerBalance : Table("player_balance") {
    val uuid = varchar("uuid", 36)
    val amount = long("amount").default(0L)

    override val primaryKey = PrimaryKey(uuid)
}

object CurrencyMeta : Table("currency_meta") {
    val name = varchar("name", 64)
    val value = long("value")
    val sortOrder = integer("sort_order")

    override val primaryKey = PrimaryKey(name)
}
