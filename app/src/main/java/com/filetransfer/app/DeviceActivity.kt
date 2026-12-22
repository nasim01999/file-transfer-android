package com.filetransfer.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import java.io.File

class DeviceActivity : AppCompatActivity() {
    private lateinit var c: Cols
    private lateinit var dev: Device
    private lateinit var web: WebView
    private lateinit var progress: ProgressBar
    private lateinit var errorPanel: LinearLayout
    private lateinit var dot: View
    private var all = listOf<Device>()
    private var chooserCb: ValueCallback<Array<Uri>>? = null
    private var camImage: File? = null
    private var camVideo: File? = null
    private var pendingChooser: ((Boolean) -> Unit)? = null
    private var pendingDownload: (() -> Unit)? = null
    private var failed = false
    private var resumed = false
    private val h = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            Status.refresh(listOf(dev)) { paintDot() }
            h.postDelayed(this, 8000)
        }
    }

    private val fileLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        handleFileResult(res.resultCode, res.data)
    }
    private val camPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val p = pendingChooser
        pendingChooser = null
        p?.invoke(granted)
    }
    private val storagePerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        val p = pendingDownload
        pendingDownload = null
        p?.invoke()
    }

    private val hookJs = """
(function(){
 if(window.__ftHook)return; window.__ftHook=true;
 var of=window.fetch, active=0, started=false, done=0, timer=null;
 function finish(){ if(active>0)return; if(started){ started=false; var n=done; done=0; try{FT.post('end:'+n)}catch(e){} } }
 window.fetch=function(input,init){
  var u=(typeof input==='string')?input:((input&&input.url)||'');
  if(u.indexOf('/api/up')<0) return of.apply(this,arguments);
  active++; if(!started){started=true; try{FT.post('start')}catch(e){}} clearTimeout(timer);
  var isDone=u.indexOf('/api/up-done')>=0;
  var p=of.apply(this,arguments);
  var fin=function(ok){active--; if(isDone&&ok)done++; clearTimeout(timer); timer=setTimeout(finish,3000);};
  p.then(function(r){fin(r&&r.ok)},function(){fin(false)});
  return p;
 };
})();
"""

    inner class Bridge {
        @JavascriptInterface
        fun post(msg: String) {
            runOnUiThread { onUploadMsg(msg) }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        c = cols(this)
        all = Store.load(this)
        val id = intent.getStringExtra("id")
        val d = all.firstOrNull { it.id == id }
        if (d == null) { finish(); return }
        dev = d
        window.statusBarColor = c.bg
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !c.dark
        try { File(cacheDir, "captures").deleteRecursively() } catch (e: Exception) { }

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(c.bg)
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL

        // الشريط العلوي
        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        bar.setBackgroundColor(c.card)
        bar.setPadding(dp(8), 0, dp(8), 0)
        val back = label("→  الأجهزة", 15f, c.accent, true)
        back.setPadding(dp(8), dp(10), dp(8), dp(10))
        back.setOnClickListener { finish() }
        bar.addView(back)
        val mid = LinearLayout(this)
        mid.orientation = LinearLayout.HORIZONTAL
        mid.gravity = Gravity.CENTER
        dot = View(this)
        val dlp = LinearLayout.LayoutParams(dp(10), dp(10))
        dlp.marginEnd = dp(8)
        mid.addView(dot, dlp)
        mid.addView(label(dev.icon + " " + dev.name, 16f, c.txt, true).also { it.maxLines = 1 })
        bar.addView(mid, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val others = all.filter { it.id != dev.id }
        val sw = label(if (others.isEmpty()) "" else "⇄", 20f, c.accent, true)
        sw.gravity = Gravity.CENTER
        bar.addView(sw, LinearLayout.LayoutParams(dp(48), dp(48)))
        if (others.isNotEmpty()) {
            sw.setOnClickListener {
                val m = PopupMenu(this, sw)
                for ((i, o) in others.withIndex()) {
                    val s = Status.state[o.id]
                    m.menu.add(0, i, i, (if (s == true) "🟢 " else if (s == false) "🔴 " else "⚪ ") + o.name)
                }
                m.setOnMenuItemClickListener {
                    val o = others[it.itemId]
                    startActivity(Intent(this, DeviceActivity::class.java).putExtra("id", o.id))
                    finish()
                    overridePendingTransition(0, 0)
                    true
                }
                m.show()
            }
        }
        root.addView(bar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))
        val line = View(this)
        line.setBackgroundColor(Pal.color(dev.color))
        root.addView(line, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(2)))

        // المحتوى
        val frame = FrameLayout(this)
        web = WebView(this)
        web.setBackgroundColor(c.bg)
        frame.addView(web, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        progress = ProgressBar(this)
        frame.addView(progress, FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER))
        errorPanel = buildErrorPanel()
        errorPanel.visibility = View.GONE
        frame.addView(errorPanel, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(frame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        setupWeb()
        web.loadUrl(dev.url)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else finish()
            }
        })
        paintDot()
    }

    private fun buildErrorPanel(): LinearLayout {
        val p = LinearLayout(this)
        p.orientation = LinearLayout.VERTICAL
        p.gravity = Gravity.CENTER
        p.setBackgroundColor(c.bg)
        p.setPadding(dp(28), dp(28), dp(28), dp(28))
        p.addView(label("📡", 44f, c.mut).also { it.gravity = Gravity.CENTER })
        p.addView(label("مش قادر يوصل لـ «${dev.name}»", 20f, c.txt, true).also {
            it.gravity = Gravity.CENTER; it.setPadding(0, dp(10), 0, dp(6))
        })
        p.addView(label("اتأكد إن الكمبيوتر شغال والبرنامج مفتوح عليه، وإن الموبايل على نفس الشبكة.", 15f, c.mut).also {
            it.gravity = Gravity.CENTER; it.setPadding(0, 0, 0, dp(18))
        })
        val retry = label("إعادة المحاولة", 16f, c.onAccent, true)
        retry.gravity = Gravity.CENTER
        retry.background = rounded(c.accent, dp(14).toFloat())
        retry.setOnClickListener {
            failed = false
            errorPanel.visibility = View.GONE
            progress.visibility = View.VISIBLE
            web.loadUrl(dev.url)
        }
        p.addView(retry, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(50)))
        val back = label("رجوع للأجهزة", 16f, c.txt)
        back.gravity = Gravity.CENTER
        back.background = rounded(c.fill, dp(14).toFloat())
        back.setOnClickListener { finish() }
        val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(50))
        lp.topMargin = dp(10)
        p.addView(back, lp)
        return p
    }

    private fun paintDot() {
        val s = if (failed) false else Status.state[dev.id]
        dot.background = oval(if (s == true) c.accent else if (s == false) c.red else android.graphics.Color.GRAY)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWeb() {
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.mediaPlaybackRequiresUserGesture = false
        s.allowFileAccess = false
        web.addJavascriptInterface(Bridge(), "FT")

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                // زرار «الأجهزة» جوه صفحة الموبايل بيرجّع لقايمة التطبيق
                if (request.url.path == "/hub") { finish(); return true }
                return false
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                view.evaluateJavascript(hookJs, null)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                view.evaluateJavascript(hookJs, null)
                if (!failed) { progress.visibility = View.GONE; errorPanel.visibility = View.GONE }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) {
                    failed = true
                    progress.visibility = View.GONE
                    errorPanel.visibility = View.VISIBLE
                    paintDot()
                }
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(w: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                chooserCb?.onReceiveValue(null)
                chooserCb = cb
                val go = { cameraOk: Boolean -> launchChooser(params, cameraOk) }
                if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                    go(true)
                } else {
                    pendingChooser = go
                    camPerm.launch(Manifest.permission.CAMERA)
                }
                return true
            }

            override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                AlertDialog.Builder(this@DeviceActivity).setMessage(message)
                    .setPositiveButton("تمام") { _, _ -> result.confirm() }
                    .setOnCancelListener { result.cancel() }.show()
                return true
            }

            override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                AlertDialog.Builder(this@DeviceActivity).setMessage(message)
                    .setPositiveButton("تمام") { _, _ -> result.confirm() }
                    .setNegativeButton("إلغاء") { _, _ -> result.cancel() }
                    .setOnCancelListener { result.cancel() }.show()
                return true
            }
        }

        web.setDownloadListener { url, ua, cd, mime, _ -> startDownload(url, ua, cd, mime) }
    }

    // ---------- اختيار الملفات / الكاميرا ----------
    private fun captureFile(ext: String): File? = try {
        val dir = File(cacheDir, "captures")
        dir.mkdirs()
        File(dir, "cap_" + System.currentTimeMillis() + "." + ext)
    } catch (e: Exception) { null }

    private fun uriFor(f: File): Uri = FileProvider.getUriForFile(this, "$packageName.fp", f)

    private fun imageIntent(): Intent? {
        val f = captureFile("jpg") ?: return null
        camImage = f
        return Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            .putExtra(MediaStore.EXTRA_OUTPUT, uriFor(f))
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun videoIntent(): Intent? {
        val f = captureFile("mp4") ?: return null
        camVideo = f
        return Intent(MediaStore.ACTION_VIDEO_CAPTURE)
            .putExtra(MediaStore.EXTRA_OUTPUT, uriFor(f))
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun launchChooser(params: WebChromeClient.FileChooserParams, cameraOk: Boolean) {
        try {
            val types = params.acceptTypes.joinToString(",").lowercase()
            val wantsImg = types.isBlank() || types.contains("image") || types.contains("*/*")
            val wantsVid = types.isBlank() || types.contains("video") || types.contains("*/*")
            camImage = null
            camVideo = null

            if (params.isCaptureEnabled && cameraOk) {
                val direct = if (wantsVid && !types.contains("image")) videoIntent() else imageIntent()
                if (direct != null) { fileLauncher.launch(direct); return }
            }

            val initial = ArrayList<Intent>()
            if (cameraOk) {
                if (wantsImg) imageIntent()?.let { initial.add(it) }
                if (wantsVid) videoIntent()?.let { initial.add(it) }
            }
            val chooser = Intent.createChooser(params.createIntent(), "اختار ملف")
            if (initial.isNotEmpty()) chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, initial.toTypedArray())
            fileLauncher.launch(chooser)
        } catch (e: Exception) {
            chooserCb?.onReceiveValue(null)
            chooserCb = null
        }
    }

    private fun handleFileResult(resultCode: Int, data: Intent?) {
        var uris: Array<Uri>? = null
        if (resultCode == RESULT_OK) {
            val parsed = WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            if (parsed != null && parsed.isNotEmpty()) {
                uris = parsed
            } else {
                val img = camImage
                val vid = camVideo
                if (img != null && img.exists() && img.length() > 0) uris = arrayOf(uriFor(img))
                else if (vid != null && vid.exists() && vid.length() > 0) uris = arrayOf(uriFor(vid))
            }
        }
        chooserCb?.onReceiveValue(uris)
        chooserCb = null
    }

    // ---------- التحميل ----------
    private fun startDownload(url: String, ua: String?, cd: String?, mime: String?) {
        val doIt = {
            try {
                val name = URLUtil.guessFileName(url, cd, mime)
                val req = DownloadManager.Request(Uri.parse(url))
                if (mime != null) req.setMimeType(mime)
                if (ua != null) req.addRequestHeader("User-Agent", ua)
                req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                (getSystemService(DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
                Toast.makeText(this, "بيتنزّل في مجلد Downloads: $name", Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                Toast.makeText(this, "فشل التنزيل", Toast.LENGTH_LONG).show()
            }
        }
        if (Build.VERSION.SDK_INT <= 28 &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingDownload = doIt
            storagePerm.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            doIt()
        }
    }

    // ---------- متابعة الرفع ----------
    private fun onUploadMsg(msg: String) {
        if (msg == "start") {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else if (msg.startsWith("end:")) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            val n = msg.removePrefix("end:").toIntOrNull() ?: 0
            if (n > 0) {
                if (resumed) web.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                else Notifier.uploadDone(this, n, dev.name)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        h.removeCallbacks(ticker)
        h.post(ticker)
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        h.removeCallbacks(ticker)
    }

    override fun onDestroy() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        try { web.destroy() } catch (e: Exception) { }
        super.onDestroy()
    }
}
