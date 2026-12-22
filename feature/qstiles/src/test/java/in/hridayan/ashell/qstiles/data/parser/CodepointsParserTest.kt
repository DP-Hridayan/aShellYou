package `in`.hridayan.ashell.qstiles.data.parser

import `in`.hridayan.ashell.qstiles.data.model.MaterialIconEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class CodepointsParserTest {

    private val parser = CodepointsParser()

    @Test
    fun parse_handlesLfCrlfAndCrLineEndingsIdentically() {
        val lf = "terminal eb8e\nsettings e8b8\n"
        val crlf = "terminal eb8e\r\nsettings e8b8\r\n"
        val cr = "terminal eb8e\rsettings e8b8\r"

        val expected = listOf(
            MaterialIconEntry(name = "terminal", codepoint = 0xeb8e),
            MaterialIconEntry(name = "settings", codepoint = 0xe8b8),
        )

        assertEquals(expected, parser.parse(lf))
        assertEquals(expected, parser.parse(crlf))
        assertEquals(expected, parser.parse(cr))
    }

    @Test
    fun parse_deduplicatesNamesKeepingFirstEntry() {
        val raw = """
            flourescent ec31
            flourescent f00d
            fluorescent ec31
        """.trimIndent()

        val expected = listOf(
            MaterialIconEntry(name = "flourescent", codepoint = 0xec31),
            MaterialIconEntry(name = "fluorescent", codepoint = 0xec31),
        )

        assertEquals(expected, parser.parse(raw))
    }

    @Test
    fun parse_skipsBlankAndMalformedLinesAndTrimsWhitespace() {
        val raw = "\n   \n  wifi   e63e  \ninvalid_line\nbad_hex zzzz\ntoo_high 110000\na b c\nhome e88a\n"

        val expected = listOf(
            MaterialIconEntry(name = "wifi", codepoint = 0xe63e),
            MaterialIconEntry(name = "home", codepoint = 0xe88a),
        )

        assertEquals(expected, parser.parse(raw))
    }
}
