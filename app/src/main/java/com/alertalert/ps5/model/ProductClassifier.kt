package com.alertalert.ps5.model

/**
 * Decides whether a listing title is an actual PS5 console (not a cover, stand, disc drive,
 * refurb or open-box unit) and which model it is.
 */
object ProductClassifier {

    private val excludedPhrases = listOf(
        "cover", "stand", "disc drive for", "skin", "charging", "charger", "not included",
        "refurb", "open box", "open-box", "pre-owned", "preowned", "renewed", "faceplate",
        "dock", "headset", "portal", "dualsense edge", "for playstation 5", "for ps5",
        "compatible with", "console only game", "decal", "cooling", "dust", "carrying",
        "travel bag", "protector", "wall mount", "replacement",
    )
    private val conditionWords = listOf(
        "refurb", "open box", "open-box", "pre-owned", "preowned", "renewed", "not included",
        "restored", "console not", "grade a", "grade b", "grade c",
    )
    private val excludedWords = Regex("\\b(used|case|fan|bag|shell|mount|grade [abc])\\b")
    private val proWord = Regex("\\bpro\\b")

    fun normalize(title: String): String =
        title.lowercase()
            .replace("®", "").replace("™", "").replace(" ", " ")
            .replace(Regex("playstation\\s*5"), "playstation 5")
            .replace(Regex("\\s+"), " ")
            .trim()

    fun classify(title: String): Ps5Model? {
        val n = normalize(title)
        val isPs5 = n.contains("playstation 5") || Regex("\\bps5\\b").containsMatchIn(n)
        if (!isPs5 || !n.contains("console")) return null
        // Condition words count anywhere; accessory words only in the main product part of the
        // title (resellers list "Console with Controller and Case", which is still a console).
        if (conditionWords.any { n.contains(it) }) return null
        val head = n.split(Regex(" with | \\+ |, | and | & ")).first()
        if (excludedPhrases.any { head.contains(it) }) return null
        if (excludedWords.containsMatchIn(head)) return null
        return when {
            proWord.containsMatchIn(n) -> Ps5Model.PRO
            n.contains("digital") -> Ps5Model.DIGITAL
            else -> Ps5Model.DISC
        }
    }

    /** Parses "$1,249.99", "1 249,99 $" or "749.99" into a number. */
    fun parsePrice(text: String?): Double? {
        if (text.isNullOrBlank()) return null
        val token = Regex("\\d[\\d,.  ]*\\d|\\d").find(text)?.value ?: return null
        val sep = maxOf(token.lastIndexOf('.'), token.lastIndexOf(','))
        val hasCents = sep >= 0 && token.length - sep - 1 == 2
        val whole = (if (hasCents) token.substring(0, sep) else token).filter { it.isDigit() }
        val cents = if (hasCents) token.substring(sep + 1) else "00"
        if (whole.isEmpty()) return null
        return "$whole.$cents".toDoubleOrNull()
    }
}
