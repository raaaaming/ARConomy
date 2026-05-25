package kr.raaaaming.arconomy.internal

import cc.arccore.runtime.context.RuntimeModuleContext
import kr.raaaaming.arconomy.component.CacheComponent
import kr.raaaaming.arconomy.component.ConfigComponent
import kr.raaaaming.arconomy.component.CurrencyComponent
import kr.raaaaming.arconomy.component.DatabaseComponent
import kr.raaaaming.arconomy.component.MigrationComponent
import kr.raaaaming.arconomy.service.EconomyServiceImpl

/**
 * /arconomy reload 전용 핸들러. EconomyService 인터페이스에 노출되지 않음.
 *
 * 리로드 순서:
 *   1. 캐시 플러시 (dirty → DB)
 *   2. config.yml 재로드 및 유효성 검사
 *   3. DB 마이그레이션 (스키마 변경 시)
 *   4. CurrencyComponent 갱신
 *   5. 캐시 전체 무효화
 */
internal class ReloadHandler(
    private val configComponent: ConfigComponent,
    private val databaseComponent: DatabaseComponent,
    private val currencyComponent: CurrencyComponent,
    private val cacheComponent: CacheComponent,
    private val migrationComponent: MigrationComponent,
    private val economyService: EconomyServiceImpl,
    private val ctx: RuntimeModuleContext
) : ReloadExecutor {

    override fun executeAsync(onSuccess: () -> Unit, onFailure: (String) -> Unit) {
        ctx.scheduler.runAsync {
            runCatching { performReload() }
                .onSuccess { onSuccess() }
                .onFailure { onFailure(it.message ?: "알 수 없는 오류") }
        }
    }

    private fun performReload() {
        // 1. 캐시 플러시
        economyService.flush()

        // 2. 새 config 로드 및 유효성 검사
        val newCurrencies = configComponent.reload().getOrThrow()

        // 3. 마이그레이션 (내부에서 스키마 동일 시 스킵)
        migrationComponent.migrate(newCurrencies)

        // 4. CurrencyComponent 갱신
        currencyComponent.update(newCurrencies)

        // 5. 캐시 무효화 (새 스키마 기준으로 재로드되도록)
        cacheComponent.invalidateAll()
    }
}
