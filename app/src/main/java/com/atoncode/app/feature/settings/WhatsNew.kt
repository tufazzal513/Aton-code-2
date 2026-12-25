package com.atoncode.app.feature.settings

/**
 * VIS-1: one "What's new" row shown under Settings > About > What's new.
 *
 * The list is bundled in [WhatsNewData.RAW] (a small pipe-separated text file
 * kept in code so the app can read it with no I/O and unit tests can parse it
 * directly). It holds ONLY the current build's entry (user rule 2026-12-24):
 * every push replaces that single entry; older notes stay in git history.
 */
data class WhatsNewEntry(
    val date: String,
    val buildNumber: String,
    val tag: WhatsNewTag,
    val text: String
)

/** The two tags the user asked for, in Bengali. */
enum class WhatsNewTag(val label: String) {
    VISIBLE("দেখার মতো"),
    INTERNAL("ভেতরের কাজ")
}

object WhatsNewParser {
    /**
     * Parses the bundled data: one entry per non-blank line, fields separated
     * by `|` — `date|build|tag|text`. Lines starting with `#` are comments.
     * Returns entries sorted newest-first (numeric build number descending,
     * ties by date descending; non-numeric builds last in file order).
     * Malformed lines are skipped instead of crashing the About screen.
     */
    fun parse(raw: String): List<WhatsNewEntry> {
        val out = mutableListOf<WhatsNewEntry>()
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            val parts = trimmed.split('|', limit = 4)
            if (parts.size != 4) continue
            val date = parts[0].trim()
            val build = parts[1].trim()
            val tag = when (parts[2].trim()) {
                WhatsNewTag.VISIBLE.label, "VISIBLE" -> WhatsNewTag.VISIBLE
                WhatsNewTag.INTERNAL.label, "INTERNAL" -> WhatsNewTag.INTERNAL
                else -> continue
            }
            val text = parts[3].trim()
            if (date.isEmpty() || build.isEmpty() || text.isEmpty()) continue
            out += WhatsNewEntry(date, build, tag, text)
        }
        return out.sortedWith(
            compareByDescending<WhatsNewEntry> { it.buildNumber.toIntOrNull() ?: -1 }
                .thenByDescending { it.date }
        )
    }
}

/**
 * The bundled data: exactly ONE entry, the current build's changes.
 * Every push REPLACES that line (never append older entries — git history keeps them).
 */
object WhatsNewData {
    val RAW: String = """
        # date|build|tag|text
        # tag: দেখার মতো = দৃশ্যমান পরিবর্তন ; ভেতরের কাজ = ভেতরের কাজ
        # RULE: only the CURRENT build's entry lives here; every push replaces this line.
        2026-12-25|211|দেখার মতো|থিম গ্যালারি ও কাস্টম থিমে রঙ বাছাই সহজ হয়েছে — প্রতিটি রঙের বাক্সে সোয়াচ ট্যাপ করলে স্যাচুরেশন/ব্রাইটনেস স্কয়ার, হিউ স্লাইডার, গাইড প্যালেট ও সাম্প্রতিক রং; রঙ বাছলে সঙ্গে সঙ্গে লাইভ প্রিভিউ বদলায়, হেক্স লিখলেও পিকার মেলে, ভুল হেক্সে এরর ও কম কনট্রাস্টে সতর্কতা, Reset/Cancel আগের রঙ ফেরায়।
    """.trimIndent()

    fun entries(): List<WhatsNewEntry> = WhatsNewParser.parse(RAW)
}
