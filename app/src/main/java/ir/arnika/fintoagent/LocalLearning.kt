package ir.arnika.fintoagent

import android.os.SystemClock

/** In-memory, opt-in observation of one real manual registration; never performs an action. */
object LocalLearning {
    data class Candidate(val anchor: String, val id: String, val label: String, val seen: Long)
    data class Result(val action: Action, val selector: Selector, val version: Long)
    data class Session(val action: Action, val deadline: Long, val version: Long,
                       var candidate: Candidate? = null, var clickedAt: Long = -1)
    var session: Session? = null
        private set
    var result: Result? = null
        private set
    var status = "برای هر جهت یک بار تردد واقعی خود را در فینتو انجام دهید."
        private set
    fun begin(a: Action, version: Long) {
        result = null; session = Session(a, SystemClock.elapsedRealtime() + 180_000, version)
        status = "در حال یادگیری ${a.fa()}؛ دکمه واقعی تردد را در فینتو بزنید."
    }
    fun current(): Session? {
        val s = session ?: return null
        if (SystemClock.elapsedRealtime() > s.deadline || (s.clickedAt >= 0 && !Rules.fresh(SystemClock.elapsedRealtime(), s.clickedAt, 30_000))) {
            cancel("یادگیری کامل نشد؛ شناسه یا پیام اختصاصی تأیید قابل مشاهده نبود. حالت اعلان همچنان قابل استفاده است.")
            return null
        }
        return s
    }
    fun cancel(message: String = "یادگیری متوقف شد.") { session = null; result = null; status = message }
    fun finish(s: Session, success: String) {
        if (session !== s) return
        val c = s.candidate ?: return
        val selector = Selector(c.anchor, c.id, c.label, success)
        if (!selector.ready) return
        result = Result(s.action, selector, s.version); session = null
        status = "مشخصات ${s.action.fa()} از تردد واقعی مشاهده شد؛ تنظیمات را تأیید و ذخیره کنید."
    }
    fun takeResult(): Result? = result.also { result = null }
}
