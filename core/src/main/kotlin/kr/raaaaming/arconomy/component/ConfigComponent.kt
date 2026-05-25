package kr.raaaaming.arconomy.component

import cc.arccore.api.di.ArcComponent
import kr.raaaaming.arconomy.api.model.CurrencyUnit
import org.bukkit.configuration.file.YamlConfiguration
import java.nio.file.Path

@ArcComponent
class ConfigComponent(private val dataFolder: Path) {

    private var currencies: List<CurrencyUnit> = emptyList()

    fun getCurrencies(): List<CurrencyUnit> = currencies

    /** 초기 로드: 파일 없으면 기본값 생성. 실패 시 예외를 던짐. */
    fun loadOrCreate() {
        val file = dataFolder.resolve("config.yml").toFile()
        if (!file.exists()) {
            file.parentFile.mkdirs()
            writeDefault(file)
        }
        currencies = parse(YamlConfiguration.loadConfiguration(file))
    }

    /**
     * 리로드용 로드: config.yml 을 다시 읽어 유효성 검사.
     * 검사 실패 시 currencies 를 갱신하지 않고 Result.failure 반환.
     */
    fun reload(): Result<List<CurrencyUnit>> = runCatching {
        val file = dataFolder.resolve("config.yml").toFile()
        check(file.exists()) { "config.yml 파일을 찾을 수 없습니다" }
        val parsed = parse(YamlConfiguration.loadConfiguration(file))
        currencies = parsed
        parsed
    }

    private fun parse(yaml: YamlConfiguration): List<CurrencyUnit> {
        val section = yaml.getConfigurationSection("currency")
            ?: error("config.yml 에 'currency' 섹션이 없습니다")

        val keys = section.getKeys(false)
        check(keys.isNotEmpty()) { "화폐 단위가 하나 이상 정의되어야 합니다" }

        val raw = keys.map { name ->
            val value = section.getLong(name, -1L)
            check(value > 0) { "화폐 단위 '$name' 의 값은 1 이상이어야 합니다" }
            name to value
        }

        check(raw.any { (_, v) -> v == 1L }) {
            "가장 작은 단위는 반드시 value=1 이어야 합니다"
        }

        val names = raw.map { (n, _) -> n }
        check(names.size == names.distinct().size) { "화폐 단위 이름이 중복됩니다" }

        return raw
            .sortedByDescending { (_, v) -> v }
            .mapIndexed { idx, (name, value) -> CurrencyUnit(name, value, idx) }
    }

    private fun writeDefault(file: java.io.File) {
        file.writeText(
            """
            # Arconomy 화폐 단위 설정
            # 가장 작은 단위는 반드시 value=1 이어야 합니다.
            # 단위는 높은 가치 순으로 정렬됩니다.
            currency:
              "다이아몬드": 1000
              "골드": 1
            """.trimIndent()
        )
    }
}
