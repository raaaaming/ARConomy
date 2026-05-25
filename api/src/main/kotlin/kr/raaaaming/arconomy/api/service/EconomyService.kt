package kr.raaaaming.arconomy.api.service

import kr.raaaaming.arconomy.api.model.CurrencyUnit
import java.util.UUID

/**
 * 외부 플러그인 공개 API.
 * 모든 금액은 최소 단위(value=1인 화폐) 기준의 Long 값.
 *
 * 사용 예:
 *   val eco = context.api.serviceRegistry.require(EconomyService::class)
 *   eco.add(player.uniqueId, 1000L)
 *   eco.format(eco.getBalance(player.uniqueId))  // "1다이아몬드 0골드"
 */
interface EconomyService {

    /** 플레이어의 잔액 조회 (최소 단위 기준). 데이터 없으면 0 반환. */
    fun getBalance(uuid: UUID): Long

    /** 잔액 설정. amount 는 0 이상이어야 함. */
    fun set(uuid: UUID, amount: Long)

    /** 잔액 추가. 추가 후 잔액 반환. amount 는 0 이상이어야 함. */
    fun add(uuid: UUID, amount: Long): Long

    /**
     * 잔액 차감. 차감 후 잔액 반환. amount 는 0 이상이어야 함.
     * 잔액이 amount 보다 적으면 0 으로 설정.
     */
    fun remove(uuid: UUID, amount: Long): Long

    /** 플레이어 데이터 완전 삭제. */
    fun delete(uuid: UUID)

    /**
     * 최소 단위 기준 금액을 사람이 읽기 쉬운 문자열로 변환.
     * 예: 1500L → "1다이아몬드 500골드"
     */
    fun format(amount: Long): String

    /** 현재 설정된 화폐 단위 목록 (value 내림차순). */
    fun getCurrencies(): List<CurrencyUnit>
}
