package ir.arnika.fintoagent

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Separate local storage; never writes attendance or changes the live adapter state. */
class CorrectionStore(context: Context) {
    private val p = context.getSharedPreferences("corrections", Context.MODE_PRIVATE)
    data class Observation(val action: Action, val wall: Long, val locked: Boolean, val zoneId: String)
    fun observations(): List<Observation> {
        val rows = JSONArray(p.getString("observations", "[]") ?: "[]")
        return (0 until rows.length()).map { i -> rows.getJSONObject(i).let { Observation(Action.valueOf(it.getString("action")), it.getLong("wall"), it.getBoolean("locked"), it.optString("zoneId", ZoneId.systemDefault().id)) } }
    }
    fun record(action: Action, wall: Long, locked: Boolean): Boolean {
        val rows = observations() + Observation(action, wall, locked, ZoneId.systemDefault().id)
        val json = JSONArray()
        rows.takeLast(500).forEach { json.put(JSONObject().put("action", it.action.name).put("wall", it.wall).put("locked", it.locked).put("zoneId", it.zoneId)) }
        return p.edit().putString("observations", json.toString()).commit()
    }
    fun drafts(): List<CorrectionDraft> {
        val rows = JSONArray(p.getString("drafts", "[]") ?: "[]")
        return (0 until rows.length()).map { i -> rows.getJSONObject(i).let { CorrectionDraft(LocalDate.parse(it.getString("day")), LocalTime.parse(it.getString("time")), Action.valueOf(it.getString("action")), it.getString("reason")) } }
    }
    fun save(items: List<CorrectionDraft>): Int {
        val old = drafts(); val merged = CorrectionRules.merge(old, items)
        check(write(merged)) { "ذخیره پیش‌نویس ناموفق بود" }
        return merged.size - old.size
    }
    // A persistent receipt blocks replay, including after process death or a lost UI response.
    fun receipt(key: String): String = p.getString("receipt:$key", "DRAFT") ?: "DRAFT"
    fun isPending(key: String) = receipt(key)=="DRAFT" && drafts().any { it.key==key }
    fun markAttempted(key: String): Boolean = isPending(key) && p.edit().putString("receipt:$key", "REVIEW").commit()
    fun acknowledge(key: String): Boolean = receipt(key)=="REVIEW" && p.edit().putString("receipt:$key", "UI_ACK").commit()
    fun setBatchMessage(message: String) { p.edit().putString("batchMessage",message).commit() }
    fun batchMessage(): String = p.getString("batchMessage", "") ?: ""
    fun delete(key: String) = receipt(key)=="DRAFT" && write(drafts().filterNot { it.key == key })
    private fun write(rows: List<CorrectionDraft>): Boolean {
        val json = JSONArray()
        rows.forEach { json.put(JSONObject().put("day", it.day.toString()).put("time", it.time.toString()).put("action", it.action.name).put("reason", it.reason)) }
        return p.edit().putString("drafts", json.toString()).commit()
    }
}
