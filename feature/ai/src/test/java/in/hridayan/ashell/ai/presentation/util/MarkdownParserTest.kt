package `in`.hridayan.ashell.ai.presentation.util

import `in`.hridayan.ashell.ai.presentation.model.MessageComponent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun `parses unclosed fenced code block cleanly while streaming`() {
        val raw = "Run this command:\n```bash\ndumpsys battery"

        val parsed = MarkdownParser.parse(raw)

        assertEquals(2, parsed.size)
        assertEquals(MessageComponent.Text("Run this command:"), parsed[0])
        val code = parsed[1] as MessageComponent.CodeBlock
        assertEquals("bash", code.language)
        assertEquals("dumpsys battery", code.code)
        assertFalse(code.isClosed)
    }

    @Test
    fun `marks closed fenced code blocks as complete`() {
        val raw = "```sh\npm list packages\n```\nDone."

        val parsed = MarkdownParser.parse(raw)

        assertEquals(2, parsed.size)
        val code = parsed[0] as MessageComponent.CodeBlock
        assertEquals("sh", code.language)
        assertEquals("pm list packages", code.code)
        assertTrue(code.isClosed)
        assertEquals(MessageComponent.Text("Done."), parsed[1])
    }
}
