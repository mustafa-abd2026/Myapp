package com.example.security

/**
 * Pure, unit-testable cursor-aware interception logic for the hidden portal trigger.
 * Scans suffixes ending at the current cursor position (lengths 4..32) without storing
 * or leaking the passcode length, and cleanly removes ONLY the matched passcode slice
 * while preserving all surrounding text.
 */
object SecretGateway {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 32

    data class InterceptionResult(
        val matched: Boolean,
        val cleanedText: String,
        val newCursor: Int,
        val matchedCode: String = "",
    )

    /**
     * Checks suffixes ending at [cursor] inside [text] using [matcher].
     * When matched, returns cleaned text with only the matched substring removed.
     */
    fun scanAtCursor(
        text: String,
        cursor: Int,
        matcher: (candidate: String) -> Boolean,
    ): InterceptionResult {
        if (text.length < MIN_LENGTH) {
            return InterceptionResult(false, text, cursor.coerceIn(0, text.length))
        }
        val safeCursor = cursor.coerceIn(0, text.length)
        val maxCandidateLen = minOf(MAX_LENGTH, safeCursor)
        for (len in MIN_LENGTH..maxCandidateLen) {
            val start = safeCursor - len
            val candidate = text.substring(start, safeCursor)
            if (matcher(candidate)) {
                val cleaned = text.removeRange(start, safeCursor)
                return InterceptionResult(
                    matched = true,
                    cleanedText = cleaned,
                    newCursor = start.coerceIn(0, cleaned.length),
                    matchedCode = candidate,
                )
            }
        }
        return InterceptionResult(false, text, safeCursor)
    }

    /** Validates passcode rules from the original prototype (4..32 chars, no edge whitespace). */
    fun validateNewPasscode(code: String, confirm: String): String? {
        if (code.length < MIN_LENGTH) {
            return "يجب أن يتكون الرمز السري من 4 أحرف أو أرقام على الأقل"
        }
        if (code.length > MAX_LENGTH) {
            return "الحد الأقصى للرمز السري هو 32 حرفاً أو رقماً"
        }
        if (code != code.trim()) {
            return "لا يُسمح بمسافات في بداية أو نهاية الرمز السري"
        }
        if (code != confirm) {
            return "الرمز السري وتأكيده غير متطابقين"
        }
        return null
    }
}
