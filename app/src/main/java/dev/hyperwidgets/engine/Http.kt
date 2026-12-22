package dev.hyperwidgets.engine

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import org.json.JSONObject

/** Только HTTPS, без автоматических перенаправлений, с кэшем на диске. */
class Http(context: Context) {
    private val cache = File(context.cacheDir, "http").apply { mkdirs() }
    private val secrets = Secrets(context)
    private val secretRef = Regex("\\{\\{secret:([^}]+)\\}\\}")

    fun clearCache() {
        cache.listFiles()?.forEach { it.delete() }
    }

    /** options: method, headers, body, timeout (мс), cache (секунды). */
    fun request(url: String, options: JSONObject): JSONObject {
        val method = options.optString("method", "GET").uppercase()
        val key = File(cache, hash(url + options.toString()))
        val ttl = options.optLong("cache", 0) * 1000
        if (method == "GET" && ttl > 0 && key.exists() && System.currentTimeMillis() - key.lastModified() < ttl) {
            return JSONObject(key.readText())
        }
        return try {
            val bytes = open(url, method, options)
            val result = JSONObject().put("ok", bytes.first in 200..299).put("status", bytes.first)
                .put("body", String(bytes.second))
            if (method == "GET" && ttl > 0 && bytes.first in 200..299) key.writeText(result.toString())
            result
        } catch (e: Exception) {
            JSONObject().put("ok", false).put("status", 0).put("body", "").put("error", e.message ?: e.javaClass.simpleName)
        }
    }

    fun bytes(url: String): ByteArray {
        val result = open(url, "GET", JSONObject())
        check(result.first in 200..299) { "HTTP ${result.first}" }
        return result.second
    }

    private fun open(url: String, method: String, options: JSONObject): Pair<Int, ByteArray> {
        val target = URL(url)
        require(target.protocol == "https") { "Разрешён только HTTPS" }
        require(method in setOf("GET", "POST", "PUT", "DELETE")) { "Метод $method не поддерживается" }
        val connection = target.openConnection() as HttpURLConnection
        try {
            val timeout = options.optInt("timeout", 10000).coerceIn(1000, 30000)
            connection.connectTimeout = timeout
            connection.readTimeout = timeout
            connection.instanceFollowRedirects = false
            connection.requestMethod = method
            val headers = options.optJSONObject("headers") ?: JSONObject()
            headers.keys().forEach { name ->
                val value = secretRef.replace(headers.getString(name)) { secrets.get(it.groupValues[1], target.host) }
                connection.setRequestProperty(name, value)
            }
            val body = options.optString("body", "")
            if (body.isNotEmpty() && method != "GET") {
                connection.doOutput = true
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream
            val out = ByteArrayOutputStream()
            stream?.use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    out.write(buffer, 0, count)
                    check(out.size() <= 2 * 1024 * 1024) { "Ответ больше 2 МБ" }
                }
            }
            return status to out.toByteArray()
        } finally {
            connection.disconnect()
        }
    }

    private fun hash(text: String) =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
