package com.filetransfer.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.UUID

data class Device(
    val id: String,
    val name: String,
    // الرابط من غير التوكن. التوكن في تخزين خاص بالتطبيق لوحده
    val url: String,
    val color: Int?,
    val icon: String?
)

object Store {
    private lateinit var sp: SharedPreferences
    private lateinit var tp: SharedPreferences
    private var ready = false

    val devices = mutableStateListOf<Device>()
    var theme by mutableStateOf("dark")
    private val lastSeen = mutableStateMapOf<String, Long>()

    fun init(ctx: Context) {
        if (ready) return
        ready = true
        val app = ctx.applicationContext
        sp = app.getSharedPreferences("ft_prefs", Context.MODE_PRIVATE)
        tp = app.getSharedPreferences("ft_tokens", Context.MODE_PRIVATE)
        theme = sp.getString("theme", "dark") ?: "dark"
        loadDevices()
        loadLastSeen()
    }

    // ---------- الأجهزة ----------

    private fun loadDevices() {
        devices.clear()
        val raw = sp.getString("devices_v1", null) ?: return
        val arr = try { JSONArray(raw) } catch (e: Exception) { return }
        var migrated = false
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            var url = o.optString("url", "")
            // هجرة: أي توكن متخزن جوه الرابط بيتنقل للتخزين الخاص ويتشال من الرابط
            val (base, tok) = Links.splitToken(url)
            if (!tok.isNullOrEmpty()) {
                migrated = true
                url = base
            }
            val id = o.optString("id", UUID.randomUUID().toString())
            if (!tok.isNullOrEmpty() && token(id) == null) setToken(id, tok)
            devices.add(
                Device(
                    id = id,
                    name = o.optString("name", "جهاز"),
                    url = url,
                    color = if (o.has("color")) o.optInt("color") else null,
                    icon = if (o.has("icon")) o.optString("icon") else null
                )
            )
        }
        if (migrated) saveDevices()
    }

    fun saveDevices() {
        if (!ready) return
        val arr = JSONArray()
        for (d in devices) {
            val o = JSONObject()
            o.put("id", d.id)
            o.put("name", d.name)
            o.put("url", Links.splitToken(d.url).first)
            d.color?.let { o.put("color", it) }
            d.icon?.let { o.put("icon", it) }
            arr.put(o)
        }
        sp.edit().putString("devices_v1", arr.toString()).apply()
    }

    fun add(name: String, rawUrl: String, color: Int, icon: String) {
        val (base, tok) = Links.splitToken(rawUrl)
        val d = Device(UUID.randomUUID().toString(), name, base, color, icon)
        if (!tok.isNullOrEmpty()) setToken(d.id, tok)
        devices.add(d)
        saveDevices()
    }

    fun setUrl(id: String, rawUrl: String) {
        val (base, tok) = Links.splitToken(rawUrl)
        if (!tok.isNullOrEmpty()) setToken(id, tok)
        val i = devices.indexOfFirst { it.id == id }
        if (i >= 0) {
            devices[i] = devices[i].copy(url = base)
            saveDevices()
        }
    }

    fun update(id: String, name: String, color: Int, icon: String) {
        val i = devices.indexOfFirst { it.id == id }
        if (i >= 0) {
            devices[i] = devices[i].copy(name = name, color = color, icon = icon)
            saveDevices()
        }
    }

    fun remove(id: String) {
        setToken(id, null)
        devices.removeAll { it.id == id }
        lastSeen.remove(id)
        persistLastSeen()
        saveDevices()
    }

    fun colorOf(d: Device): Int {
        d.color?.let { return it }
        val i = devices.indexOfFirst { it.id == d.id }
        return if (i >= 0) i else 0
    }

    fun iconOf(d: Device): String = d.icon ?: icons[0]

    // ---------- التوكن ----------

    fun token(id: String): String? {
        if (!ready) return null
        val t = tp.getString(id, null)
        return if (t.isNullOrEmpty()) null else t
    }

    fun setToken(id: String, token: String?) {
        if (!ready) return
        if (token.isNullOrEmpty()) tp.edit().remove(id).apply()
        else tp.edit().putString(id, token).apply()
    }

    fun tokenOf(d: Device): String? = token(d.id) ?: Links.splitToken(d.url).second

    // ---------- آخر ظهور ----------

    private fun loadLastSeen() {
        lastSeen.clear()
        val raw = sp.getString("last_seen_v1", null) ?: return
        val o = try { JSONObject(raw) } catch (e: Exception) { return }
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            lastSeen[k] = o.optLong(k, 0L)
        }
    }

    private fun persistLastSeen() {
        if (!ready) return
        val o = JSONObject()
        for ((k, v) in lastSeen) o.put(k, v)
        sp.edit().putString("last_seen_v1", o.toString()).apply()
    }

    fun markSeen(id: String) {
        lastSeen[id] = System.currentTimeMillis()
        persistLastSeen()
    }

    fun forget(id: String) {
        if (lastSeen.remove(id) != null) persistLastSeen()
    }

    fun lastSeenText(id: String): String? {
        val t = lastSeen[id] ?: return null
        val now = Calendar.getInstance()
        val then = Calendar.getInstance().apply { timeInMillis = t }
        val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
        val sameDay = sameYear && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)
        val yesterday = sameYear && now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR) == 1
        val time = timeText(then)
        return when {
            sameDay -> "آخر مرة كان شغال $time"
            yesterday -> "آخر مرة كان شغال امبارح $time"
            else -> "آخر مرة كان شغال " + String.format(
                Locale.US, "%d/%d", then.get(Calendar.DAY_OF_MONTH), then.get(Calendar.MONTH) + 1
            )
        }
    }

    private fun timeText(c: Calendar): String {
        val h24 = c.get(Calendar.HOUR_OF_DAY)
        val h = if (h24 % 12 == 0) 12 else h24 % 12
        val m = c.get(Calendar.MINUTE)
        val suffix = if (h24 < 12) "ص" else "م"
        return String.format(Locale.US, "%d:%02d %s", h, m, suffix)
    }

    // ---------- المظهر ----------

    fun applyTheme(t: String) {
        theme = t
        if (ready) sp.edit().putString("theme", t).apply()
    }

    // ---------- علامة "رفع مكملش" ----------

    fun setUnfinished(v: Boolean) {
        if (!ready) return
        sp.edit().putBoolean("upload_unfinished", v).apply()
    }

    fun takeUnfinished(): Boolean {
        if (!ready) return false
        val had = sp.getBoolean("upload_unfinished", false)
        if (had) sp.edit().remove("upload_unfinished").apply()
        return had
    }
}
