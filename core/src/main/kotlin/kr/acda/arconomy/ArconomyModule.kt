package kr.acda.arconomy

import kr.acda.arccore.api.module.BaseModule
import kr.acda.arccore.api.module.ModuleContext
import kr.acda.arccore.api.module.ModuleSpec
import kr.acda.arccore.runtime.context.RuntimeModuleContext
import kr.acda.arconomy.api.service.EconomyService
import kr.acda.arconomy.api.service.EconomyStorageService
import kr.acda.arconomy.component.CacheComponent
import kr.acda.arconomy.component.ConfigComponent
import kr.acda.arconomy.component.CurrencyComponent
import kr.acda.arconomy.component.DatabaseComponent
import kr.acda.arconomy.component.MigrationComponent
import kr.acda.arconomy.internal.ReloadExecutor
import kr.acda.arconomy.internal.ReloadHandler
import kr.acda.arconomy.service.EconomyServiceImpl
import kr.acda.arconomy.service.EconomyStorageServiceImpl
import kr.arcadia.arcposed.service.SqliteStorageService

@ModuleSpec(
    id = "arconomy",
    name = "Arconomy",
    version = "1.0.0",
    authors = ["raaaaming"],
    // arcposed 가 제공하는 SqliteStorageService 에 의존. 1.0.0 이상 요구.
    dependencies = ["arcposed:>=1.0.0"],
    // 외부 모듈이 ARConomy 의 공개 서비스(EconomyService, EconomyStorageService)와
    // 모델(CurrencyUnit)을 경계 너머에서 타입 안전하게 참조하도록 패키지를 export.
    exports = ["kr.raaaaming.arconomy.api.service", "kr.raaaaming.arconomy.api.model"]
)
class ArconomyModule : BaseModule() {

    private lateinit var configComponent: ConfigComponent
    private lateinit var databaseComponent: DatabaseComponent
    private lateinit var currencyComponent: CurrencyComponent
    private lateinit var cacheComponent: CacheComponent
    private lateinit var migrationComponent: MigrationComponent
    private lateinit var economyService: EconomyServiceImpl
    private lateinit var economyStorageService: EconomyStorageServiceImpl

    override fun onLoad(context: ModuleContext) {
        super.onLoad(context)
        configComponent = ConfigComponent(dataFolder)
        currencyComponent = CurrencyComponent()
        cacheComponent = CacheComponent()
        // DatabaseComponent 는 이제 ARCPosed 서비스를 받는다. 그 서비스는 onEnable 에서
        // ServiceRegistry 로부터 require() 하므로, 생성도 onEnable 로 미룬다.
    }

    override fun onEnable() {
        val ctx = context as RuntimeModuleContext

        // ── 0. ARCPosed 저장소 서비스 확보 (의존 모듈이 먼저 enable 됨) ─────
        val storage = ctx.services.require(SqliteStorageService::class)
        databaseComponent = DatabaseComponent(storage)
        migrationComponent = MigrationComponent(databaseComponent, currencyComponent)

        // ── 1. config 로드 ───────────────────────────────────────
        configComponent.loadOrCreate()
        val currencies = configComponent.getCurrencies()
        currencyComponent.update(currencies)
        logger.info("화폐 단위 로드: ${currencies.joinToString { "${it.name}=${it.value}" }}")

        // ── 2. DB 오픈 및 스키마 초기화/마이그레이션 ──────────────────
        // 파일 핸들 닫기는 ARCPosed 의 cleanupScope 가 담당하므로 여긴 등록하지 않는다.
        databaseComponent.open()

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

        // ── 3. 서비스 구성 ─────────────────────────────────────────
        economyService = EconomyServiceImpl(databaseComponent, currencyComponent, cacheComponent)
        economyStorageService = EconomyStorageServiceImpl(databaseComponent, cacheComponent)

        val reloadHandler = ReloadHandler(
            configComponent, databaseComponent, currencyComponent,
            cacheComponent, migrationComponent, economyService, ctx
        )

        // ── 4. 서비스 등록 ────────────────────────────────────────
        // EconomyService        : 외부 공개 비즈니스 API (캐시·분배·포맷 포함)
        // EconomyStorageService : 외부 공개 DB API (캐시 우회, 잔액 영속 계층)
        // ReloadExecutor        : KSP ArcBootstrap 이 ArconomyCommand 생성자에 주입
        ctx.services.register(EconomyService::class, economyService)
        ctx.services.register(EconomyStorageService::class, economyStorageService)
        ctx.services.register(ReloadExecutor::class, reloadHandler)
        logger.info("서비스 등록 완료")

        // ── 5. 주기적 캐시 플러시 (30초 = 600 ticks) ───────────────
        ctx.scheduler.runAsyncRepeating(delayTicks = 600L, periodTicks = 600L) {
            runCatching { economyService.flush() }
                .onFailure { logger.error("주기 캐시 플러시 실패", it) }
        }

        // ── 6. 종료 시 안전 플러시 ───────────────────────────────────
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
