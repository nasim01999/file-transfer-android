package com.filetransfer.app

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.util.UUID

class MainActivity : AppCompatActivity() {
    private lateinit var c: Cols
    private lateinit var list: LinearLayout
    private var devices = mutableListOf<Device>()
    private val h = Handler(Looper.getMainLooper())
    private var snap = ""

    private val ticker = object : Runnable {
        override fun run() {
            Status.refresh(devices) {
                val s = devices.joinToString(",") { it.id + Status.state[it.id] }
                if (s != snap) { snap = s; render() }
            }
            h.postDelayed(this, 8000)
        }
    }

    private val scanLauncher = registerForActivityResult(ScanContract()) { r ->
        val s = r.contents
        if (s != null) handleCode(s)
    }
    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        c = cols(this)
        window.statusBarColor = c.bg
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !c.dark
        devices = Store.load(this)
        build()
        Notifier.createChannel(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            notifPerm.launch("android.permission.POST_NOTIFICATIONS")
        }
        render()
        if (savedInstanceState == null && devices.size == 1) open(devices[0])
    }

    override fun onResume() {
        super.onResume()
        devices = Store.load(this)
        render()
        h.removeCallbacks(ticker)
        h.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        h.removeCallbacks(ticker)
    }

    private fun build() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(c.bg)
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.setPadding(dp(16), dp(12), dp(16), dp(8))
        header.addView(label("أجهزتي", 26f, c.txt, true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val theme = Store.theme(this)
        val themeBtn = TextView(this)
        themeBtn.text = if (theme == "light") "☀️" else if (theme == "dark") "🌙" else "🌗"
        themeBtn.textSize = 18f
        themeBtn.gravity = Gravity.CENTER
        themeBtn.background = rounded(c.fill, dp(14).toFloat())
        val tlp = LinearLayout.LayoutParams(dp(44), dp(44))
        tlp.marginEnd = dp(8)
        header.addView(themeBtn, tlp)
        themeBtn.setOnClickListener {
            val m = PopupMenu(this, themeBtn)
            m.menu.add(0, 1, 0, "تلقائي (زي الموبايل)")
            m.menu.add(0, 2, 1, "فاتح ☀️")
            m.menu.add(0, 3, 2, "داكن 🌙")
            m.setOnMenuItemClickListener {
                val t = when (it.itemId) { 2 -> "light"; 3 -> "dark"; else -> "auto" }
                Store.setTheme(this, t)
                applyTheme(t)
                true
            }
            m.show()
        }

        val scanBtn = TextView(this)
        scanBtn.text = "📷  سكان QR"
        scanBtn.textSize = 15f
        scanBtn.setTypeface(scanBtn.typeface, android.graphics.Typeface.BOLD)
        scanBtn.setTextColor(c.onAccent)
        scanBtn.gravity = Gravity.CENTER
        scanBtn.setPadding(dp(16), 0, dp(16), 0)
        scanBtn.background = rounded(c.accent, dp(14).toFloat())
        header.addView(scanBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(44)))
        scanBtn.setOnClickListener {
            val o = ScanOptions()
            o.setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            o.setPrompt("وجّه الكاميرا على الكيو آر اللي في برنامج الكمبيوتر")
            o.setBeepEnabled(false)
            o.setOrientationLocked(false)
            scanLauncher.launch(o)
        }
        root.addView(header)

        val scroll = ScrollView(this)
        list = LinearLayout(this)
        list.orientation = LinearLayout.VERTICAL
        list.setPadding(dp(16), dp(8), dp(16), dp(24))
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun render() {
        list.removeAllViews()
        if (devices.isEmpty()) {
            val e = LinearLayout(this)
            e.orientation = LinearLayout.VERTICAL
            e.gravity = Gravity.CENTER
            e.setPadding(dp(10), dp(70), dp(10), 0)
            e.addView(label("🖥️", 44f, c.mut).also { it.gravity = Gravity.CENTER })
            e.addView(label("لسه مفيش أجهزة", 20f, c.txt, true).also { it.gravity = Gravity.CENTER })
            e.addView(label("دوس «سكان QR» ووجّه الكاميرا على الكيو آر اللي في برنامج الكمبيوتر.", 15f, c.mut).also {
                it.gravity = Gravity.CENTER
                it.setPadding(0, dp(8), 0, 0)
            })
            list.addView(e)
            return
        }
        for (d in devices) list.addView(card(d))
        val f = label("دوس على الجهاز عشان تفتحه. علشان تضيف جهاز: افتح البرنامج على الكمبيوتر وسكان الكيو آر اللي فيه.", 13f, c.mut)
        f.setPadding(0, dp(8), 0, 0)
        list.addView(f)
    }

    private fun card(d: Device): View {
        val col = Pal.color(d.color)
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(12), dp(12), dp(6), dp(12))
        row.background = rounded(c.card, dp(20).toFloat(), c.line, dp(1))
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(12)
        row.layoutParams = lp

        val ic = TextView(this)
        ic.text = d.icon
        ic.textSize = 24f
        ic.gravity = Gravity.CENTER
        ic.background = rounded(withAlpha(col, 0.15f), dp(16).toFloat())
        row.addView(ic, LinearLayout.LayoutParams(dp(52), dp(52)))

        val info = LinearLayout(this)
        info.orientation = LinearLayout.VERTICAL
        info.setPadding(dp(14), 0, dp(8), 0)

        val st = Status.state[d.id]
        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val dot = View(this)
        dot.background = oval(if (st == true) c.accent else if (st == false) c.red else android.graphics.Color.GRAY)
        val dlp = LinearLayout.LayoutParams(dp(10), dp(10))
        dlp.marginEnd = dp(8)
        top.addView(dot, dlp)
        val nm = label(d.name, 18f, c.txt, true)
        nm.maxLines = 1
        top.addView(nm)
        info.addView(top)

        val sub = LinearLayout(this)
        sub.orientation = LinearLayout.HORIZONTAL
        val host = label(hostOf(d.url), 13f, c.mut)
        host.textDirection = View.TEXT_DIRECTION_LTR
        sub.addView(host)
        if (st != null) {
            val s = label(if (st) "  · شغال" else "  · مش متاح", 13f, if (st) c.accent else c.red)
            sub.addView(s)
        }
        sub.setPadding(0, dp(3), 0, 0)
        info.addView(sub)
        row.addView(info, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val menu = label("⋮", 24f, c.mut)
        menu.gravity = Gravity.CENTER
        row.addView(menu, LinearLayout.LayoutParams(dp(40), dp(52)))
        menu.setOnClickListener {
            val m = PopupMenu(this, menu)
            m.menu.add(0, 1, 0, "تعديل الاسم واللون")
            m.menu.add(0, 2, 1, "حذف")
            m.setOnMenuItemClickListener {
                if (it.itemId == 1) {
                    showDeviceDialog("تعديل الجهاز", hostOf(d.url), d.name, d.color, d.icon) { n, cc, ic2 ->
                        d.name = n; d.color = cc; d.icon = ic2
                        Store.save(this, devices); render()
                    }
                } else {
                    AlertDialog.Builder(this).setMessage("تحذف «${d.name}»؟")
                        .setPositiveButton("حذف") { _, _ ->
                            devices.removeAll { x -> x.id == d.id }
                            Store.save(this, devices); render()
                        }.setNegativeButton("إلغاء", null).show()
                }
                true
            }
            m.show()
        }
        row.setOnClickListener { open(d) }
        return row
    }

    private fun open(d: Device) {
        startActivity(Intent(this, DeviceActivity::class.java).putExtra("id", d.id))
    }

    private fun handleCode(raw: String) {
        val u = raw.trim().replace("/hub?", "/phone?")
        val ok = (u.startsWith("http://") || u.startsWith("https://")) && u.contains("k=") && Uri.parse(u).host != null
        if (!ok) {
            AlertDialog.Builder(this)
                .setMessage("ده مش كيو آر بتاع البرنامج. افتح البرنامج على الكمبيوتر وسكان الكيو آر اللي فيه.")
                .setPositiveButton("تمام", null).show()
            return
        }
        if (devices.any { it.url == u }) {
            Toast.makeText(this, "الجهاز ده مضاف قبل كده", Toast.LENGTH_LONG).show()
            return
        }
        showDeviceDialog("جهاز جديد", hostOf(u), "", devices.size % Pal.COLORS.size, Pal.ICONS[0]) { n, cc, ic ->
            devices.add(Device(UUID.randomUUID().toString(), n, u, cc, ic))
            Store.save(this, devices); render()
        }
    }

    private fun showDeviceDialog(title: String, host: String, name: String, color: Int, icon: String,
                                 onSave: (String, Int, String) -> Unit) {
        var selColor = Math.abs(color) % Pal.COLORS.size
        var selIcon = icon
        val v = LinearLayout(this)
        v.orientation = LinearLayout.VERTICAL
        v.layoutDirection = View.LAYOUT_DIRECTION_RTL
        v.setPadding(dp(20), dp(12), dp(20), dp(4))

        val hostTv = label(host, 13f, c.mut)
        hostTv.textDirection = View.TEXT_DIRECTION_LTR
        v.addView(hostTv)
        val et = EditText(this)
        et.hint = "اسم الجهاز (مثلًا: لابتوب البيت)"
        et.setText(name)
        et.setSingleLine()
        v.addView(et)

        val colorRow = LinearLayout(this)
        colorRow.orientation = LinearLayout.HORIZONTAL
        colorRow.setPadding(0, dp(14), 0, 0)
        val dots = mutableListOf<TextView>()
        val iconTvs = mutableListOf<TextView>()
        fun refreshMarks() {
            for (i in dots.indices) dots[i].text = if (i == selColor) "✓" else ""
            for (i in iconTvs.indices) {
                iconTvs[i].background = if (Pal.ICONS[i] == selIcon) rounded(withAlpha(Pal.color(selColor), 0.35f), dp(12).toFloat())
                else rounded(c.fill, dp(12).toFloat())
            }
        }
        for (i in Pal.COLORS.indices) {
            val t = TextView(this)
            t.gravity = Gravity.CENTER
            t.setTextColor(android.graphics.Color.BLACK)
            t.setTypeface(t.typeface, android.graphics.Typeface.BOLD)
            t.background = oval(Pal.COLORS[i])
            val p = LinearLayout.LayoutParams(dp(36), dp(36))
            p.marginEnd = dp(10)
            t.setOnClickListener { selColor = i; refreshMarks() }
            dots.add(t)
            colorRow.addView(t, p)
        }
        v.addView(colorRow)

        val iconRow = LinearLayout(this)
        iconRow.orientation = LinearLayout.HORIZONTAL
        iconRow.setPadding(0, dp(12), 0, 0)
        for (i in Pal.ICONS.indices) {
            val t = TextView(this)
            t.text = Pal.ICONS[i]
            t.textSize = 20f
            t.gravity = Gravity.CENTER
            val p = LinearLayout.LayoutParams(dp(44), dp(44))
            p.marginEnd = dp(8)
            t.setOnClickListener { selIcon = Pal.ICONS[i]; refreshMarks() }
            iconTvs.add(t)
            iconRow.addView(t, p)
        }
        v.addView(iconRow)
        refreshMarks()

        val dlg = AlertDialog.Builder(this).setTitle(title).setView(v)
            .setPositiveButton("حفظ", null).setNegativeButton("إلغاء", null).create()
        dlg.show()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val n = et.text.toString().trim()
            if (n.isNotEmpty()) { dlg.dismiss(); onSave(n, selColor, selIcon) }
        }
    }
}
