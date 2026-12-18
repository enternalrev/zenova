package ai.zenova.assistant.voice

/** Detects "Zenova" (and common mishearings) at the start of or inside an utterance. */
object WakeWord {
    private val builtIn = listOf(
        "zenova", "zenovia", "senova", "xenova", "zenover", "zanova", "zenovah",
        "zenobia", "zenoba", "zenobya", "cenova", "zenov", "genova", "zenava",
    )
    private val prefixes = setOf("hey", "ok", "okay", "hi", "hello", "yo", "oye", "hola")

    data class Match(val command: String, val wakePhrase: String)

    fun parsePhrases(stored: String, remote: List<String>): List<String> {
        val fromStored = stored.split(',', '\n').map { normalize(it) }.filter { it.isNotBlank() }
        val fromRemote = remote.map { normalize(it) }.filter { it.isNotBlank() }
        return (fromStored + fromRemote).distinct()
    }

    private fun normalize(s: String): String =
        s.lowercase().replace('’', '\'').replace(Regex("[^\\p{L}\\p{N}' ]"), " ")
            .replace(Regex("\\s+"), " ").trim()

    private fun isWakeToken(word: String): Boolean {
        if (word in builtIn) return true
        if (word.length >= 5 && word.startsWith("zenov")) return true
        if (word.length >= 5 && word.startsWith("senov")) return true
        if (word.length >= 5 && editDistance(word, "zenova") <= 1) return true
        return false
    }

    private fun editDistance(a: String, b: String): Int {
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            dp[i][j] = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost)
        }
        return dp[a.length][b.length]
    }

    /**
     * Returns the command after the wake word (may be empty when only "Zenova" was said),
     * or null when the text does not contain the wake word.
     */
    fun match(text: String, phrases: List<String>): Match? {
        val norm = normalize(text)
        if (norm.isBlank()) return null
        val words = norm.split(' ')
        // 1. Exact configured phrases (multi-word first)
        for (phrase in phrases.sortedByDescending { it.length }) {
            val pWords = phrase.split(' ')
            val idx = indexOfSequence(words, pWords)
            if (idx >= 0) {
                val after = words.drop(idx + pWords.size)
                val before = words.take(idx)
                // If the wake phrase is at the start (possibly after hey/ok), the rest is the command.
                if (before.all { it in prefixes } || before.isEmpty()) {
                    return Match(after.joinToString(" ").trim(), phrase)
                }
            }
        }
        // 2. Fuzzy single wake token anywhere
        for ((i, w) in words.withIndex()) {
            if (isWakeToken(w)) {
                val before = words.take(i)
                val after = words.drop(i + 1)
                if (before.isEmpty() || before.all { it in prefixes }) {
                    return Match(after.joinToString(" ").trim(), w)
                }
            }
        }
        return null
    }

    private fun indexOfSequence(words: List<String>, seq: List<String>): Int {
        if (seq.isEmpty() || seq.size > words.size) return -1
        for (i in 0..words.size - seq.size) {
            var ok = true
            for (j in seq.indices) if (words[i + j] != seq[j]) { ok = false; break }
            if (ok) return i
        }
        return -1
    }
}
