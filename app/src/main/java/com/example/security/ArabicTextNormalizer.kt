package com.example.security

/**
 * Arabic text normalization helper matching and improving the original prototype search behavior.
 * Strips diacritics (tashkeel), tatweel, and unifies common Arabic letter variants so queries
 * match naturally regardless of hamza/taa-marbuta/alif-maksura spelling differences.
 */
object ArabicTextNormalizer {
    private val DIACRITICS_REGEX = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u06D6-\\u06ED\\u0640]")
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun normalize(input: String): String {
        if (input.isBlank()) return ""
        return input
            .lowercase()
            .replace(DIACRITICS_REGEX, "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ٱ', 'ا')
            .replace('ؤ', 'و')
            .replace('ئ', 'ي')
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .replace(WHITESPACE_REGEX, " ")
            .trim()
    }

    fun matches(query: String, vararg fields: String): Boolean {
        val normalizedQuery = normalize(query)
        if (normalizedQuery.isEmpty()) return true
        return fields.any { normalize(it).contains(normalizedQuery) }
    }
}
