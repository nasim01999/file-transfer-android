package com.filetransfer.app

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        applyTheme(Store.theme(this))
    }
}

fun applyTheme(t: String) {
    AppCompatDelegate.setDefaultNightMode(
        when (t) {
            "light" -> AppCompatDelegate.MODE_NIGHT_NO
            "dark" -> AppCompatDelegate.MODE_NIGHT_YES
            else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
        }
    )
}

data class Device(val id: String, var name: String, var url: String, var color: Int, var icon: String)

object Store {
    private fun prefs(c: Context) = c.getSharedPreferences("ft", Context.MODE_PRIVATE)

    fun load(c: Context): MutableList<Device> {
        val out = mutableListOf<Device>()
        try {
            val arr = JSONArray(prefs(c).getString("devices", "[]"))
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                out.add(Device(o.getString("id"), o.getString("name"), o.getString("url"),
                    o.optInt("color", i), o.optString("icon", Pal.ICONS[0])))
            }
        } catch (e: Exception) { }
        return out
    }

    fun save(c: Context, list: List<Device>) {
        val arr = JSONArray()
        for (d in list) {
            val o = JSONObject()
            o.put("id", d.id); o.put("name", d.name); o.put("url", d.url)
            o.put("color", d.color); o.put("icon", d.icon)
            arr.put(o)
        }
        prefs(c).edit().putString("devices", arr.toString()).apply()
    }

    fun theme(c: Context): String = prefs(c).getString("theme", "dark") ?: "dark"
    fun setTheme(c: Context, t: String) { prefs(c).edit().putString("theme", t).apply() }
}

object Pal {
    val COLORS: List<Int> = listOf("#5ABF8F", "#5C9EF5", "#F5A84D", "#AD8CF2", "#F280B3", "#F2D459").map { Color.parseColor(it) }
    val ICONS = listOf("🖥️", "💻", "🏠", "💼", "🗄️", "🏥")
    fun color(i: Int): Int = COLORS[Math.abs(i) % COLORS.size]
}

class Cols(val dark: Boolean) {
    val bg = Color.parseColor(if (dark) "#0B0E12" else "#F2F4F7")
    val card = Color.parseColor(if (dark) "#121821" else "#FFFFFF")
    val line = Color.parseColor(if (dark) "#14FFFFFF" else "#17000000")
    val accent = Color.parseColor(if (dark) "#5ABF8F" else "#0C8F66")
    val mut = Color.parseColor(if (dark) "#99A1AE" else "#5E6C7B")
    val txt = Color.parseColor(if (dark) "#FFFFFF" else "#18212B")
    val fill = Color.parseColor(if (dark) "#14FFFFFF" else "#0F000000")
    val onAccent = Color.parseColor(if (dark) "#08130D" else "#FFFFFF")
    val red = Color.parseColor("#E5665C")
}

fun cols(c: Context): Cols =
    Cols((c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun rounded(color: Int, radius: Float, strokeColor: Int = 0, strokeW: Int = 0): GradientDrawable {
    val g = GradientDrawable()
    g.setColor(color)
    g.cornerRadius = radius
    if (strokeW > 0) g.setStroke(strokeW, strokeColor)
    return g
}

fun oval(color: Int): GradientDrawable {
    val g = GradientDrawable()
    g.shape = GradientDrawable.OVAL
    g.setColor(color)
    return g
}

fun withAlpha(c: Int, a: Float): Int = Color.argb((255 * a).toInt(), Color.red(c), Color.green(c), Color.blue(c))

fun Context.label(text: String, sp: Float, color: Int, bold: Boolean = false): TextView {
    val t = TextView(this)
    t.text = text
    t.textSize = sp
    t.setTextColor(color)
    if (bold) t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
    return t
}

fun hostOf(url: String): String = try {
    val u = URL(url)
    if (u.port == -1) u.host else "${u.host}:${u.port}"
} catch (e: Exception) { url }

// فحص حالة الأجهزة (شغال / مش متاح)
object Status {
    val state = ConcurrentHashMap<String, Boolean>()
    private val pool = Executors.newFixedThreadPool(4)
    private val main = Handler(Looper.getMainLooper())

    fun refresh(list: List<Device>, done: () -> Unit) {
        if (list.isEmpty()) { done(); return }
        val remaining = AtomicInteger(list.size)
        for (d in list) {
            pool.execute {
                var ok = false
                try {
                    val u = URL(d.url)
                    val port = if (u.port == -1) "" else ":" + u.port
                    val c = URL(u.protocol + "://" + u.host + port + "/ping").openConnection() as HttpURLConnection
                    c.connectTimeout = 2500
                    c.readTimeout = 2500
                    ok = c.responseCode > 0
                    c.disconnect()
                } catch (e: Exception) { }
                state[d.id] = ok
                if (remaining.decrementAndGet() == 0) main.post { done() }
            }
        }
    }
}
