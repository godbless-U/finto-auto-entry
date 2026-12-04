package ir.arnika.fintoagent

import android.os.SystemClock

/** Session is started only from the user's reviewed batch confirmation, never on boot.
 * Attempt receipts persist separately; an interrupted session is not replayed. */
object BatchSession {
    data class Session(val targets: List<CorrectionTarget>, val version: Long, val start: Long) {
        var index = 0
        var attempted = false
        var lastActionAt = start
        val steps = mutableSetOf<String>()
        var awaitingClear = false
        var seenFinto = false
        val target get() = targets.getOrNull(index)
    }
    var current: Session? = null
        private set
    fun begin(targets: List<CorrectionTarget>, version: Long): Boolean {
        if(current!=null || version<0 || targets.isEmpty() || targets.size>CorrectionRules.MAX_BATCH || targets.distinctBy{it.key}.size!=targets.size) return false
        current=Session(targets.toList(),version,SystemClock.elapsedRealtime()); return true
    }
    fun cancel() { current=null }
}
