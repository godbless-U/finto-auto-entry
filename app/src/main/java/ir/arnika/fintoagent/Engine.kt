package ir.arnika.fintoagent

import kotlin.math.*

enum class Zone { INSIDE, OUTSIDE, UNCERTAIN }
enum class Attendance { UNKNOWN, IN, OUT }
enum class Action { ENTRY, EXIT }
enum class Phase { READY, ATTEMPTED, REVIEW }

data class Fence(val lat: Double, val lon: Double, val enter: Int, val exit: Int,
                 val enterDwell: Int, val exitDwell: Int, val maxAccuracy: Int) {
    init {
        require(lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0)
        require(enter in 20..2000 && exit in (enter + 20)..5000)
        require(enterDwell in 5..300 && exitDwell in 5..300 && maxAccuracy in 5..100)
    }
}

data class Sample(val lat: Double, val lon: Double, val accuracy: Double, val elapsedMs: Long, val mock: Boolean = false)
data class Evidence(val distance: Double?, val zone: Zone, val stable: Boolean, val elapsedMs: Long)

class FenceEngine(private val fence: Fence) {
    private var candidate = Zone.UNCERTAIN
    private var since = 0L
    private var last = -1L
    private var count = 0
    fun reset() { candidate = Zone.UNCERTAIN; since = 0; last = -1; count = 0 }
    fun accept(s: Sample, now: Long): Evidence {
        if (s.mock || !s.lat.isFinite() || !s.lon.isFinite() || s.lat !in -90.0..90.0 || s.lon !in -180.0..180.0 ||
            !s.accuracy.isFinite() || s.accuracy <= 0 || s.accuracy > fence.maxAccuracy ||
            s.elapsedMs > now || now - s.elapsedMs > 20_000 || s.elapsedMs <= last) {
            reset(); return Evidence(null, Zone.UNCERTAIN, false, now)
        }
        val d = distance(fence.lat, fence.lon, s.lat, s.lon)
        val z = when { d + s.accuracy <= fence.enter -> Zone.INSIDE
            d - s.accuracy >= fence.exit -> Zone.OUTSIDE
            else -> Zone.UNCERTAIN }
        if (z == Zone.UNCERTAIN || z != candidate || last < 0 || s.elapsedMs - last > 30_000) {
            candidate = z; since = s.elapsedMs; count = 0
        }
        count++; last = s.elapsedMs
        val dwell = if (z == Zone.INSIDE) fence.enterDwell else fence.exitDwell
        return Evidence(d, z, z != Zone.UNCERTAIN && count >= 2 && s.elapsedMs - since >= dwell * 1000L, s.elapsedMs)
    }
    companion object {
        fun distance(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val p1 = Math.toRadians(lat1); val p2 = Math.toRadians(lat2)
            val a = sin((p2 - p1) / 2).pow(2) + cos(p1) * cos(p2) * sin(Math.toRadians(lon2 - lon1) / 2).pow(2)
            return 6371000.0 * 2 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        }
    }
}

object Rules {
    fun action(attendance: Attendance, evidence: Evidence): Action? = if (!evidence.stable) null else when {
        attendance == Attendance.OUT && evidence.zone == Zone.INSIDE -> Action.ENTRY
        attendance == Attendance.IN && evidence.zone == Zone.OUTSIDE -> Action.EXIT
        else -> null
    }
    fun fresh(now: Long, observed: Long, limit: Long): Boolean = observed >= 0 && now >= observed && now - observed <= limit
    fun attendance(action: Action) = if (action == Action.ENTRY) Attendance.IN else Attendance.OUT
    fun canAttempt(enabled: Boolean, auto: Boolean, phase: Phase?, now: Long, created: Long, evidenceAt: Long,
                   pending: Action?, evidenceAction: Action?): Boolean = enabled && auto && phase == Phase.READY &&
        pending != null && pending == evidenceAction && fresh(now, created, 120_000) && fresh(now, evidenceAt, 20_000)
}
