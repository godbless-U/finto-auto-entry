package ir.arnika.fintoagent

import java.time.LocalDate
import java.time.LocalTime

/** Physical observations are not server attendance records. */
class PhysicalTracker(initial: Attendance = Attendance.UNKNOWN) {
    private var observed = initial
    fun next(e: Evidence): Action? = Rules.action(observed, e)
    fun committed(a: Action) { observed = Rules.attendance(a) }
}

data class CorrectionDraft(val day: LocalDate, val time: LocalTime, val action: Action, val reason: String) {
    val key: String get() = "$day|${time.withSecond(0).withNano(0)}|${action.name}"
}

object CorrectionRules {
    const val MAX_BATCH = 31
    fun prepare(days: Collection<LocalDate>, time: LocalTime?, action: Action, reason: String,
                confirmed: Boolean, today: LocalDate): List<CorrectionDraft> {
        require(confirmed) { "واقعی بودن تردد را تأیید کنید" }
        require(time != null) { "ساعت را انتخاب کنید" }
        require(days.isNotEmpty() && days.size <= MAX_BATCH) { "بین ۱ تا ۳۱ روز انتخاب کنید" }
        require(days.all { it.isBefore(today) }) { "فقط روزهای گذشته مجاز هستند" }
        val clean = reason.trim()
        require(clean.isNotEmpty() && clean.length <= 500) { "دلیل اصلاح را وارد کنید (حداکثر ۵۰۰ نویسه)" }
        return days.distinct().sorted().map { CorrectionDraft(it, time.withSecond(0).withNano(0), action, clean) }
    }
    fun merge(existing: List<CorrectionDraft>, incoming: List<CorrectionDraft>): List<CorrectionDraft> {
        require((existing + incoming).distinctBy { it.key }.size <= 500) { "ظرفیت پیش‌نویس‌ها پر است؛ ابتدا موارد قدیمی را بررسی کنید" }
        return (existing + incoming).distinctBy { it.key }
    }
}
