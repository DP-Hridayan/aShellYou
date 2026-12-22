package `in`.hridayan.ashell.qstiles.data.parser

import `in`.hridayan.ashell.qstiles.data.model.MaterialIconEntry
import javax.inject.Inject

class CodepointsParser @Inject constructor() {
    fun parse(raw: String): List<MaterialIconEntry> =
        raw.lineSequence()
            .map(String::trim)
            .filter(String::isNotEmpty)
            .mapNotNull(::parseLine)
            .distinctBy(MaterialIconEntry::name)
            .toList()

    private fun parseLine(line: String): MaterialIconEntry? {
        val parts = line.split(WHITESPACE_REGEX)
        val codepoint = parts.getOrNull(HEX_INDEX)?.toIntOrNull(HEX_RADIX)
        return codepoint
            ?.takeIf { parts.size == EXPECTED_PART_COUNT && Character.isValidCodePoint(it) }
            ?.let { MaterialIconEntry(name = parts[NAME_INDEX], codepoint = it) }
    }

    companion object {
        private const val HEX_RADIX = 16
        private const val EXPECTED_PART_COUNT = 2
        private const val NAME_INDEX = 0
        private const val HEX_INDEX = 1
        private val WHITESPACE_REGEX = Regex("\\s+")
    }
}
