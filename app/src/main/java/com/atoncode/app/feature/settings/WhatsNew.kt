package com.atoncode.app.feature.settings

/**
 * VIS-1: one "What's new" row shown under Settings > About > What's new.
 *
 * The list is bundled in [WhatsNewData.RAW] (a small pipe-separated text file
 * kept in code so the app can read it with no I/O and unit tests can parse it
 * directly). Newest entry first, enforced by [WhatsNewParser.parse].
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

/** The bundled data. Add one new entry for every push (newest build first). */
object WhatsNewData {
    val RAW: String = """
        # date|build|tag|text
        # tag: দেখার মতো = দৃশ্যমান পরিবর্তন ; ভেতরের কাজ = ভেতরের কাজ
        2026-12-24|205|ভেতরের কাজ|`UnifiedDiffBox` এখন `core/ui/components/UnifiedDiffBox.kt`-এ; চ্যাটের অ্যাপ্রুভাল ডায়ালগ ও এডিটরের কোড-ডিফ ডায়ালগ একই শেয়ার্ড কম্পোনেন্ট ব্যবহার করে, তাই `feature/editor` আর `feature/chat` একে অন্যের প্যাকেজ আমদানি করে না (feature→feature allow-list ১১ → ১০ ফাইল); ডিফ দেখতে আগের মতোই।
        2026-12-24|204|ভেতরের কাজ|ব্যাকগ্রাউন্ড-অনুমতি স্ট্যাটাস (`BackgroundPermissionStatus`, `readBackgroundPermissionStatus`) এখন `core/background`-এ; সেটিংস আর সেশন ফিচার আর একে অন্যের প্যাকেজ আমদানি করে না (feature→feature allow-list ১২ → ১১ ফাইল); অনুমতি-স্ট্যাটাস ও ব্যাকগ্রাউন্ড চেকের আচরণ আগের মতোই।
        2026-12-24|203|ভেতরের কাজ|`ChatStore` ইন্টারফেস এখন `core/agent/ChatStore.kt`-এ আর Room-ভিত্তিক `RoomAgentStore` ক্লাস `data/repository/RoomAgentStore.kt`-এ সরানো হয়েছে; ফলে `core` আর `data` প্যাকেজের উপর নির্ভর করে না — ArchitectureGuardTest-এর core→data allow-list এখন সম্পূর্ণ খালি (`emptyMap()`); চ্যাট ও এজেন্টের আচরণ আগের মতোই।
        2026-12-24|202|ভেতরের কাজ|`WebSearchRepository` আর `GitHubRepository` এখন `core`-এর ছোট কন্ট্র্যাক্ট (`WebSearchPreferencesSource`, `GitHubPreferencesSource`) দিয়ে প্রেফারেন্স পড়ে-লেখে, বাস্তবায়ন করে `UserPreferencesRepository`; তাই `core` আর `data.preferences`-এর উপর সরাসরি নির্ভর করে না (ArchitectureGuardTest-এর core→data allow-list ৩ → ১ ফাইল); ওয়েব সার্চ ও GitHub-এর আচরণ আগের মতোই।
        2026-12-23|201|ভেতরের কাজ|`AiResponseLanguage` আর `FallbackModelTarget` এখন pure Kotlin `domain/model`-এ সরানো হয়েছে — তাই `core` আর `data.preferences`-এর উপর নির্ভর করে না (ArchitectureGuardTest-এর core→data allow-list ৭ → ৩ ফাইল); আচরণ ও ডেটা ফরম্যাট আগের মতোই।
        2026-12-23|200|ভেতরের কাজ|চ্যাটের টুল-গ্রুপিং হেল্পারগুলো এখন shared `core/ui/chatmodel`-এ সরানো হয়েছে, তাই `core` আর কোনো ফিচার প্যাকেজের উপর নির্ভর করে না (ArchitectureGuardTest-এর core→feature allow-list এখন খালি); ব্যবহারে কোনো পরিবর্তন নেই।
        2026-12-23|199|দেখার মতো|GitHub সাইন-ইন স্ক্রিনে এখন শুধু Device Flow (প্রস্তাবিত) আর Personal Access Token — "Browser OAuth" ট্যাবটি সরানো হয়েছে কারণ অ্যাপে কোনো যাচাইকৃত App Link কলব্যাক নেই, তাই ব্রাউজার থেকে লগইন আর ফিরে আসত না; স্ক্রিনে ছোট নোটে কারণ লেখা আছে।
        2026-12-23|198|দেখার মতো|সেটিংস সার্চ এখন রেজিস্ট্রি-চালিত: যেকোনো ফলাফলে ট্যাপ করলে আসল ডায়ালগ/সেকশনে নিয়ে যায় (নতুন টেস্ট সব এন্ট্রি আসল স্ক্রিনের সাথে মিলিয়ে দেখে); পুরনো সব সার্চ-শব্দ আগের মতোই কাজ করে। প্রোভাইডার/স্কিল/MCP/কমান্ডের নাম আর সার্চে আসে না (ওগুলো আপনার নিজের ডেটা), আর যে "Diagnostics" এন্ট্রির কোনো পেজ ছিল না সেটি বাদ।
        2026-12-23|197|ভেতরের কাজ|সেটিংসের "Providers backup & restore" এন্ট্রি এখন আসল জায়গায় নিয়ে যায় — যে DATA সাব-পেজের কোনো স্ক্রিন ছিল না তা বাদ, সরাসরি AI providers কার্ডে (export/share/import/paste JSON) নিয়ে যায়; লেখাও এখন বাস্তবের সাথে মেলে।
        2026-12-23|196|ভেতরের কাজ|নিরাপত্তা: ইন-অ্যাপ ব্রাউজার এখন শুধু http(s) পেজ ও লোকাল ডেভ সার্ভার খোলে — file://, content://, javascript:, data: ব্লক, ফাইল/কনটেন্ট অ্যাক্সেস ও মিক্সড কনটেন্ট বন্ধ, পপআপ বন্ধ, Safe Browsing চালু; ব্লক হলে ব্রাউজারে লাল বার্তা দেখা যায়।
        2026-12-23|195|ভেতরের কাজ|নিরাপত্তা: ব্যাকআপ নিয়ম আর ডিফল্ট ফাঁকা টেমপ্লেট নয় — API কী ভল্ট (SharedPreferences), চ্যাট ডেটাবেস ও DataStore ফাইল এখন ফোনের ক্লাউড ব্যাকআপ ও ডিভাইস ট্রান্সফার থেকে স্পষ্টভাবে বাদ; SecurityGuardTest CI-তে এটি পাহারা দেয়।
        2026-12-23|190|ভেতরের কাজ|পরিষ্কার-পরিচ্ছন্নতা: অব্যবহৃত Gradle প্লাগিন (secrets, google-services), ৩টি অপ্রয়োজনীয় permission, ১৪টি অব্যবহৃত string ও ১টি অব্যবহৃত রঙ বাদ; অ্যাপের চেহারা ও ফিচার অপরিবর্তিত।
        2026-12-23|189|ভেতরের কাজ|নতুন ArchitectureGuardTest — প্যাকেজের সীমানা (core/data/domain/feature) ভাঙা নতুন কোড এখন CI-তেই ধরা পড়বে; Phase B শুরুর আগে restore-point ট্যাগ ও baseline তালিকা তৈরি।
        2026-12-22|182|দেখার মতো|চ্যাটে শেষ হওয়া শেল কমান্ড কার্ডে "Re-run" বাটন — এক ট্যাপে একই কমান্ড আবার নীতি-গেট ও অনুমোদনের ভেতর দিয়ে চলে (Workspace shell tool সুইচ চালু থাকলে)।
        2026-12-22|180|দেখার মতো|Settings > About-এর স্ক্রিনের নাম এখন "New Features" (মাঝের "New Futures" নামটি ঠিক করা হয়েছে); রো ও উপরের টাইটেল দুটোতেই একই নাম।
        2026-12-22|178|দেখার মতো|Settings > About-এর "কী নতুন" স্ক্রিনের নাম বদলানো হয়েছিল — চূড়ান্ত নাম "New Features"। ভেতরে একই পরিবর্তন-তালিকা, নতুনটি উপরে।
        2026-12-22|174|দেখার মতো|Settings > About-এ এখন Build নম্বর ও ছোট commit sha দেখা যায়, আর নতুন "New Features" স্ক্রিনে প্রতিটি পরিবর্তন তারিখ-সহ দেখানো হয়।
        2026-12-22|169|ভেতরের কাজ|শেল পার্সার ও কমান্ড পলিসির সোর্স ফাইল পুনরুদ্ধার (base64-পুশ দুর্ঘটনার পরে) — অ্যাপের আচরণ আগের মতোই।
        2026-12-22|167|ভেতরের কাজ|AntiGem রেফারেন্সের পোর্ট-ম্যাপ (MIX_LIST.md) সংরক্ষণ।
        2026-12-22|164|ভেতরের কাজ|শেল কমান্ডের child-process environment নিরাপদভাবে সেট করা হয়েছে।
        2026-12-21|153|দেখার মতো|"Allow shell commands" সুইচ (Settings > Agent > Commands) — ডিফল্টে বন্ধ; চালু করলেও প্রতিটি কমান্ড নীতি-গেট ও অনুমোদনের ভেতর দিয়ে যায়।
        2026-12-21|143|দেখার মতো|কমান্ড অনুমোদন ডায়ালগ: চালানোর আগে কমান্ড, কারণ, ঝুঁকি ও ওয়ার্কিং ডিরেক্টরি স্পষ্ট দেখা যায়; wildcard / $ / ব্র্যাকেট যুক্ত কমান্ড নিজে থেকে চলে না।
        2026-12-21|139|দেখার মতো|নতুন চ্যাট শেল: বটম-বার Chat · Projects · Settings, ড্রয়ার, AntiGem-ধাঁচের রঙ ও গোল্ড "Aton Gold" থিম।
    """.trimIndent()

    fun entries(): List<WhatsNewEntry> = WhatsNewParser.parse(RAW)
}
