package chat.mural.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeFileParserTest {
    @Test
    fun parsesPlainTxtWordsAndSentencesAndDerivesFilenameTitle() {
        val raw = """
            resilient
            I need to weigh the trade-offs carefully.
            
            burn the midnight oil
            resilient
            We shipped the feature ahead of schedule.
        """.trimIndent()

        val parsed = PracticeFileParser.parse(raw, fileName = "backend_interview_prep.txt")
        assertEquals("backend interview prep", parsed.suggestedTitle)
        assertEquals(0, parsed.truncatedCount)
        assertEquals(4, parsed.items.size)
        assertEquals("resilient", parsed.items[0].targetText)
        assertEquals("", parsed.items[0].meaningText)
        assertFalse(parsed.items[0].isSentence)
        assertEquals("I need to weigh the trade-offs carefully.", parsed.items[1].targetText)
        assertTrue(parsed.items[1].isSentence)
        assertEquals("burn the midnight oil", parsed.items[2].targetText)
        assertEquals("We shipped the feature ahead of schedule.", parsed.items[3].targetText)
    }

    @Test
    fun parsesObsidianMarkdownHeadingsListsCheckboxesTablesCodeBlocksAndLinks() {
        val raw = """
            ---
            tags: [english, daily]
            title: Frontmatter Fallback
            ---
            # System Design Vocabulary

            <!-- hidden note -->
            - **bottleneck**
            * `throughput`
            1. [ ] [[horizontal scaling]]
            2. [x] Look at [[distributed_cache|distributed cache]] for read-heavy workloads.
            > "Keep the architecture _simple_ and testable."

            ```kotlin
            val ignored = "code_snippet_should_not_appear"
            ```
            ~~~
            another ignored block
            ~~~

            ---
            | Phrase | Meaning |
            | --- | --- |
            | failover | التبديل التلقائي عند الفشل |
        """.trimIndent()

        val parsed = PracticeFileParser.parse(raw, fileName = "notes.md")
        assertEquals("System Design Vocabulary", parsed.suggestedTitle)
        val targets = parsed.items.map { it.targetText }
        assertEquals(
            listOf(
                "bottleneck",
                "throughput",
                "horizontal scaling",
                "Look at distributed cache for read-heavy workloads.",
                "Keep the architecture simple and testable.",
                "failover",
            ),
            targets,
        )
        assertEquals("التبديل التلقائي عند الفشل", parsed.items.last().meaningText)
        assertFalse(targets.any { it.contains("ignored") || it.contains("Phrase") })
    }

    @Test
    fun keepsEnglishHyphensAndDashesUnsplitWhileSplittingBilingualLinesInBothDirections() {
        val raw = """
            trade-offs
            well-known
            My goal is simple - speak naturally.
            Note: always benchmark before optimizing.
            burn the midnight oil - يسهر للشغل
            مرن - resilient
            bottleneck | عنق الزجاجة
            catch up	يلحق بـ
        """.trimIndent()

        val parsed = PracticeFileParser.parse(raw, fileName = "mixed.txt", learningLanguageID = "en")
        assertEquals(8, parsed.items.size)

        assertEquals("trade-offs" to "", parsed.items[0].targetText to parsed.items[0].meaningText)
        assertEquals("well-known" to "", parsed.items[1].targetText to parsed.items[1].meaningText)
        assertEquals("My goal is simple - speak naturally." to "", parsed.items[2].targetText to parsed.items[2].meaningText)
        assertEquals("Note: always benchmark before optimizing." to "", parsed.items[3].targetText to parsed.items[3].meaningText)
        assertEquals("burn the midnight oil" to "يسهر للشغل", parsed.items[4].targetText to parsed.items[4].meaningText)
        assertEquals("resilient" to "مرن", parsed.items[5].targetText to parsed.items[5].meaningText)
        assertEquals("bottleneck" to "عنق الزجاجة", parsed.items[6].targetText to parsed.items[6].meaningText)
        assertEquals("catch up" to "يلحق بـ", parsed.items[7].targetText to parsed.items[7].meaningText)
    }

    @Test
    fun sanitizesControlCharactersUnpairedSurrogatesAndCapsAtMaxItems() {
        val dirtyControlLine = "\uFEFF\u0000keep\u0007 calm\uD800 and carry on"
        val manyLines = (1..75).joinToString("\n") { "target phrase number $it" }
        val parsed = PracticeFileParser.parse("$dirtyControlLine\n$manyLines", fileName = "large_deck.md")

        assertEquals(PracticeFileParser.MAX_ITEMS, parsed.items.size)
        assertEquals(16, parsed.truncatedCount)
        val first = parsed.items.first().targetText
        assertEquals("keep calm and carry on", first)
        assertTrue(first.none { it.code in 0..8 || it.code in 11..12 || it.code in 14..31 || it.code == 127 || it.isSurrogate() })
    }
}
