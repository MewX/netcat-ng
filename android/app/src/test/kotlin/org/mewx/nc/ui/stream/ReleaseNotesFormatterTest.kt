package org.mewx.nc.ui.stream

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseNotesFormatterTest {

    @Test
    fun formatsHeadingsFirmwareTablesCodeLinksBulletsAndStripsHtml() {
        val raw = """
            **Supports Firmware 1.00-14.42**

            ## ⚠️ Pick the right build

            | Your firmware | Download |
            |---|---|
            | **13.60 and below** | `kstuff.elf` |
            | **14.00–14.42** | `kstuff-14xx.elf` |

            - Fixed rest mode crash (see [issue #17](https://example.com/17))<br>
            <img src="https://example.com/badge.svg" />
            ---
            Plain summary line.
        """.trimIndent()

        val plain = ReleaseNotesFormatter.toPlainText(raw)
        assertTrue(plain.contains("Supports Firmware 1.00-14.42"))
        assertTrue(plain.contains("⚠️ Pick the right build"))
        assertTrue(plain.contains("Your firmware | Download"))
        assertTrue(plain.contains("• 13.60 and below → kstuff.elf"))
        assertTrue(plain.contains("• 14.00–14.42 → kstuff-14xx.elf"))
        assertTrue(plain.contains("• Fixed rest mode crash (see issue #17)"))
        assertTrue(plain.contains("Plain summary line."))
        assertFalse("Raw markdown divider should be omitted", plain.contains("|---|"))
        assertFalse("Raw HTML img tag should be stripped", plain.contains("<img"))
        assertFalse("Raw URL should be collapsed to link text", plain.contains("https://example.com/17"))

        val annotated = ReleaseNotesFormatter.toAnnotatedString(
            raw = raw,
            headingColor = Color.Blue,
            codeBackground = Color.LightGray,
            codeColor = Color.Black,
            mutedColor = Color.Gray
        )
        assertTrue(annotated.text.contains("kstuff.elf"))
        assertTrue(annotated.spanStyles.isNotEmpty())
        assertEquals("", ReleaseNotesFormatter.toPlainText("   "))
    }
}
