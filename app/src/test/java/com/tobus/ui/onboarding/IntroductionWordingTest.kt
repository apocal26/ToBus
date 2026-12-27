package com.tobus.ui.onboarding

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * On 27/12/2026 a first user, seeing the introduction, asked "Can I buy the ticket too?". The button said "Take your
 * ticket", the card had a barcode and was stamped "VALID". ToBus sells no tickets: none of these words may come back.
 */
class IntroductionWordingTest {
    @Test
    fun `the introduction never looks like a ticket`() {
        val sources = File("src/main/java/com/tobus/ui/onboarding").listFiles { f -> f.extension == "kt" }!!
        assertTrue(sources.isNotEmpty())
        // Only what is shown: the two texts of tr("Italian", "English")
        val shown = Regex("tr\\(\\s*\"([^\"]*)\",\\s*\"([^\"]*)\"", RegexOption.DOT_MATCHES_ALL)
        val banned = Regex("bigliett|obliter|convalid|timbrat|\\bvalid[oa]\\b|\\bticket\\b|validat|stamped|\\bvalid\\b", RegexOption.IGNORE_CASE)
        val found = sources.flatMap { file ->
            shown.findAll(file.readText()).flatMap { it.groupValues.drop(1) }.filter(banned::containsMatchIn).map { "${file.name}: $it" }
        }.filterNot { "Not a travel ticket" in it }
        assertTrue(found.joinToString("\n"), found.isEmpty())
    }
}
