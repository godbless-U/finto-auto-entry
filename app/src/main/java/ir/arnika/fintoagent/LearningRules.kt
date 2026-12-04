package ir.arnika.fintoagent

/** Conservative vocabulary for discovery only. Actual selectors retain exact observed strings. */
object LearningRules {
    fun normalize(s: String) = s.trim().replace('\u064a', '\u06cc').replace('\u0643', '\u06a9')
        .replace('\u200c', ' ').replace(Regex("\\s+"), " ").trim().trimEnd('.', '!', '\u06d4').trim()
    private val anchors = setOf("موقعیت مکانی", "ثبت تردد", "ثبت ورود و خروج", "حضور و غیاب")
    fun anchor(s: String) = normalize(s) in anchors
    fun button(a: Action, s: String): Boolean {
        val word = if (a == Action.ENTRY) "ورود" else "خروج"
        return normalize(s) in setOf(word, "ثبت $word", "ثبت تردد $word", if (a == Action.ENTRY) "ورود به محل کار" else "خروج از محل کار")
    }
    fun success(a: Action, s: String): Boolean {
        val word = if (a == Action.ENTRY) "ورود" else "خروج"
        return normalize(s) in setOf(
            "$word با موفقیت ثبت شد", "ثبت $word با موفقیت انجام شد", "$word شما با موفقیت ثبت شد",
            "تردد $word با موفقیت ثبت شد", "ثبت تردد $word با موفقیت انجام شد", "$word شما ثبت شد", "$word ثبت شد",
            "$word با موفقیت ثبت گردید", "ثبت $word موفقیت آمیز بود", "ثبت $word موفقیت آمیز است")
    }
    fun resourceId(id: String) = id.startsWith("ir.finto.attendance:id/") && id.length > "ir.finto.attendance:id/".length
}
