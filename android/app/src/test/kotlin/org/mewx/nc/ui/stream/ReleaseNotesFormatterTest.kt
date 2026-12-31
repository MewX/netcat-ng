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

    @Test
    fun preservesCliAngleBracketPlaceholdersStripsLinkedBadgesAndKeepsEmptyTableCellsAligned() {
        val raw = """
            [![CI Build](https://img.shields.io/badge/build-passing-green.svg)](https://github.com/demo/repo/actions)
            <!-- hidden HTML comment -->
            Usage: `nc <host> <port> < payload.elf` or send to <phone-ip>.
            <details><summary>Changelog</summary><b>Fixed</b></details>

            | Firmware | Variant | Notes |
            |---|---|---|
            | 14.00 | | Stable |
        """.trimIndent()

        val plain = ReleaseNotesFormatter.toPlainText(raw)
        assertFalse("Linked image badge must not leave []() markdown artifacts", plain.contains("]("))
        assertFalse("Linked image badge URL must be stripped", plain.contains("github.com/demo/repo/actions"))
        assertFalse("HTML comments must be stripped", plain.contains("hidden HTML comment"))
        assertFalse("Real HTML tags must be stripped", plain.contains("<details>"))
        assertTrue("CLI <host> placeholder must be preserved", plain.contains("<host>"))
        assertTrue("CLI <port> placeholder must be preserved", plain.contains("<port>"))
        assertTrue("CLI <phone-ip> placeholder must be preserved", plain.contains("<phone-ip>"))
        assertTrue("Empty interior table cell must stay aligned with placeholder", plain.contains("• 14.00 — — — Stable"))
    }
}
