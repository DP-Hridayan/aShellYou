package `in`.hridayan.ashell.core.common.domain.shell

internal object ShellCommandTokenizer {

    private val SHELL_OPERATORS = setOf(';', '|', '&', '`', '>', '<', '\n', '\r')

    fun containsShellOperators(input: String): Boolean {
        val scanner = OperatorScanner(input)
        return scanner.hasOperators()
    }

    fun tokenizeArgs(input: String): List<String>? {
        val tokenizer = ShellArgTokenizer(input)
        return tokenizer.tokenize()
    }

    private class OperatorScanner(private val input: String) {
        private var inSingle = false
        private var inDouble = false
        private var escaped = false

        fun hasOperators(): Boolean {
            var found = false
            var index = 0
            while (index < input.length && !found) {
                found = step(index)
                index++
            }
            return found
        }

        private fun step(index: Int): Boolean {
            val ch = input[index]
            val unquoted = !inSingle && !inDouble && !escaped
            val subshell = unquoted && ch == '$' && input.getOrNull(index + 1) == '('
            val isOp = unquoted && (ch in SHELL_OPERATORS || subshell)
            if (!isOp) updateQuoteState(ch)
            return isOp
        }

        private fun updateQuoteState(ch: Char) {
            if (!escaped && !inSingle && ch == '\\') {
                escaped = true
            } else {
                escaped = false
                if (ch == '\'' && !inDouble) inSingle = !inSingle
                if (ch == '"' && !inSingle) inDouble = !inDouble
            }
        }
    }

    private class ShellArgTokenizer(private val input: String) {
        private val tokens = mutableListOf<String>()
        private val current = StringBuilder()
        private var inSingle = false
        private var inDouble = false
        private var hasToken = false

        fun tokenize(): List<String>? {
            var index = 0
            while (index < input.length) {
                index = advanceChar(index)
            }
            if (!inSingle && !inDouble) flushToken()
            return if (inSingle || inDouble) null else tokens
        }

        private fun advanceChar(index: Int): Int {
            val ch = input[index]
            return when {
                inSingle -> consumeSingleQuoted(ch, index)
                ch == '\\' && index + 1 < input.length -> consumeEscaped(index)
                else -> handleUnescapedChar(ch, index)
            }
        }

        private fun consumeSingleQuoted(ch: Char, index: Int): Int {
            if (ch == '\'') inSingle = false else current.append(ch)
            hasToken = true
            return index + 1
        }

        private fun consumeEscaped(index: Int): Int {
            current.append(input[index + 1])
            hasToken = true
            return index + 2
        }

        private fun handleUnescapedChar(ch: Char, index: Int): Int {
            when {
                ch == '\'' && !inDouble -> {
                    inSingle = true
                    hasToken = true
                }
                ch == '"' -> {
                    inDouble = !inDouble
                    hasToken = true
                }
                ch.isWhitespace() && !inDouble -> flushToken()
                else -> {
                    current.append(ch)
                    hasToken = true
                }
            }
            return index + 1
        }

        private fun flushToken() {
            if (hasToken) {
                tokens.add(current.toString())
                current.clear()
                hasToken = false
            }
        }
    }
}
