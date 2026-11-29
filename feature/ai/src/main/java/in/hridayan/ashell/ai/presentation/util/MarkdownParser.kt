package `in`.hridayan.ashell.ai.presentation.util

import `in`.hridayan.ashell.ai.presentation.model.MessageComponent

private val CODE_BLOCK_REGEX = Regex("```(\\w*)\\n(.*?)```", RegexOption.DOT_MATCHES_ALL)
private val UNCLOSED_CODE_BLOCK_REGEX = Regex("(?:^|\\n)```(\\w*)\\n(.*)$", RegexOption.DOT_MATCHES_ALL)

/**
 * Splits a model reply into prose and fenced code blocks.
 *
 * Also handles unclosed opening fences while streaming so half-streamed command blocks render
 * directly inside a code card instead of flashing as raw markdown until the closing fence arrives.
 */
internal object MarkdownParser {

    fun parse(content: String): List<MessageComponent> {
        val components = mutableListOf<MessageComponent>()
        var lastIndex = 0

        CODE_BLOCK_REGEX.findAll(content).forEach { match ->
            appendTextComponent(components, content.substring(lastIndex, match.range.first))
            components.add(
                MessageComponent.CodeBlock(
                    language = match.groupValues[1],
                    code = match.groupValues[2].trim(),
                    isClosed = true,
                )
            )
            lastIndex = match.range.last + 1
        }

        appendTail(components, content.substring(lastIndex))
        return components
    }

    private fun appendTail(components: MutableList<MessageComponent>, tail: String) {
        val unclosed = UNCLOSED_CODE_BLOCK_REGEX.find(tail)
        if (unclosed == null) {
            appendTextComponent(components, tail)
            return
        }
        appendTextComponent(components, tail.substring(0, unclosed.range.first))
        components.add(
            MessageComponent.CodeBlock(
                language = unclosed.groupValues[1],
                code = unclosed.groupValues[2].trimEnd(),
                isClosed = false,
            )
        )
    }

    private fun appendTextComponent(components: MutableList<MessageComponent>, text: String) {
        if (text.isNotBlank()) {
            components.add(MessageComponent.Text(text.trim()))
        }
    }
}
