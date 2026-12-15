package dev.busung.s25uroot

/**
 * The leading method/module/feature name of a log message, when it has one.
 *
 * Only the start of the line is emphasised: a module named mid-sentence
 * ("Root shell: Shizuku route unavailable", a file list mentioning
 * susfs_guard_lkm) stays in the base colour, because highlighting every
 * mention turns the whole log into confetti and the eye stops landing
 * anywhere. The leading phrase is what a reader scans for first.
 *
 * Pure (no Compose) so the range can be unit-tested; the row styles it.
 */
internal data class LogHighlight(val start: Int, val end: Int)

// Longest alternatives first within each family, so "Root shell" wins over a
// bare token and "SusFS activation finished" over "SusFS activation".
// The captured group is the phrase itself (plus its trailing colon, when
// present); an optional run-log bracket ("[*] ", "[+] ", "[!] ") before it
// is not part of the span.
private val LEADING_PATTERN = Regex(
    """(?i)^\s*(?:\[\*\]|\[\+\]|\[!\])?\s*((?:Root shell|SusFS installed-app selection|SusFS activation finished|SusFS activation|Run finished|Run started|Run failed|Run stopped|Run held|Boot settle|Gate decision|Transport Shizuku|Shizuku ready|su could not start|Asking Shizuku|SusFS|KernelSU|ksud|enabled_features|late-load|insmod|loader|Shizuku|Staging|Boot|Run)\b:?)\s*""",
)

/**
 * The leading highlight of [message], or null when it does not start with a
 * known method/module/feature name.
 */
internal fun logHighlight(message: String): LogHighlight? {
    val match = LEADING_PATTERN.find(message) ?: return null
    val group = match.groups[1] ?: return null
    return LogHighlight(group.range.first, group.range.last + 1)
}

/** [logHighlight] as a list, for callers that iterate uniformly. */
internal fun logHighlights(message: String): List<LogHighlight> =
    listOfNotNull(logHighlight(message))
