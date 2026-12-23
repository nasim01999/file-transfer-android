package com.filetransfer.app

import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

enum class DeviceStatus { UNKNOWN, ONLINE, TOKEN_CHANGED, UNREACHABLE }

// حالة كل جهاز: شغال / الرابط اتغير (401 أو 403) / مش متاح
object StatusChecker {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val state = mutableStateMapOf<String, DeviceStatus>()

    fun refresh(list: List<Device>) {
        for (d in list) {
            scope.launch {
                val s = ping(d)
                withContext(Dispatchers.Main) {
                    state[d.id] = s
                    if (s == DeviceStatus.ONLINE) Store.markSeen(d.id)
                }
            }
        }
    }

    fun forget(id: String) {
        state.remove(id)
    }

    private fun ping(d: Device): DeviceStatus {
        val base = Links.baseString(d.url) ?: return DeviceStatus.UNREACHABLE
        val tok = Store.tokenOf(d)
        val url = base + "/ping" + (if (!tok.isNullOrEmpty()) "?k=" + Links.enc(tok) else "")
        var c: HttpURLConnection? = null
        return try {
            c = URL(url).openConnection() as HttpURLConnection
            c.requestMethod = "GET"
            c.connectTimeout = 4000
            c.readTimeout = 5000
            c.useCaches = false
            when (c.responseCode) {
                200 -> DeviceStatus.ONLINE
                401, 403 -> DeviceStatus.TOKEN_CHANGED
                else -> DeviceStatus.UNREACHABLE
            }
        } catch (e: Exception) {
            DeviceStatus.UNREACHABLE
        } finally {
            try { c?.disconnect() } catch (e: Exception) { }
        }
    }
}
