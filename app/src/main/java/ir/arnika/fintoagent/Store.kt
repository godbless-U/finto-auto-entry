package ir.arnika.fintoagent

import android.content.Context
import android.os.SystemClock
import android.os.Build
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

const val FINTO = "ir.finto.attendance"
private fun <T: Enum<T>> enumOr(v: String?, fallback: T, values: Array<T>) = values.firstOrNull { it.name == v } ?: fallback

data class Selector(val anchor: String, val id: String, val label: String, val success: String) {
    val ready: Boolean get() = anchor.isNotBlank() && LearningRules.resourceId(id) && label.isNotBlank() && success.isNotBlank() && anchor != success && label != success
    fun validFor(a: Action) = ready && LearningRules.anchor(anchor) && LearningRules.button(a, label) && LearningRules.success(a, success)
}
data class Pending(val id: String, val action: Action, val phase: Phase, val created: Long, val wall: Long, val launchTried: Boolean)

class Store(context: Context) {
    val p = context.getSharedPreferences("agent", Context.MODE_PRIVATE)
    val enabled get() = p.getBoolean("enabled", false)
    val auto get() = p.getBoolean("auto", false)
    val autoOpen get() = p.getBoolean("autoOpen", false)
    val profileVersion get() = p.getLong("profileVersion", -1)
    val attendance get() = enumOr(p.getString("attendance", null), Attendance.UNKNOWN, Attendance.values())
    val fence get() = runCatching { Fence(p.getString("lat", "")!!.toDouble(), p.getString("lon", "")!!.toDouble(), p.getInt("enter", 100), p.getInt("exit", 150), p.getInt("enterDwell", 15), p.getInt("exitDwell", 30), p.getInt("maxAccuracy", 30)) }.getOrNull()
    val pending get(): Pending? {
        val id = p.getString("eventId", null) ?: return null
        val a = Action.values().firstOrNull { it.name == p.getString("eventAction", null) } ?: return null
        return Pending(id, a, enumOr(p.getString("phase", null), Phase.REVIEW, Phase.values()), p.getLong("created", -1), p.getLong("wall", 0), p.getBoolean("launchTried", false))
    }
    fun selector(a: Action): Selector { val k = a.name; return Selector(p.getString("${k}Anchor", "")!!, p.getString("${k}Id", "")!!, p.getString("${k}Label", "")!!, p.getString("${k}Success", "")!!) }
    fun learnedVersion(a: Action) = p.getLong("${a.name}LearnedVersion", -1L)
    fun saveLearned(a: Action, s: Selector, version: Long): Boolean {
        if (enabled || version < 0 || !s.validFor(a)) return false
        val k = a.name
        return p.edit().putString("${k}Anchor", s.anchor).putString("${k}Id", s.id).putString("${k}Label", s.label)
            .putString("${k}Success", s.success).putLong("${k}LearnedVersion", version).putLong("profileVersion", -1L)
            .putBoolean("auto", false).putBoolean("autoOpen", false).commit()
    }
    fun log(msg: String) {
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val prev = p.getString("log", "")!!.lines().filter { it.isNotBlank() }.take(99)
        p.edit().putString("log", (listOf("$date | $msg") + prev).joinToString("\n")).apply()
    }
    fun evidence(a: Action?, at: Long = -1) { p.edit().putString("evidenceAction", a?.name).putLong("evidenceAt", at).apply() }
    fun create(a: Action): Boolean {
        if (!enabled || pending != null) return false
        val ok = p.edit().putString("eventId", UUID.randomUUID().toString()).putString("eventAction", a.name).putString("phase", Phase.READY.name)
            .putLong("created", SystemClock.elapsedRealtime()).putLong("wall", System.currentTimeMillis()).putBoolean("launchTried", false).commit()
        if (ok) log("تشخیص ${a.fa()}؛ هنوز در فینتو ثبت نشده")
        return ok
    }
    fun canAttempt(e: Pending): Boolean = pending?.id == e.id && Rules.canAttempt(enabled, auto, pending?.phase, SystemClock.elapsedRealtime(), e.created,
        p.getLong("evidenceAt", -1), e.action, Action.values().firstOrNull { it.name == p.getString("evidenceAction", null) })
    fun attempted(e: Pending): Boolean {
        if (!canAttempt(e)) return false
        val ok = p.edit().putString("phase", Phase.ATTEMPTED.name).commit()
        if (ok) log("درخواست ${e.action.fa()}؛ در انتظار پاسخ فینتو")
        return ok
    }
    fun markLaunch(e: Pending): Boolean = pending?.id == e.id && !e.launchTried && p.edit().putBoolean("launchTried", true).commit()
    fun review(reason: String) {
        val e = pending ?: return
        if (e.phase == Phase.REVIEW) return
        p.edit().putString("phase", Phase.REVIEW.name).commit(); evidence(null); log(reason)
    }
    fun clearEvent() { p.edit().remove("eventId").remove("eventAction").remove("phase").remove("created").remove("wall").remove("launchTried").commit(); evidence(null) }
    fun reconcile(a: Attendance, reason: String) {
        // Clear pending and persist the reconciled state in a single transaction.
        p.edit().putString("attendance", a.name).remove("eventId").remove("eventAction").remove("phase").remove("created").remove("wall").remove("launchTried").remove("evidenceAction").remove("evidenceAt").commit()
        log(reason)
    }
    fun stop() { p.edit().putBoolean("enabled", false).commit(); evidence(null); if (pending?.phase == Phase.ATTEMPTED) review("پایش متوقف شد؛ نتیجه تردد را بررسی کنید") else if (pending?.phase == Phase.READY) clearEvent(); log("پایش غیرفعال شد") }
}
fun Action.fa() = if (this == Action.ENTRY) "ورود" else "خروج"
fun Attendance.fa() = when(this) { Attendance.UNKNOWN -> "نامشخص"; Attendance.IN -> "ورود ثبت شده"; Attendance.OUT -> "خروج ثبت شده / بدون ورود باز" }

@Suppress("DEPRECATION")
fun fintoVersion(context: Context): Long = runCatching {
    val info = context.packageManager.getPackageInfo(FINTO, 0)
    if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
}.getOrDefault(-1L)
