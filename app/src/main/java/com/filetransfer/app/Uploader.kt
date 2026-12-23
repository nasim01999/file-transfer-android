package com.filetransfer.app

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID

data class PickedFile(val uri: Uri, val name: String, val size: Long)

class UpErr(message: String, val fatal: Boolean = true) : Exception(message)

object Files {
    fun describe(ctx: Context, uri: Uri): PickedFile {
        var name = ""
        var size = -1L
        try {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (c.moveToFirst()) {
                    if (ni >= 0) name = c.getString(ni) ?: ""
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
        } catch (e: Exception) {
        }
        if (name.isEmpty()) name = uri.lastPathSegment?.substringAfterLast('/') ?: "ملف"
        return PickedFile(uri, name, size)
    }

    fun sizeText(n: Long): String = when {
        n >= 1073741824L -> String.format(Locale.US, "%.1f جيجا", n / 1073741824.0)
        n >= 1048576L -> String.format(Locale.US, "%.1f ميجا", n / 1048576.0)
        n >= 1024L -> String.format(Locale.US, "%.0f كيلو", n / 1024.0)
        n >= 0 -> "$n بايت"
        else -> ""
    }
}

// نفس اللي صفحة الموبايل بتعمله بالظبط، بس من التطبيق:
// GET  /api/up-status  ?dir=from&name=..            -> {offset}
// POST /api/up         ?dir=from&name=..&offset=..  -> {offset}  (409 = {offset} من السيرفر)
// POST /api/up-done    ?dir=from&name=..            -> {ok,name,size}
// التوكن بيتبعت في نفس مكانه في الصفحة: ?k=<token>
object Uploader {
    private const val CHUNK = 4 * 1024 * 1024
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayList<Pair<List<PickedFile>, Device>>()
    private var appCtx: Context? = null
    private var busy = false

    var running by mutableStateOf(false)
    var currentName by mutableStateOf("")
    var progress by mutableStateOf(0f)
    var queued by mutableStateOf(0)
    var failure by mutableStateOf<Failure?>(null)

    data class Failure(val file: PickedFile, val device: Device, val message: String)

    fun init(ctx: Context) {
        if (appCtx == null) appCtx = ctx.applicationContext
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    fun enqueue(files: List<PickedFile>, device: Device) {
        if (files.isEmpty()) return
        onMain {
            queue.add(files to device)
            queued = queue.size
            pump()
        }
    }

    fun retry() {
        val f = failure ?: return
        failure = null
        enqueue(listOf(f.file), f.device)
    }

    fun dismiss() {
        failure = null
    }

    private fun pump() {
        if (busy || queue.isEmpty()) return
        busy = true
        val item = queue.removeAt(0)
        queued = queue.size
        running = true
        currentName = item.first.firstOrNull()?.name ?: ""
        progress = 0f
        Store.setUnfinished(true)
        val files = item.first
        val device = item.second
        scope.launch {
            var ok = 0
            var failed = 0
            var lastText = ""
            var lastFile: PickedFile? = null
            for (f in files) {
                lastFile = f
                onMain { currentName = f.name; progress = 0f }
                try {
                    uploadOne(f, device)
                    ok++
                } catch (e: UpErr) {
                    failed++
                    lastText = e.message ?: "الرفع مكملش"
                    if (e.fatal) break
                } catch (e: Exception) {
                    failed++
                    lastText = "الاتصال قطع"
                    break
                }
            }
            onMain {
                running = false
                progress = 0f
                busy = false
                Store.setUnfinished(false)
                if (failed > 0) {
                    val f = lastFile ?: files.first()
                    failure = Failure(f, device, lastText.ifEmpty { "الرفع مكملش" })
                }
                pump()
            }
        }
    }

    private fun uploadOne(f: PickedFile, device: Device): String {
        val ctx = appCtx ?: throw UpErr("التطبيق مش جاهز")
        val base = Links.baseString(device.url)
            ?: throw UpErr("الرابط مش مظبوط. عدّل الرابط وجرّب تاني.")
        val tok = Store.tokenOf(device)
            ?: throw UpErr("الرابط مش مظبوط. عدّل الرابط وجرّب تاني.")
        val qName = Links.enc(f.name)
        val qTok = Links.enc(tok)

        val tmp = copyToCache(ctx, f)
        try {
            val size = tmp.length()
            var offset = getJson("$base/api/up-status?dir=from&name=$qName&k=$qTok").optLong("offset", 0L)
            if (offset < 0L) offset = 0L
            // السيرفر عنده جزء أكبر من الملف (ملف قديم بنفس الاسم): نصفّره ونبدأ من الأول
            if (offset > size) {
                postJson("$base/api/up-reset?dir=from&name=$qName&k=$qTok", ByteArray(0))
                offset = 0L
            }

            RandomAccessFile(tmp, "r").use { raf ->
                while (offset < size) {
                    val want = minOf(CHUNK.toLong(), size - offset).toInt()
                    raf.seek(offset)
                    val buf = ByteArray(want)
                    var read = 0
                    while (read < want) {
                        val n = raf.read(buf, read, want - read)
                        if (n <= 0) break
                        read += n
                    }
                    if (read <= 0) throw UpErr("الملف اتقفل قبل ما يخلص")
                    val body = if (read == buf.size) buf else buf.copyOf(read)
                    val chunkUrl = "$base/api/up?dir=from&name=$qName&offset=$offset&k=$qTok"

                    var done = false
                    var tries = 0
                    var lastText = ""
                    while (!done && tries < 6) {
                        try {
                            val (code, obj) = postJson(chunkUrl, body)
                            when (code) {
                                200, 409 -> {
                                    // 409: السيرفر بيقول عنده لحد فين، بنكمل من عنده
                                    offset = obj.optLong("offset", offset + read)
                                    done = true
                                }
                                413 -> throw UpErr("الملف كبير على الكمبيوتر")
                                507 -> throw UpErr("المساحة على الكمبيوتر قربت تخلص")
                                401, 403 -> throw UpErr("الرابط أو التوكن اتغير. اطلع كيو آر جديد من البرنامج.")
                                else -> lastText = "خطأ $code"
                            }
                        } catch (e: UpErr) {
                            if (e.fatal) throw e
                            lastText = e.message ?: "خطأ"
                        } catch (e: Exception) {
                            lastText = "الاتصال قطع"
                        }
                        tries++
                        if (!done) Thread.sleep(800L * tries)
                    }
                    if (!done) throw UpErr(lastText.ifEmpty { "الاتصال قطع" })
                    val p = if (size > 0) offset.toFloat() / size.toFloat() else 1f
                    onMain { progress = p.coerceIn(0f, 1f) }
                }
            }

            val (code, obj) = postJson("$base/api/up-done?dir=from&name=$qName&k=$qTok", ByteArray(0))
            if (code == 200 && obj.optBoolean("ok", false)) {
                return obj.optString("name", f.name)
            }
            throw UpErr(obj.optString("error", "فشل الرفع"))
        } finally {
            try { tmp.parentFile?.deleteRecursively() } catch (e: Exception) {
            }
        }
    }

    private fun copyToCache(ctx: Context, f: PickedFile): File {
        val root = File(ctx.cacheDir, "incoming")
        root.mkdirs()
        cleanOld(root)
        val folder = File(root, UUID.randomUUID().toString())
        folder.mkdirs()
        var name = f.name.substringAfterLast('/').substringAfterLast('\\')
        if (name.isEmpty() || name == "." || name == "..") name = "ملف"
        val dest = File(folder, name)
        val ins = ctx.contentResolver.openInputStream(f.uri) ?: throw UpErr("مش قادر أقرا الملف")
        ins.use { input ->
            FileOutputStream(dest).use { out -> input.copyTo(out, 64 * 1024) }
        }
        return dest
    }

    private fun cleanOld(root: File) {
        try {
            val now = System.currentTimeMillis()
            root.listFiles()?.forEach { f ->
                if (now - f.lastModified() > 86400000L) f.deleteRecursively()
            }
        } catch (e: Exception) {
        }
    }

    private fun getJson(url: String): JSONObject {
        var c: HttpURLConnection? = null
        try {
            c = URL(url).openConnection() as HttpURLConnection
            c.requestMethod = "GET"
            c.connectTimeout = 15000
            c.readTimeout = 30000
            c.useCaches = false
            val code = c.responseCode
            if (code == 401 || code == 403) {
                throw UpErr("الرابط أو التوكن اتغير. اطلع كيو آر جديد من البرنامج.")
            }
            if (code != 200) throw UpErr("مش قادر يوصل للكمبيوتر")
            val text = c.inputStream.bufferedReader().use { it.readText() }
            return try { JSONObject(text) } catch (e: Exception) { JSONObject() }
        } finally {
            try { c?.disconnect() } catch (e: Exception) {
            }
        }
    }

    private fun postJson(url: String, body: ByteArray): Pair<Int, JSONObject> {
        var c: HttpURLConnection? = null
        try {
            c = URL(url).openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 15000
            c.readTimeout = 120000
            c.useCaches = false
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/octet-stream")
            c.setFixedLengthStreamingMode(body.size)
            c.outputStream.use { it.write(body) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = try { stream?.bufferedReader()?.use { it.readText() } ?: "" } catch (e: Exception) { "" }
            val obj = try { JSONObject(text) } catch (e: Exception) { JSONObject() }
            return code to obj
        } finally {
            try { c?.disconnect() } catch (e: Exception) {
            }
        }
    }
}
