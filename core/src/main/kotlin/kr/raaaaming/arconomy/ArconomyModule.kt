package kr.raaaaming.arconomy

import cc.arccore.api.module.BaseModule
import cc.arccore.api.module.ModuleContext
import cc.arccore.api.module.ModuleSpec
import cc.arccore.runtime.context.RuntimeModuleContext
import kr.raaaaming.arconomy.api.service.EconomyService
import kr.raaaaming.arconomy.component.CacheComponent
import kr.raaaaming.arconomy.component.ConfigComponent
import kr.raaaaming.arconomy.component.CurrencyComponent
import kr.raaaaming.arconomy.component.DatabaseComponent
import kr.raaaaming.arconomy.component.MigrationComponent
import kr.raaaaming.arconomy.internal.ReloadExecutor
import kr.raaaaming.arconomy.internal.ReloadHandler
import kr.raaaaming.arconomy.service.EconomyServiceImpl

@ModuleSpec(
    id = "arconomy",
    name = "Arconomy",
    version = "1.0.0",
    authors = ["raaaaming"]
)
class ArconomyModule : BaseModule() {

    private lateinit var configComponent: ConfigComponent
    private lateinit var databaseComponent: DatabaseComponent
    private lateinit var currencyComponent: CurrencyComponent
    private lateinit var cacheComponent: CacheComponent
    private lateinit var migrationComponent: MigrationComponent
    private lateinit var economyService: EconomyServiceImpl

    override fun onLoad(context: ModuleContext) {
        super.onLoad(context)
        configComponent = ConfigComponent(dataFolder)
        currencyComponent = CurrencyComponent()
        cacheComponent = CacheComponent()
        databaseComponent = DatabaseComponent(dataFolder)
        migrationComponent = MigrationComponent(databaseComponent, currencyComponent)
    }

    override fun onEnable() {
        val ctx = context as RuntimeModuleContext

        // ── 1. config 로드 ───────────────────────────────────────────────────
        configComponent.loadOrCreate()
        val currencies = configComponent.getCurrencies()
        currencyComponent.update(currencies)
        logger.info("화폐 단위 로드: ${currencies.joinToString { "${it.name}=${it.value}" }}")

        // ── 2. DB 오픈 및 스키마 초기화/마이그레이션 ──────────────────────────
        databaseComponent.open()
        context.cleanupScope.register("database", databaseComponent)

        val storedCurrencies = databaseComponent.readCurrencyMeta()
        when {
            storedCurrencies.isEmpty() -> {
                databaseComponent.initializeSchema(currencies)
                logger.info("초기 DB 스키마 생성 완료")
            }
            else -> {
                logger.info("기존 스키마 감지, 마이그레이션 확인 중...")
                migrationComponent.migrate(currencies)
                logger.info("스키마 확인 완료")
            }
        }

        // ── 3. 서비스 구성 ────────────────────────────────────────────────────
        economyService = EconomyServiceImpl(databaseComponent, currencyComponent, cacheComponent)

        val reloadHandler = ReloadHandler(
            configComponent, databaseComponent, currencyComponent,
            cacheComponent, migrationComponent, economyService, ctx
        )

        // ── 4. 서비스 등록 ────────────────────────────────────────────────────
        // EconomyService: 외부 플러그인이 require() 로 사용하는 공개 API
        // ReloadExecutor: KSP 생성 ArcBootstrap 이 ArconomyCommand 생성자에 주입하기 위해 필요.
        //                 커맨드 등록은 ArcBootstrap(GeneratedRegistrar)이 onEnable 이후 자동 처리.
        ctx.services.register(EconomyService::class, economyService)
        ctx.services.register(ReloadExecutor::class, reloadHandler)
        logger.info("서비스 등록 완료")

        // ── 5. 주기적 캐시 플러시 (30초 = 600 ticks) ─────────────────────────
        ctx.scheduler.runAsyncRepeating(delayTicks = 600L, periodTicks = 600L) {
            runCatching { economyService.flush() }
                .onFailure { logger.error("주기 캐시 플러시 실패", it) }
        }

        // ── 6. 종료 시 안전 플러시 ────────────────────────────────────────────
        context.cleanupScope.onClose {
            logger.info("종료 캐시 플러시 시작 (캐시 항목: ${cacheComponent.size})")
            runCatching { economyService.flush() }
                .onFailure { logger.error("종료 캐시 플러시 실패", it) }
        }

        logger.info("Arconomy 활성화 완료")
    }

    override fun onDisable() {
        logger.info("Arconomy 비활성화됨")
    }
}
