package ir.arnika.fintoagent

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.*
import android.os.*
import android.content.pm.PackageManager.PERMISSION_GRANTED
import kotlin.math.roundToInt

class LocationMonitor : Service(), LocationListener {
    private lateinit var store: Store
    private lateinit var lm: LocationManager
    private lateinit var nm: NotificationManager
    private var engine: FenceEngine? = null
    private lateinit var corrections: CorrectionStore
    private var physical = PhysicalTracker()
    private val handler = Handler(Looper.getMainLooper())
    private var lastFix = -1L
    private var lastStatus = "در انتظار GPS"
    private var started = false
    companion object { const val MONITOR = 101; const val EVENT = 102; const val STOP = "ir.arnika.fintoagent.STOP"; @Volatile var running = false }
    override fun onCreate() {
        super.onCreate(); store = Store(this); corrections = CorrectionStore(this); lm = requireNotNull(getSystemService(LocationManager::class.java)); nm = requireNotNull(getSystemService(NotificationManager::class.java))
        nm.createNotificationChannel(NotificationChannel("monitor", "پایش موقعیت", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel("attendance", "رویداد تردد", NotificationManager.IMPORTANCE_HIGH))
    }
    private fun openAgent() = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun monitorNotification(text: String): Notification {
        val stop = PendingIntent.getService(this, 2, Intent(this, LocationMonitor::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, "monitor").setSmallIcon(R.drawable.ic_agent).setContentTitle("Finto Smart Agent | فعال")
            .setContentText(text).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(openAgent())
            .addAction(Notification.Action.Builder(R.drawable.ic_agent, "غیرفعال‌سازی", stop).build()).build()
    }
    private fun notificationsAllowed() = nm.areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PERMISSION_GRANTED)
    private fun postNotification(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PERMISSION_GRANTED) return
        nm.notify(id, notification)
    }
    private fun eventNotification(e: Pending, review: Boolean = false) {
        val launch = packageManager.getLaunchIntentForPackage(FINTO)
        val open = if (launch != null) PendingIntent.getActivity(this, 3, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT) else openAgent()
        val title = if (review) "نتیجه تردد نیازمند بررسی" else "${e.action.fa()} تشخیص داده شد"
        val msg = if (review) "در فینتو بررسی کنید؛ ارسال مجدد خودکار ممنوع است." else "فینتو را باز کنید؛ تا تأیید، تردد ثبت‌شده محسوب نمی‌شود."
        postNotification(EVENT, Notification.Builder(this, "attendance").setSmallIcon(R.drawable.ic_agent).setContentTitle(title).setContentText(msg)
            .setStyle(Notification.BigTextStyle().bigText(msg)).setContentIntent(open).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build())
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { store.stop(); nm.cancel(EVENT); stopSelf(); return START_NOT_STICKY }
        if (started) return START_NOT_STICKY
        // Deliberately do not auto-resume after process death or reboot.
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(MONITOR, monitorNotification(lastStatus), ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            else startForeground(MONITOR, monitorNotification(lastStatus))
            val f = store.fence
            if (!store.enabled || f == null || !notificationsAllowed() || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PERMISSION_GRANTED || !lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                store.stop(); store.log("GPS یا تنظیمات در دسترس نیست"); stopSelf(); return START_NOT_STICKY
            }
            if (store.pending != null) store.review("شروع دوباره؛ تردد پیشین باید بررسی شود")
            store.evidence(null); engine = FenceEngine(f); physical = PhysicalTracker(store.attendance)
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 5000L, 0f, this, Looper.getMainLooper())
            started = true; running = true; handler.post(tick)
            store.log("پایش GPS فعال شد")
        } catch (_: Exception) { store.stop(); store.log("شروع پایش ناموفق؛ مجوزها و GPS را بررسی کنید"); stopSelf() }
        return START_NOT_STICKY
    }
    override fun onLocationChanged(location: Location) {
        if (!store.enabled || !notificationsAllowed()) { store.stop(); stopSelf(); return }
        val now = SystemClock.elapsedRealtime()
        val mock = if (Build.VERSION.SDK_INT >= 31) location.isMock else location.isFromMockProvider
        val e = engine?.accept(Sample(location.latitude, location.longitude, if(location.hasAccuracy()) location.accuracy.toDouble() else -1.0, location.elapsedRealtimeNanos / 1_000_000L, mock), now) ?: return
        if (e.distance != null) lastFix = e.elapsedMs
        // Record the actual stable GPS transition even while the screen is locked.
        // This archive is separate from pending server attendance and never implies success.
        physical.next(e)?.let { observed ->
            val keyguard = getSystemService(KeyguardManager::class.java)
            val locked = keyguard?.isDeviceLocked != false || keyguard?.isKeyguardLocked != false || getSystemService(PowerManager::class.java)?.isInteractive != true
            val saved = runCatching { corrections.record(observed, System.currentTimeMillis(), locked) }.getOrDefault(false)
            if (saved) { physical.committed(observed); store.log("مشاهده GPS: ${observed.fa()}؛ فقط محلی" + if (locked) " (گوشی قفل/صفحه خاموش)" else "") }
        }
        val action = Rules.action(store.attendance, e)
        store.evidence(action, if (action == null) -1 else e.elapsedMs)
        val status = when { e.distance == null -> "موقعیت نامعتبر یا کم‌دقت"; else -> "فاصله: ${e.distance.roundToInt()} متر | ${if (e.stable) if(e.zone == Zone.INSIDE) "داخل" else "خارج" else "در حال بررسی"}" }
        if (status != lastStatus) { lastStatus = status; store.p.edit().putString("status", status).apply(); postNotification(MONITOR, monitorNotification(status)) }
        val pending = store.pending
        if (pending == null && action != null && store.create(action)) store.pending?.let { eventNotification(it) }
        else if (pending?.phase == Phase.READY && e.stable && action != pending.action) {
            store.review("موقعیت تغییر کرد؛ تردد قبلی را بررسی کنید"); eventNotification(pending, true)
        }
    }
    private val tick = object: Runnable {
        override fun run() {
            if (!store.enabled || !notificationsAllowed()) { store.stop(); stopSelf(); return }
            val now = SystemClock.elapsedRealtime()
            if (lastFix < 0 || !Rules.fresh(now, lastFix, 20_000)) {
                store.evidence(null); engine?.reset()
                if (lastStatus != "در انتظار GPS معتبر") { lastStatus = "در انتظار GPS معتبر"; store.p.edit().putString("status", lastStatus).apply(); postNotification(MONITOR, monitorNotification(lastStatus)) }
            }
            val e = store.pending
            if (e != null && e.phase != Phase.REVIEW && !Rules.fresh(now, e.created, 120_000)) {
                store.review("زمان اقدام خودکار پایان یافت؛ نتیجه را بررسی کنید"); eventNotification(e, true)
            }
            handler.postDelayed(this, 5000L)
        }
    }
    override fun onProviderDisabled(provider: String) { store.evidence(null); engine?.reset(); lastFix = -1; store.log("GPS غیرفعال شد") }
    override fun onProviderEnabled(provider: String) { engine?.reset() }
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onDestroy() { handler.removeCallbacksAndMessages(null); if (::lm.isInitialized) runCatching { lm.removeUpdates(this) }; if (::store.isInitialized) { store.evidence(null); if (store.enabled) store.stop(); if (store.pending == null && ::nm.isInitialized) nm.cancel(EVENT) }; started = false; running = false; stopForeground(STOP_FOREGROUND_REMOVE); super.onDestroy() }
}
