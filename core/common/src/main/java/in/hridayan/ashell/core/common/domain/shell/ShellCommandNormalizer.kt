package `in`.hridayan.ashell.core.common.domain.shell

object ShellCommandNormalizer {

    private val BOOLEAN_ADB_FLAGS = setOf("-d", "-e", "-a")
    private val ARG_ADB_FLAGS = setOf("-s", "-t", "-H", "-P", "-L")

    fun normalize(rawCommand: String): String {
        val trimmed = rawCommand.trim()
        if (trimmed.isEmpty()) return ""
        if (!trimmed.contains('\n')) return normalizeSingleLine(trimmed)
        return normalizeMultiline(trimmed)
    }

    private fun normalizeMultiline(trimmed: String): String {
        val lines = trimmed.lines()
        val firstNonBlank = lines.firstOrNull { it.isNotBlank() } ?: return trimmed
        if (!hasAdbSubcommandPrefix(firstNonBlank.trim())) return trimmed
        val canNormalizeAll = lines.all { it.isBlank() || hasAdbSubcommandPrefix(it.trim()) }
        return if (canNormalizeAll) {
            lines.joinToString("\n") { line ->
                if (line.isBlank()) "" else normalizeSingleLine(line.trim())
            }
        } else {
            val firstIdx = lines.indexOf(firstNonBlank)
            lines.mapIndexed { index, line ->
                if (index == firstIdx) normalizeSingleLine(line.trimStart()) else line
            }.joinToString("\n")
        }
    }

    private fun hasAdbSubcommandPrefix(trimmedLine: String): Boolean {
        val parsed = readLeadingAdbPrefix(trimmedLine) ?: return false
        return parsed.subcommand == SUBCOMMAND_SHELL || parsed.subcommand == SUBCOMMAND_UNINSTALL
    }

    private fun normalizeSingleLine(trimmed: String): String {
        val parsed = readLeadingAdbPrefix(trimmed) ?: return trimmed
        return when (parsed.subcommand) {
            SUBCOMMAND_SHELL -> parsed.remainder.trim()
            SUBCOMMAND_UNINSTALL -> {
                val tail = parsed.remainder.trim()
                if (tail.isEmpty()) PM_UNINSTALL else "$PM_UNINSTALL $tail"
            }
            else -> trimmed
        }
    }

    private fun readLeadingAdbPrefix(input: String): LeadingAdbCommand? {
        var cursor = skipWhitespace(input, 0)
        val first = readToken(input, cursor)
        var result: LeadingAdbCommand? = null
        if (first?.value == ADB_BINARY) {
            cursor = first.endIndex
            result = scanAdbTokens(input, cursor)
        }
        return result
    }

    private fun scanAdbTokens(input: String, startCursor: Int): LeadingAdbCommand? {
        var cursor = startCursor
        var found: LeadingAdbCommand? = null
        var aborted = false
        while (cursor < input.length && found == null && !aborted) {
            cursor = skipWhitespace(input, cursor)
            val next = readToken(input, cursor)
            if (next == null) {
                aborted = true
            } else if (!next.value.startsWith("-")) {
                found = LeadingAdbCommand(next.value, input.substring(next.endIndex))
            } else {
                val updated = consumeFlag(input, next)
                if (updated == null) aborted = true else cursor = updated
            }
        }
        return found
    }

    private fun consumeFlag(input: String, token: TokenSlice): Int? {
        if (token.value in BOOLEAN_ADB_FLAGS) return token.endIndex
        if (token.value in ARG_ADB_FLAGS) {
            val argStart = skipWhitespace(input, token.endIndex)
            return readToken(input, argStart)?.endIndex
        }
        val isAttachedArg = token.value.length > 2 && token.value.substring(0, 2) in ARG_ADB_FLAGS
        return if (isAttachedArg) token.endIndex else null
    }

    private fun skipWhitespace(input: String, start: Int): Int {
        var i = start
        while (i < input.length && input[i].isWhitespace()) i++
        return i
    }

    private fun readToken(input: String, start: Int): TokenSlice? {
        if (start >= input.length) return null
        var i = start
        while (i < input.length && !input[i].isWhitespace()) i++
        return TokenSlice(input.substring(start, i), i)
    }

    private data class TokenSlice(val value: String, val endIndex: Int)

    private data class LeadingAdbCommand(val subcommand: String, val remainder: String)

    private const val ADB_BINARY = "adb"
    private const val SUBCOMMAND_SHELL = "shell"
    private const val SUBCOMMAND_UNINSTALL = "uninstall"
    private const val PM_UNINSTALL = "pm uninstall"
}
