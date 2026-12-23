package com.filetransfer.app

import android.net.Uri
import java.util.Locale

// نفس قواعد الرابط اللي في تطبيق الآيفون: http على شبكة محلية بس، والتوكن في ?k=
object Links {

    fun splitToken(raw: String): Pair<String, String?> {
        val u = Uri.parse(raw.trim())
        val tok = u.getQueryParameter("k")
        val b = u.buildUpon().clearQuery()
        for (name in u.queryParameterNames) {
            if (name == "k") continue
            for (v in u.getQueryParameters(name)) b.appendQueryParameter(name, v)
        }
        return b.build().toString() to tok
    }

    fun withToken(raw: String, token: String?): String {
        val base = splitToken(raw).first
        if (token.isNullOrEmpty()) return base
        return Uri.parse(base).buildUpon().appendQueryParameter("k", token).build().toString()
    }

    fun host(raw: String): String? = Uri.parse(raw.trim()).host

    fun hostText(raw: String): String {
        val u = Uri.parse(raw.trim())
        val h = u.host ?: return raw
        val p = u.port
        return if (p > 0) "$h:$p" else h
    }

    fun baseString(raw: String): String? {
        val u = Uri.parse(raw.trim())
        val s = u.scheme ?: return null
        val h = u.host ?: return null
        val host = if (h.contains(":")) "[$h]" else h
        val p = u.port
        return if (p > 0) "$s://$host:$p" else "$s://$host"
    }

    private fun ipv4(raw: String): IntArray? {
        val parts = raw.split(".")
        if (parts.size != 4) return null
        val out = IntArray(4)
        for (i in parts.indices) {
            val p = parts[i]
            if (p.isEmpty() || p.length > 3) return null
            val v = p.toIntOrNull() ?: return null
            if (v < 0 || v > 255) return null
            out[i] = v
        }
        return out
    }

    // 192.168.x / 10.x / 172.16-31.x / 127.x / 169.254.x / .local / اسم جهاز من غير نقط / IPv6 محلي
    fun isLocalHost(rawHost: String): Boolean {
        val h = rawHost.lowercase(Locale.US).trim('[', ']')
        if (h.isEmpty()) return false
        if (h == "localhost") return true
        if (h.endsWith(".local")) return true
        val ip = ipv4(h)
        if (ip != null) {
            if (ip[0] == 10) return true
            if (ip[0] == 127) return true
            if (ip[0] == 192 && ip[1] == 168) return true
            if (ip[0] == 172 && ip[1] in 16..31) return true
            if (ip[0] == 169 && ip[1] == 254) return true
            return false
        }
        if (h.contains(":")) {
            return h.startsWith("fe80") || h.startsWith("fd") || h.startsWith("fc") || h == "::1"
        }
        return !h.contains(".")
    }

    // كيو آر مقبول: http على عنوان محلي ومعاه توكن
    fun isPairingURL(raw: String): Boolean {
        val u = Uri.parse(raw.trim())
        if (!u.scheme.equals("http", true)) return false
        val h = u.host ?: return false
        return isLocalHost(h) && u.getQueryParameter("k") != null
    }

    // نفس encodeURIComponent: حروف إنجليزي وأرقام و -._~ بس
    fun enc(s: String): String {
        val allowed = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
        val sb = StringBuilder()
        for (b in s.toByteArray(Charsets.UTF_8)) {
            val ch = b.toInt() and 0xFF
            if (ch < 128 && allowed.indexOf(ch.toChar()) >= 0) {
                sb.append(ch.toChar())
            } else {
                sb.append('%')
                val hex = Integer.toHexString(ch).uppercase(Locale.US)
                if (hex.length < 2) sb.append('0')
                sb.append(hex)
            }
        }
        return sb.toString()
    }
}
