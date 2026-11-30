package `in`.hridayan.ashell.core.common.domain.shell

data class UninstallCommandSpec(
    val packageName: String,
    val userId: Int,
    val userArg: String?,
    val keepData: Boolean,
    val versionCode: Long,
    val isExplicitUser: Boolean
) {
    fun toHelperArgs(): List<String> = buildList {
        if (keepData) add("-k")
        if (userArg != null) {
            add("--user")
            add(userArg)
        }
        if (versionCode != ShellCompatConstants.VERSION_CODE_HIGHEST) {
            add("--versionCode")
            add(versionCode.toString())
        }
        add(packageName)
    }
}

object UninstallCommandParser {

    private val UNINSTALL_INVOCATION_REGEX = Regex(
        pattern = "(^|[\\s;|&(])(?:pm\\s+uninstall|cmd\\s+package\\s+uninstall|" +
            "adb(?:\\s+-[a-zA-Z](?:\\s+\\S+|\\S+)?)?\\s+uninstall)(?=$|[\\s;|&)])"
    )

    fun mayInvokeUninstall(command: String): Boolean =
        UNINSTALL_INVOCATION_REGEX.containsMatchIn(command)

    fun parse(rawCommand: String): UninstallCommandSpec? {
        val normalized = ShellCommandNormalizer.normalize(rawCommand)
        val hasOps = normalized.isEmpty() || ShellCommandTokenizer.containsShellOperators(normalized)
        val tokens = if (hasOps) null else ShellCommandTokenizer.tokenizeArgs(normalized)
        val argStart = tokens?.let(::resolveUninstallArgStart)
        return argStart?.let { parseUninstallArgs(tokens.subList(it, tokens.size)) }
    }

    private fun resolveUninstallArgStart(tokens: List<String>): Int? = when {
        tokens.size >= 2 && tokens[0] == "pm" && tokens[1] == "uninstall" -> 2
        tokens.size >= 3 && tokens[0] == "cmd" && tokens[1] == "package" && tokens[2] == "uninstall" -> 3
        else -> null
    }

    private fun parseUninstallArgs(args: List<String>): UninstallCommandSpec? {
        val state = ArgParseState()
        var index = 0
        while (index < args.size && !state.failed) {
            val step = applyNextArg(args, index, state)
            if (step <= 0) state.failed = true else index += step
        }
        return state.buildSpecOrNull()
    }

    private fun applyNextArg(args: List<String>, index: Int, state: ArgParseState): Int {
        val token = args[index]
        return when {
            token == "-k" -> {
                state.keepData = true
                1
            }
            token == "--user" || token == "-user" -> consumeUserArg(args, index, state)
            token == "--versionCode" -> consumeVersionArg(args, index, state)
            token == "--" -> consumeExplicitPackage(args, index, state)
            token.startsWith("-") || state.packageName != null -> 0
            else -> {
                state.packageName = token
                1
            }
        }
    }

    private fun consumeUserArg(args: List<String>, index: Int, state: ArgParseState): Int {
        val raw = args.getOrNull(index + 1) ?: return 0
        val resolved = resolveUserId(raw) ?: return 0
        state.userId = resolved
        state.userArg = raw
        state.isExplicitUser = true
        return 2
    }

    private fun consumeVersionArg(args: List<String>, index: Int, state: ArgParseState): Int {
        val parsed = args.getOrNull(index + 1)?.toLongOrNull() ?: return 0
        state.versionCode = parsed
        return 2
    }

    private fun consumeExplicitPackage(args: List<String>, index: Int, state: ArgParseState): Int {
        if (args.size != index + 2 || state.packageName != null) return 0
        state.packageName = args[index + 1]
        return 2
    }

    private fun resolveUserId(raw: String): Int? = when (raw) {
        "all" -> ShellCompatConstants.USER_ALL
        "current" -> ShellCompatConstants.USER_CURRENT
        else -> raw.toIntOrNull()?.takeIf { it >= 0 }
    }

    private class ArgParseState {
        var packageName: String? = null
        var userId: Int = ShellCompatConstants.USER_ALL
        var userArg: String? = null
        var keepData: Boolean = false
        var versionCode: Long = ShellCompatConstants.VERSION_CODE_HIGHEST
        var isExplicitUser: Boolean = false
        var failed: Boolean = false

        fun buildSpecOrNull(): UninstallCommandSpec? {
            val pkg = packageName?.takeIf { it.isNotBlank() && !it.startsWith("-") }
            return if (failed || pkg == null) {
                null
            } else {
                UninstallCommandSpec(pkg, userId, userArg, keepData, versionCode, isExplicitUser)
            }
        }
    }
}
