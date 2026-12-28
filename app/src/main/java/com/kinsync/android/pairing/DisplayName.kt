package com.kinsync.android.pairing

/** Rules for the name shown to the other person; the same as the backend's (api-contract.md §4). */
object DisplayName {
    const val MAX_LENGTH = 50

    /** Text to keep in the name field while typing: no control characters and not too long. */
    fun limitInput(input: String): String {
        val withoutControlCharacters = input.filterNot { it.isISOControl() }
        val length = withoutControlCharacters.codePointCount(0, withoutControlCharacters.length)
        if (length <= MAX_LENGTH) return withoutControlCharacters
        // Count whole characters, so that an emoji is never cut in half.
        val end = withoutControlCharacters.offsetByCodePoints(0, MAX_LENGTH)
        return withoutControlCharacters.substring(0, end)
    }

    /** The name to send, or null if nothing but spaces was entered. */
    fun normalize(input: String): String? = limitInput(input).trim().ifEmpty { null }
}
