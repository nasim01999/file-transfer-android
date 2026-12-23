package com.filetransfer.app

import android.Manifest
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.view.ViewGroup
import android.webkit.DownloadListener
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat

private fun startDownload(ctx: Context, url: String, contentDisposition: String, mime: String) {
    try {
        val name = URLUtil.guessFileName(url, contentDisposition, mime)
        val req = DownloadManager.Request(Uri.parse(url))
            .setTitle(name)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        dm.enqueue(req)
        Toast.makeText(ctx, "بيتنزّل في مجلد التنزيلات", Toast.LENGTH_SHORT).show()
    } catch (e: Exception) {
        Toast.makeText(ctx, "التنزيل مكملش", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun WebScreen(
    device: Device,
    onClose: () -> Unit,
    onSwitch: (Device) -> Unit,
    onEditLink: () -> Unit
) {
    val c = ft()
    val ctx = LocalContext.current
    val closeS by rememberUpdatedState(onClose)
    val editS by rememberUpdatedState(onEditLink)

    var failed by remember(device.id) { mutableStateOf(false) }
    var loading by remember(device.id) { mutableStateOf(true) }
    var reload by remember(device.id) { mutableStateOf(0) }
    var pendingDownload by remember { mutableStateOf<Array<String>?>(null) }
    var fileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val allowedHost = remember(device.url) { Links.host(device.url) ?: "" }
    val startUrl = remember(device.id, device.url, reload) {
        Links.withToken(device.url, Store.tokenOf(device))
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pd = pendingDownload
        pendingDownload = null
        if (granted && pd != null) startDownload(ctx, pd[0], pd[1], pd[2])
    }

    val chooserLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val cb = fileCallback
        fileCallback = null
        if (cb != null) {
            val uris = try {
                WebChromeClient.FileChooserParams.parseResult(res.resultCode, res.data)
            } catch (e: Exception) {
                null
            }
            cb.onReceiveValue(uris)
        }
    }

    fun route(rawUrl: String, main: Boolean): Boolean {
        val u = Uri.parse(rawUrl)
        val p = u.path ?: ""
        // زرار «الأجهزة» جوه صفحة الموبايل بيرجّع لقايمة التطبيق
        if (main && p == "/hub") {
            closeS()
            return true
        }
        val h = u.host ?: return true
        if (allowedHost.isNotEmpty() && h.equals(allowedHost, true)) return false
        if (main && (u.scheme == "http" || u.scheme == "https")) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, u))
            } catch (e: Exception) {
            }
        }
        return true
    }

    val webView = remember(device.id) {
        WebView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            settings.allowFileAccess = true
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.setSupportMultipleWindows(true)
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            setBackgroundColor(android.graphics.Color.TRANSPARENT)

            webViewClient = object : WebViewClient() {
                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
                    return route(url, true)
                }

                override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                    return route(req.url.toString(), req.isForMainFrame)
                }

                override fun onPageFinished(view: WebView, url: String) {
                    loading = false
                }

                @Deprecated("Deprecated in Java")
                override fun onReceivedError(
                    view: WebView,
                    errorCode: Int,
                    description: String,
                    failingUrl: String
                ) {
                    failed = true
                    loading = false
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(
                    view: WebView,
                    filePathCallback: ValueCallback<Array<Uri>>,
                    fileChooserParams: FileChooserParams
                ): Boolean {
                    fileCallback?.onReceiveValue(null)
                    fileCallback = filePathCallback
                    return try {
                        chooserLauncher.launch(fileChooserParams.createIntent())
                        true
                    } catch (e: Exception) {
                        fileCallback = null
                        false
                    }
                }

                // target=_blank و window.open بيفتحوا في نفس الويب فيو
                override fun onCreateWindow(
                    view: WebView,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: android.os.Message
                ): Boolean {
                    val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                    transport.webView = view
                    resultMsg.sendToTarget()
                    return true
                }
            }

            setDownloadListener(DownloadListener { url, _, contentDisposition, mimeType, _ ->
                val cd = contentDisposition ?: ""
                val mime = mimeType ?: ""
                val needPerm = Build.VERSION.SDK_INT < 29 &&
                    ContextCompat.checkSelfPermission(
                        ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE
                    ) != PackageManager.PERMISSION_GRANTED
                if (needPerm) {
                    pendingDownload = arrayOf(url, cd, mime)
                    permLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    startDownload(ctx, url, cd, mime)
                }
            })
        }
    }

    DisposableEffect(device.id) {
        onDispose {
            try {
                webView.stopLoading()
                webView.destroy()
            } catch (e: Exception) {
            }
        }
    }

    Column(Modifier.fillMaxSize().background(c.bg)) {
        TopBar(device = device, onClose = { closeS() }, onSwitch = onSwitch)
        Box(Modifier.fillMaxSize()) {
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxSize(),
                update = { wv ->
                    if (wv.tag != startUrl) {
                        wv.tag = startUrl
                        failed = false
                        loading = true
                        wv.loadUrl(startUrl)
                    }
                }
            )
            if (loading && !failed) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).size(34.dp),
                    color = c.accent,
                    strokeWidth = 3.dp
                )
            }
            if (failed) {
                ErrorView(
                    device = device,
                    onRetry = {
                        failed = false
                        loading = true
                        reload += 1
                        StatusChecker.refresh(listOf(device))
                    },
                    onEditLink = { editS() },
                    onBack = { closeS() }
                )
            }
            if (Uploader.running && !failed) {
                Box(Modifier.align(Alignment.BottomCenter)) { UploadBanner() }
            }
        }
    }
}

@Composable
private fun TopBar(device: Device, onClose: () -> Unit, onSwitch: (Device) -> Unit) {
    val c = ft()
    var menu by remember { mutableStateOf(false) }
    val others = Store.devices.filter { it.id != device.id }
    val color = palette[Store.colorOf(device) % palette.size]
    Column(Modifier.fillMaxWidth().background(c.card)) {
        Row(
            Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "‹ الأجهزة", color = c.accent, fontSize = 15.sp,
                modifier = Modifier.clickable { onClose() }.padding(6.dp)
            )
            Spacer(Modifier.weight(1f))
            StatusDot(StatusChecker.state[device.id])
            Spacer(Modifier.width(8.dp))
            Text(Store.iconOf(device), fontSize = 14.sp)
            Spacer(Modifier.width(6.dp))
            Text(
                device.name, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = c.txt, maxLines = 1
            )
            Spacer(Modifier.weight(1f))
            if (others.isEmpty()) {
                Spacer(Modifier.width(44.dp))
            } else {
                Box {
                    Text(
                        "⇄", fontSize = 20.sp, color = c.accent,
                        modifier = Modifier.clickable { menu = true }.padding(10.dp)
                    )
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        for (o in others) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        when (StatusChecker.state[o.id]) {
                                            DeviceStatus.ONLINE -> "🟢 "
                                            DeviceStatus.TOKEN_CHANGED, DeviceStatus.UNREACHABLE -> "🔴 "
                                            else -> "⚪️ "
                                        } + o.name
                                    )
                                },
                                onClick = {
                                    menu = false
                                    onSwitch(o)
                                }
                            )
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(color))
    }
}

@Composable
private fun ErrorView(
    device: Device,
    onRetry: () -> Unit,
    onEditLink: () -> Unit,
    onBack: () -> Unit
) {
    val c = ft()
    val st = StatusChecker.state[device.id]
    val title = if (st == DeviceStatus.TOKEN_CHANGED) "الرابط أو التوكن اتغير"
    else "مش قادر يوصل لـ «${device.name}»"
    val detail = if (st == DeviceStatus.TOKEN_CHANGED)
        "الكمبيوتر بقى بيرفض الرابط القديم. من البرنامج على الكمبيوتر اطلع الكيو آر الجديد، أو دوس «تعديل الرابط» وحطّ الرابط الجديد."
    else
        "اتأكد إن الكمبيوتر شغال والبرنامج مفتوح عليه، وإن الموبايل على نفس الشبكة."

    Box(Modifier.fillMaxSize().background(c.bg), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("📶", fontSize = 40.sp)
            Spacer(Modifier.height(10.dp))
            Text(
                title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = c.txt,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(detail, fontSize = 13.sp, color = c.mut, textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.accent)
                    .clickable { onRetry() }.padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("إعادة المحاولة", color = c.onAccent, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.fill)
                    .clickable { onEditLink() }.padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("تعديل الرابط", color = c.txt)
            }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.fill)
                    .clickable { onBack() }.padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("رجوع للأجهزة", color = c.txt)
            }
        }
    }
}
