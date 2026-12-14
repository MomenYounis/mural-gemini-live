package chat.mural.core

import java.text.Normalizer
import java.util.Locale
import java.util.UUID

data class PracticeFileItem(
    val id: String = UUID.randomUUID().toString(),
    val targetText: String,
    val meaningText: String = "",
) {
    val isSentence: Boolean
        get() = targetText.trim().split(Regex("\\s+")).count { it.isNotEmpty() } >= 4
}

data class ParsedPracticeFile(
    val suggestedTitle: String,
    val items: List<PracticeFileItem>,
    val truncatedCount: Int = 0,
)

data class PracticeSessionPack(
    val title: String,
    val languageID: String,
    val savedAsDeck: Boolean,
    val cards: List<SentenceCard>,
)

object PracticeFileParser {
    const val MAX_FILE_BYTES = 262_144
    const val MAX_ITEMS = 60
    const val MAX_ITEM_CHARS = 240
    const val MAX_TITLE_CHARS = 48
    const val DEFAULT_TITLE = "File Practice"

    private val ARABIC_SCRIPT_REGEX = Regex("[\\u0600-\\u06FF]")
    private val HEADING_REGEX = Regex("^#{1,6}\\s+(.+)$")
    private val HORIZONTAL_RULE_REGEX = Regex("^(?:\\*{3,}|-{3,}|_{3,})\\s*$")
    private val TABLE_SEPARATOR_REGEX = Regex("^\\|(?:\\s*:?-{2,}:?\\s*\\|)+\\s*$")
    private val LIST_PREFIX_REGEX = Regex("^(?:>\\s*|(?:[-*+•]|\\d+[.)])\\s+\\[[ xX]?]\\s+|\\[[ xX]?]\\s+|[-*+•]\\s+|\\d+[.)]\\s+)")
    private val MARKDOWN_LINK_REGEX = Regex("\\[([^\\]]+)]\\([^)]+\\)")
    private val WIKILINK_ALIAS_REGEX = Regex("\\[\\[[^|\\]]+\\|([^\\]]+)]]")
    private val WIKILINK_PLAIN_REGEX = Regex("\\[\\[([^\\]]+)]]")
    private val EXPLICIT_SEPARATOR_REGEX = Regex("\\t|\\s+\\|\\s+")
    private val BILINGUAL_SEPARATOR_REGEX = Regex("\\s+(?:—|–|-|:)\\s+")
    private val TITLE_FRONTMATTER_REGEX = Regex("^title\\s*:\\s*(.+)$", RegexOption.IGNORE_CASE)

    /** Normalizes text and removes control characters and unpaired UTF-16 surrogates. */
    fun sanitizeSafeText(raw: String): String {
        val normalized = Normalizer.normalize(raw, Normalizer.Form.NFC)
            .replace("\uFEFF", "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        val out = StringBuilder(normalized.length)
        var index = 0
        while (index < normalized.length) {
            val ch = normalized[index++]
            if (ch.code in 0..8 || ch.code in 11..12 || ch.code in 14..31 || ch.code == 127) {
                continue
            }
            if (ch.isLowSurrogate()) {
                continue
            }
            if (ch.isHighSurrogate()) {
                if (index < normalized.length && normalized[index].isLowSurrogate()) {
                    out.append(ch)
                    out.append(normalized[index++])
                }
                continue
            }
            out.append(ch)
        }
        return out.toString()
    }

    fun deriveTitleFromFileName(fileName: String?): String {
        val base = fileName
            ?.substringAfterLast('/')
            ?.substringAfterLast('\\')
            ?.trim()
            .orEmpty()
        if (base.isEmpty()) return DEFAULT_TITLE
        val withoutExt = base.replace(Regex("\\.(?:txt|md|markdown|text)$", RegexOption.IGNORE_CASE), "")
        val cleaned = sanitizeSafeText(withoutExt)
            .replace(Regex("[_\\-]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(MAX_TITLE_CHARS)
            .trim()
        return cleaned.ifEmpty { DEFAULT_TITLE }
    }

    fun parse(
        rawText: String,
        fileName: String? = null,
        learningLanguageID: String = "en",
    ): ParsedPracticeFile {
        val safeText = sanitizeSafeText(rawText)
        val rawLines = safeText.split('\n')
        var startIdx = 0
        var frontmatterTitle: String? = null

        // Skip optional YAML frontmatter block at the top of Markdown/Obsidian notes.
        while (startIdx < rawLines.size && rawLines[startIdx].isBlank()) {
            startIdx++
        }
        if (startIdx < rawLines.size && rawLines[startIdx].trim() == "---") {
            val closingIdx = ((startIdx + 1) until minOf(rawLines.size, startIdx + 40))
                .firstOrNull { rawLines[it].trim() == "---" || rawLines[it].trim() == "..." }
            if (closingIdx != null) {
                for (i in (startIdx + 1) until closingIdx) {
                    val match = TITLE_FRONTMATTER_REGEX.matchEntire(rawLines[i].trim())
                    if (match != null) {
                        val candidate = cleanInlineMarkdown(match.groupValues[1])
                            .take(MAX_TITLE_CHARS)
                            .trim()
                        if (candidate.isNotEmpty()) {
                            frontmatterTitle = candidate
                        }
                    }
                }
                startIdx = closingIdx + 1
            }
        }

        var headingTitle: String? = null
        var inCodeFence = false
        var inHtmlComment = false
        val uniqueItems = mutableListOf<PracticeFileItem>()
        val seenTargets = mutableSetOf<String>()

        var index = startIdx
        while (index < rawLines.size) {
            val trimmed = rawLines[index].trim()
            index++

            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                inCodeFence = !inCodeFence
                continue
            }
            if (inCodeFence) continue

            if (inHtmlComment) {
                if (trimmed.contains("-->")) inHtmlComment = false
                continue
            }
            if (trimmed.startsWith("<!--")) {
                if (!trimmed.contains("-->")) inHtmlComment = true
                continue
            }

            if (trimmed.isEmpty()) continue
            if (HORIZONTAL_RULE_REGEX.matches(trimmed) || TABLE_SEPARATOR_REGEX.matches(trimmed)) continue

            val headingMatch = HEADING_REGEX.matchEntire(trimmed)
            if (headingMatch != null) {
                if (headingTitle == null && uniqueItems.isEmpty()) {
                    val cleanedHeading = cleanInlineMarkdown(headingMatch.groupValues[1])
                        .take(MAX_TITLE_CHARS)
                        .trim()
                    if (cleanedHeading.isNotEmpty() && cleanedHeading.any { it.isLetterOrDigit() }) {
                        headingTitle = cleanedHeading
                    }
                }
                continue
            }

            val lineForParsing = if (trimmed.startsWith("|") && trimmed.endsWith("|") && trimmed.count { it == '|' } >= 2) {
                val nextNonBlank = (index until rawLines.size)
                    .asSequence()
                    .map { rawLines[it].trim() }
                    .firstOrNull { it.isNotEmpty() }
                if (nextNonBlank != null && TABLE_SEPARATOR_REGEX.matches(nextNonBlank)) {
                    // Markdown table header row above |---|---|
                    continue
                }
                val cells = trimmed.trim('|')
                    .split('|')
                    .map { cleanInlineMarkdown(it) }
                    .filter { it.isNotEmpty() }
                if (cells.isEmpty()) continue
                if (cells.size >= 2) "${cells[0]}\t${cells[1]}" else cells[0]
            } else {
                stripListPrefixes(trimmed)
            }

            val cleanedLine = cleanInlineMarkdown(lineForParsing)
            if (cleanedLine.isEmpty()) continue

            val (rawTarget, rawMeaning) = splitTargetAndMeaning(cleanedLine, learningLanguageID)
            val target = cleanItemField(rawTarget)
            val meaning = cleanItemField(rawMeaning)
            if (target.isEmpty() || target.none { it.isLetter() }) continue

            val dedupeKey = target.lowercase(Locale.ROOT)
            if (seenTargets.add(dedupeKey)) {
                uniqueItems += PracticeFileItem(
                    targetText = target,
                    meaningText = meaning,
                )
            }
        }

        val suggestedTitle = (headingTitle ?: frontmatterTitle ?: deriveTitleFromFileName(fileName))
            .take(MAX_TITLE_CHARS)
            .trim()
            .ifEmpty { DEFAULT_TITLE }
        val truncatedCount = (uniqueItems.size - MAX_ITEMS).coerceAtLeast(0)
        return ParsedPracticeFile(
            suggestedTitle = suggestedTitle,
            items = uniqueItems.take(MAX_ITEMS),
            truncatedCount = truncatedCount,
        )
    }

    private fun stripListPrefixes(line: String): String {
        var current = line.trim()
        while (true) {
            val stripped = LIST_PREFIX_REGEX.replaceFirst(current, "").trim()
            if (stripped == current) break
            current = stripped
        }
        return current
    }

    private fun cleanInlineMarkdown(text: String): String {
        var out = text.trim()
        out = WIKILINK_ALIAS_REGEX.replace(out) { it.groupValues[1] }
        out = WIKILINK_PLAIN_REGEX.replace(out) { it.groupValues[1] }
        out = MARKDOWN_LINK_REGEX.replace(out) { it.groupValues[1] }
        out = out.replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .replace("~~", "")
            .replace(Regex("(?<!\\*)\\*([^\\s*][^*]*?)\\*(?!\\*)"), "$1")
            .replace(Regex("(?<!\\w)_([^\\s_][^_]*?)_(?!\\w)"), "$1")
            .trim()
        if (out.length >= 2) {
            val wrappedDouble = (out.startsWith('"') && out.endsWith('"')) || (out.startsWith('“') && out.endsWith('”'))
            val wrappedSingle = out.startsWith('\'') && out.endsWith('\'')
            if (wrappedDouble || wrappedSingle) {
                out = out.substring(1, out.length - 1).trim()
            }
        }
        return out
    }

    private fun cleanItemField(text: String): String = text
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(MAX_ITEM_CHARS)
        .trim()

    private fun splitTargetAndMeaning(line: String, learningLanguageID: String): Pair<String, String> {
        val explicitParts = EXPLICIT_SEPARATOR_REGEX.split(line, limit = 2)
        if (explicitParts.size == 2) {
            val left = cleanInlineMarkdown(explicitParts[0])
            val right = cleanInlineMarkdown(explicitParts[1])
            if (left.isNotEmpty() && right.isNotEmpty()) {
                return orientPair(left, right, learningLanguageID)
            }
        }

        if (learningLanguageID != "ar") {
            val match = BILINGUAL_SEPARATOR_REGEX.find(line)
            if (match != null) {
                val left = cleanInlineMarkdown(line.substring(0, match.range.first))
                val right = cleanInlineMarkdown(line.substring(match.range.last + 1))
                if (left.isNotEmpty() && right.isNotEmpty()) {
                    val leftArabic = containsArabic(left)
                    val rightArabic = containsArabic(right)
                    if (leftArabic xor rightArabic) {
                        return if (rightArabic) left to right else right to left
                    }
                }
            }
        }

        return line to ""
    }

    private fun orientPair(left: String, right: String, learningLanguageID: String): Pair<String, String> {
        if (learningLanguageID != "ar") {
            val leftArabic = containsArabic(left)
            val rightArabic = containsArabic(right)
            if (leftArabic && !rightArabic) return right to left
            if (!leftArabic && rightArabic) return left to right
        }
        return left to right
    }

    private fun containsArabic(text: String): Boolean = ARABIC_SCRIPT_REGEX.containsMatchIn(text)
}
