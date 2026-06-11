package kr.acda.arconomy.command

import kr.acda.arccore.api.command.ARCCommand
import kr.acda.arccore.api.command.CommandContext
import kr.acda.arccore.api.command.CommandResult
import kr.acda.arccore.api.command.CommandSpec
import kr.acda.arconomy.api.service.EconomyService
import kr.acda.arconomy.internal.ReloadExecutor
import org.bukkit.Bukkit
import java.util.UUID

private const val PERM_USE    = "arconomy.use"
private const val PERM_ADMIN  = "arconomy.admin"

@CommandSpec(
    name = "arconomy",
    aliases = ["eco", "economy"],
    permission = PERM_USE,
    description = "Arconomy 경제 관리 커맨드",
    usage = "/arconomy <help|reload|add|remove|set|delete> [player] [amount]"
)
class ArconomyCommand(
    private val economyService: EconomyService,
    private val reloadHandler: ReloadExecutor
) : ARCCommand {

    override fun execute(context: CommandContext): CommandResult {
        if (!context.sender.hasPermission(PERM_USE)) return CommandResult.NoPermission()

        return when (context.subCommand?.lowercase()) {
            null, "help" -> handleHelp(context)
            "reload"     -> handleReload(context)
            "add"        -> handleModify(context, Operation.ADD)
            "remove"     -> handleModify(context, Operation.REMOVE)
            "set"        -> handleModify(context, Operation.SET)
            "delete"     -> handleDelete(context)
            else         -> CommandResult.InvalidUsage(metadata.usage)
        }
    }

    // ── 서브커맨드 핸들러 ────────────────────────────────────────────────────

    private fun handleHelp(context: CommandContext): CommandResult {
        val currencies = economyService.getCurrencies()
            .joinToString(", ") { "${it.name}(${it.value})" }
        context.sender.sendMessage("""
            §6§l[Arconomy] §r§e도움말
            §7/arconomy help §f— 이 메시지 출력
            §7/arconomy reload §f— config 및 DB 재로드 §c[arconomy.admin 필요]
            §7/arconomy add <플레이어> <금액> §f— 잔액 추가 §c[arconomy.admin 필요]
            §7/arconomy remove <플레이어> <금액> §f— 잔액 차감 §c[arconomy.admin 필요]
            §7/arconomy set <플레이어> <금액> §f— 잔액 설정 §c[arconomy.admin 필요]
            §7/arconomy delete <플레이어> §f— 플레이어 데이터 삭제 §c[arconomy.admin 필요]
            §8현재 화폐: $currencies
        """.trimIndent())
        return CommandResult.Success
    }

    private fun handleReload(context: CommandContext): CommandResult {
        if (!context.sender.hasPermission(PERM_ADMIN)) return CommandResult.NoPermission()
        context.sender.sendMessage("§e[Arconomy] §7리로드 중...")
        reloadHandler.executeAsync(
            onSuccess = { context.sender.sendMessage("§a[Arconomy] 리로드가 완료되었습니다.") },
            onFailure = { msg -> context.sender.sendMessage("§c[Arconomy] 리로드 실패: $msg") }
        )
        return CommandResult.Success
    }

    private fun handleModify(context: CommandContext, op: Operation): CommandResult {
        if (!context.sender.hasPermission(PERM_ADMIN)) return CommandResult.NoPermission()

        val args = context.remainingArgs
        if (args.size < 2) {
            val opName = op.name.lowercase()
            return CommandResult.InvalidUsage("/arconomy $opName <플레이어> <금액>")
        }

        val uuid = resolvePlayer(args[0])
            ?: return CommandResult.Failure("§c플레이어 '${args[0]}'을(를) 찾을 수 없습니다.")

        val amount = args[1].toLongOrNull()
            ?: return CommandResult.Failure("§c'${args[1]}'은(는) 유효한 숫자가 아닙니다.")

        if (amount < 0) return CommandResult.Failure("§c금액은 0 이상이어야 합니다.")

        val newBalance = when (op) {
            Operation.ADD    -> economyService.add(uuid, amount)
            Operation.REMOVE -> economyService.remove(uuid, amount)
            Operation.SET    -> { economyService.set(uuid, amount); amount }
        }

        context.sender.sendMessage(
            "§a[Arconomy] §f${args[0]}§7의 잔액이 §f${economyService.format(newBalance)}§7(으)로 변경되었습니다."
        )
        return CommandResult.Success
    }

    private fun handleDelete(context: CommandContext): CommandResult {
        if (!context.sender.hasPermission(PERM_ADMIN)) return CommandResult.NoPermission()

        val args = context.remainingArgs
        if (args.isEmpty()) return CommandResult.InvalidUsage("/arconomy delete <플레이어>")

        val uuid = resolvePlayer(args[0])
            ?: return CommandResult.Failure("§c플레이어 '${args[0]}'을(를) 찾을 수 없습니다.")

        economyService.delete(uuid)
        context.sender.sendMessage("§a[Arconomy] §f${args[0]}§7의 데이터가 삭제되었습니다.")
        return CommandResult.Success
    }

    // ── 탭 자동완성 ──────────────────────────────────────────────────────────

    override fun onTabComplete(context: CommandContext): List<String> {
        return when (context.subCommand?.lowercase()) {
            "" -> listOf("help", "reload", "add", "remove", "set", "delete")
                .filter { it.startsWith(context.remainingArgs.firstOrNull() ?: "") }

            "add", "remove", "set" -> when (context.remainingArgs.size) {
                0, 1 -> allPlayerNames().filter {
                    it.startsWith(context.remainingArgs.firstOrNull() ?: "", ignoreCase = true)
                }
                2    -> listOf("100", "1000", "10000", "100000")
                else -> emptyList()
            }

            "delete" -> when (context.remainingArgs.size) {
                0, 1 -> allPlayerNames().filter {
                    it.startsWith(context.remainingArgs.firstOrNull() ?: "", ignoreCase = true)
                }
                else -> emptyList()
            }

            else -> emptyList()
        }
    }

    // ── 헬퍼 ────────────────────────────────────────────────────────────────

    private fun resolvePlayer(name: String): UUID? {
        Bukkit.getPlayerExact(name)?.let { return it.uniqueId }
        @Suppress("DEPRECATION")
        return Bukkit.getOfflinePlayer(name).takeIf { it.hasPlayedBefore() }?.uniqueId
    }

    private fun allPlayerNames(): List<String> =
        Bukkit.getOnlinePlayers().map { it.name } +
        Bukkit.getOfflinePlayers().mapNotNull { it.name }

    private enum class Operation { ADD, REMOVE, SET }
}
