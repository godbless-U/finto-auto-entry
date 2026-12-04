package ir.arnika.fintoagent

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.os.*
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Narrow, opt-in adapter. No coordinate taps, credentials, lock-screen actions or retries. */
class FintoAccessibility : AccessibilityService() {
    companion object {
        var available = false
            private set
    }
    private lateinit var store: Store
    private lateinit var batch: CorrectionBatchAdapter
    private val handler = Handler(Looper.getMainLooper())
    private var watchingId: String? = null
    private var attemptedAt = 0L
    private var lastOwnButton: String? = null
    private var lastOwnClickAt = -1L
    private var connected = false
    private fun unlocked() = getSystemService(PowerManager::class.java)?.isInteractive == true && getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false && getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == false
    override fun onServiceConnected() {
        super.onServiceConnected(); store = Store(this); batch = CorrectionBatchAdapter(CorrectionStore(this)); connected = true; available = true
        batch.stop("اتصال مجدد سرویس؛ ارسال قبلی تکرار نمی‌شود.")
        // Fail closed after a service restart if the prior tap could have happened.
        if (store.pending?.phase == Phase.ATTEMPTED) store.review("سرویس دوباره متصل شد؛ نتیجه تردد نامشخص است")
        handler.removeCallbacksAndMessages(null); handler.post(loop)
    }
    private val loop = object: Runnable {
        override fun run() {
            if (!connected) return
            if (BatchSession.current != null) {
                val root = rootInActiveWindow
                try { batch.tick(root, unlocked(), fintoVersion(this@FintoAccessibility)) { if(unlocked()) rootInActiveWindow else null } } finally { root?.recycle() }
                handler.postDelayed(this, 1000L); return
            }
            if (!store.enabled && !LocationMonitor.running && unlocked()) observeLearning(null)
            if (store.enabled && store.auto && LocationMonitor.running) {
                val e = store.pending
                if (e != null && unlocked()) {
                    inspect(e)
                    val latest = store.pending
                    // Optional best-effort launch; platform may block it. Notification remains the fallback.
                    if (latest != null && latest.id == e.id && store.profileVersion >= 0 && fintoVersion(this@FintoAccessibility) == store.profileVersion && store.autoOpen && !fintoForeground() && store.canAttempt(latest) && !latest.launchTried && store.selector(latest.action).validFor(latest.action)) {
                        if (store.markLaunch(latest)) runCatching {
                            packageManager.getLaunchIntentForPackage(FINTO)?.let { startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }.onFailure { store.log("باز کردن خودکار فینتو ممکن نشد؛ از اعلان استفاده کنید") }
                    }
                }
                if (e?.phase == Phase.ATTEMPTED && watchingId == e.id && SystemClock.elapsedRealtime() - attemptedAt > 30_000) {
                    if (store.pending?.id == e.id && store.pending?.phase == Phase.ATTEMPTED) store.review("تأیید فینتو مشاهده نشد؛ بررسی دستی لازم است")
                    watchingId = null
                }
            }
            handler.postDelayed(this, 2000L)
        }
    }
    private fun fintoForeground(): Boolean {
        val root = rootInActiveWindow ?: return false
        try { return root.packageName?.toString() == FINTO } finally { root.recycle() }
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!connected || event == null || event.packageName?.toString() != FINTO || !unlocked()) return
        if (BatchSession.current != null) return // exclusive UI ownership during reviewed correction batch
        if (!store.enabled && !LocationMonitor.running) { observeLearning(event); return }
        if (!store.enabled || !store.auto || !LocationMonitor.running) return
        // A manually clicked attendance button has an unknown outcome. Never race it.
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED && store.pending?.phase != Phase.ATTEMPTED) {
            val source = event.source
            if (source != null) {
                try {
                    if (source.viewIdResourceName == lastOwnButton && Rules.fresh(SystemClock.elapsedRealtime(), lastOwnClickAt, 2500L)) return
                    if (Action.values().any { a -> val s = store.selector(a); s.validFor(a) && source.viewIdResourceName == s.id }) {
                        store.reconcile(Attendance.UNKNOWN, "اقدام دستی در فینتو مشاهده شد؛ وضعیت را دوباره همگام کنید")
                        store.stop(); stopService(Intent(this, LocationMonitor::class.java)); return
                    }
                } finally { source.recycle() }
            }
        }
        store.pending?.let { inspect(it) }
    }
    /** Bounded scan only during explicit local learning; no UI interaction. */
    private data class Visible(val anchor: String?, val buttons: List<Pair<String, String>>, val successes: Set<String>)
    private fun visible(root: AccessibilityNodeInfo, a: Action): Visible {
        var anchor: String? = null
        val buttons = mutableListOf<Pair<String, String>>()
        val successes = mutableSetOf<String>()
        var remaining = 400
        fun visit(n: AccessibilityNodeInfo, depth: Int) {
            if (--remaining < 0 || depth > 30 || n.packageName?.toString() != FINTO || n.isPassword) return
            if (n.isVisibleToUser) {
                val texts = listOfNotNull(n.text?.toString()?.trim(), n.contentDescription?.toString()?.trim()).distinct()
                if (anchor == null) anchor = texts.firstOrNull(LearningRules::anchor)
                texts.filter { LearningRules.success(a, it) }.forEach { successes.add(it) }
                val id = n.viewIdResourceName
                if (id != null && LearningRules.resourceId(id) && n.isEnabled && n.isClickable) {
                    texts.firstOrNull { LearningRules.button(a, it) }?.let { buttons.add(id to it) }
                }
            }
            for (i in 0 until n.childCount) {
                if (remaining <= 0) break
                val child = n.getChild(i) ?: continue
                try { visit(child, depth + 1) } finally { child.recycle() }
            }
        }
        visit(root, 0)
        return Visible(anchor, buttons, successes)
    }
    private fun observeLearning(event: AccessibilityEvent?) {
        val s = LocalLearning.current() ?: return
        if (store.enabled || LocationMonitor.running || fintoVersion(this) != s.version) { LocalLearning.cancel(); return }
        val now = SystemClock.elapsedRealtime()
        // Observe the actual manual click before the window changes. Never press a button in learning mode.
        if (s.clickedAt < 0 && event?.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            val c = s.candidate
            val source = event.source
            if (source != null) try {
                if (c != null && Rules.fresh(now, c.seen, 5000) && source.packageName?.toString() == FINTO && !source.isPassword &&
                    source.viewIdResourceName == c.id && (source.text?.toString()?.trim() == c.label || source.contentDescription?.toString()?.trim() == c.label)) s.clickedAt = now
            } finally { source.recycle() }
        }
        val root = rootInActiveWindow ?: return
        try {
            if (root.packageName?.toString() != FINTO) return
            val v = visible(root, s.action)
            if (s.clickedAt >= 0) {
                // Only a new, direction-specific success message after a manual click qualifies.
                if (Rules.fresh(now, s.clickedAt, 30_000) && v.successes.size == 1) finishLearning(s, v.successes.single())
            } else {
                val b = v.buttons.singleOrNull()
                s.candidate = if (v.anchor != null && b != null && v.successes.isEmpty()) LocalLearning.Candidate(v.anchor, b.first, b.second, now) else null
            }
        } finally { root.recycle() }
    }
    private fun finishLearning(s: LocalLearning.Session, success: String) {
        val c = s.candidate ?: return
        val selector = Selector(c.anchor, c.id, c.label, success)
        if (store.saveLearned(s.action, selector, s.version)) {
            store.log("پروفایل ${s.action.fa()} از اقدام واقعی مشاهده و به صورت محلی ذخیره شد؛ فعال سازی لازم است")
            LocalLearning.finish(s, success)
        }
    }
    private fun matchingText(root: AccessibilityNodeInfo, text: String): Boolean {
        if (text.isBlank()) return false
        val nodes = root.findAccessibilityNodeInfosByText(text) ?: return false
        try { return nodes.any { it.packageName?.toString() == FINTO && it.isVisibleToUser && (it.text?.toString()?.trim() == text || it.contentDescription?.toString()?.trim() == text) } }
        finally { nodes.forEach { it.recycle() } }
    }
    private fun inspect(e: Pending) {
        if (!unlocked() || !store.enabled || !store.auto || !LocationMonitor.running) return
        if (store.profileVersion < 0 || fintoVersion(this) != store.profileVersion) {
            store.review("نسخه فینتو تغییر کرده؛ اتصال باید دوباره تأیید شود")
            store.stop(); stopService(Intent(this, LocationMonitor::class.java)); return
        }
        val selector = store.selector(e.action)
        if (!selector.validFor(e.action)) return
        val root = rootInActiveWindow ?: return
        try {
            // Never inspect node content from another package.
            if (root.packageName?.toString() != FINTO) return
            if (e.phase == Phase.ATTEMPTED && watchingId == e.id) {
                if (SystemClock.elapsedRealtime() - attemptedAt <= 30_000 && matchingText(root, selector.success) && store.pending?.id == e.id && store.pending?.phase == Phase.ATTEMPTED) {
                    store.reconcile(Rules.attendance(e.action), "پیام تأیید ${e.action.fa()} در رابط فینتو مشاهده شد")
                    getSystemService(android.app.NotificationManager::class.java)?.cancel(LocationMonitor.EVENT)
                    watchingId = null
                }
                return
            }
            if (!store.canAttempt(e) || !matchingText(root, selector.anchor) || matchingText(root, selector.success)) return
            val nodes = root.findAccessibilityNodeInfosByViewId(selector.id) ?: return
            try {
                val buttons = nodes.filter { it.packageName?.toString() == FINTO && it.isVisibleToUser && it.isEnabled && it.isClickable &&
                    (it.text?.toString()?.trim() == selector.label || it.contentDescription?.toString()?.trim() == selector.label) }
                if (buttons.size != 1 || !store.attempted(e)) return
                // Persist ATTEMPTED before any click; an uncertain result must never retry automatically.
                watchingId = e.id; attemptedAt = SystemClock.elapsedRealtime(); lastOwnButton = selector.id; lastOwnClickAt = attemptedAt
                val clicked = runCatching { buttons.single().performAction(AccessibilityNodeInfo.ACTION_CLICK) }.getOrDefault(false)
                if (!clicked) { store.review("فشردن دکمه تأیید نشد؛ بررسی دستی لازم است"); watchingId = null }
            } finally { nodes.forEach { it.recycle() } }
        } finally { root.recycle() }
    }
    override fun onInterrupt() { if (::batch.isInitialized) batch.stop("سرویس متوقف شد؛ نتیجه موارد اقدام‌شده را بررسی کنید"); if (connected && store.pending?.phase == Phase.ATTEMPTED) store.review("Accessibility متوقف شد؛ نتیجه را بررسی کنید") }
    override fun onDestroy() { if (::batch.isInitialized) batch.stop("سرویس قطع شد؛ نتیجه موارد اقدام‌شده را بررسی کنید"); if (LocalLearning.session != null) LocalLearning.cancel(); connected = false; available = false; handler.removeCallbacksAndMessages(null); if (::store.isInitialized && store.pending?.phase == Phase.ATTEMPTED) store.review("سرویس قطع شد؛ نتیجه را بررسی کنید"); super.onDestroy() }
}
