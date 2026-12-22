package dev.hyperwidgets.engine

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import androidx.javascriptengine.JavaScriptSandbox
import dev.hyperwidgets.R
import dev.hyperwidgets.core.Node
import dev.hyperwidgets.core.Page
import dev.hyperwidgets.core.ProjectStore
import dev.hyperwidgets.widget.HyperWidgetProvider
import java.io.File
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject

fun store(context: Context) = ProjectStore(File(context.filesDir, "projects"))

class Result(val views: RemoteViews, val log: List<String>)

/** Запуск скрипта проекта и сборка RemoteViews. Вызывать только в фоновом потоке. */
object Engine {
    private val lock = Any()

    fun build(context: Context, project: String, widgetId: Int, widthDp: Int, heightDp: Int,
              action: String = "", notify: Boolean = true): Result = synchronized(lock) {
        val log = mutableListOf<String>()
        val store = store(context)
        var out = JSONObject()
        val images = mutableMapOf<String, ByteArray>()
        val http = Http(context)
        try {
            val script = store.read(project, "script.js")
            if (script.isNotBlank()) out = runScript(context, project, widgetId, script, action, http)
        } catch (e: Exception) {
            log += "Ошибка скрипта: ${e.cause?.message ?: e.message}"
        }

        var html = store.read(project, "index.html")
        out.optJSONObject("variables")?.let { vars ->
            vars.keys().forEach { html = html.replace("{{$it}}", escape(vars.get(it).toString())) }
        }
        var root = Page.parse(html, store.read(project, "style.css"))
        root = override(root, out.optJSONObject("texts"), out.optJSONObject("images"), out.optJSONObject("values"))
        root.all().filter { it.tag == "img" }.forEach { node ->
            val src = node.attrs["src"] ?: return@forEach
            runCatching { images[src] = http.bytes(src) }.onFailure { log += "Картинка: ${it.message}" }
        }
        if (notify) out.optJSONArray("notifications")?.let { notify(context, project, it) }
        out.optJSONArray("logs")?.let { for (i in 0 until it.length()) log += it.getString(i) }

        val views = RemoteViews(context.packageName, R.layout.widget)
        val density = context.resources.displayMetrics.density
        val buttons = root.all().filter { it.tag == "button" }.take(3).toList()
        val clock = root.all().firstOrNull { it.tag == "clock" }
        val reserved = (if (buttons.isEmpty()) 0 else 44) + (if (clock == null) 0 else 56)
        val bitmap = Renderer(context, images)
            .render(root, (widthDp * density).toInt(), ((heightDp - reserved).coerceAtLeast(40) * density).toInt())
        views.setImageViewBitmap(R.id.canvas, bitmap)
        views.setViewVisibility(R.id.clock, if (clock == null) View.GONE else View.VISIBLE)

        val slots = intArrayOf(R.id.button1, R.id.button2, R.id.button3)
        views.setViewVisibility(R.id.buttons, if (buttons.isEmpty()) View.GONE else View.VISIBLE)
        slots.forEachIndexed { index, slot ->
            val button = buttons.getOrNull(index)
            views.setViewVisibility(slot, if (button == null) View.GONE else View.VISIBLE)
            if (button != null) {
                views.setTextViewText(slot, button.text)
                if (widgetId > 0) click(context, widgetId, index, button.attrs["data-action"].orEmpty())
                    ?.let { views.setOnClickPendingIntent(slot, it) }
            }
        }
        if (widgetId > 0) {
            val open = out.optString("openApp").ifEmpty { context.packageName }
            context.packageManager.getLaunchIntentForPackage(open)?.let {
                views.setOnClickPendingIntent(R.id.canvas, PendingIntent.getActivity(
                    context, widgetId, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
        }
        Result(views, log)
    }

    /** data-action: "app:пакет", "url:https://..." или имя действия для скрипта. */
    private fun click(context: Context, widgetId: Int, index: Int, action: String): PendingIntent? {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val request = widgetId * 10 + index
        return when {
            action.startsWith("app:") -> context.packageManager.getLaunchIntentForPackage(action.drop(4))
                ?.let { PendingIntent.getActivity(context, request, it, flags) }
            action.startsWith("url:https://") -> PendingIntent.getActivity(
                context, request, Intent(Intent.ACTION_VIEW, Uri.parse(action.drop(4))), flags)
            else -> {
                val intent = Intent(context, HyperWidgetProvider::class.java)
                    .setAction(HyperWidgetProvider.ACTION)
                    .setData(Uri.parse("hw://$widgetId/$index"))
                    .putExtra("id", widgetId).putExtra("action", action)
                PendingIntent.getBroadcast(context, request, intent, flags)
            }
        }
    }

    /** Если скрипт просит fetch, запрос выполняется здесь и скрипт запускается повторно. */
    private fun runScript(context: Context, project: String, widgetId: Int, script: String,
                          action: String, http: Http): JSONObject {
        check(JavaScriptSandbox.isSupported()) { "Обновите Android System WebView: песочница JS недоступна" }
        val prefs = context.getSharedPreferences("storage", Context.MODE_PRIVATE)
        val config = JSONObject(store(context).read(project, "config.json").ifBlank { "{}" })
        val params = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)
        config.put("param", params.getString("param$widgetId", ""))
        val input = JSONObject()
            .put("device", Device.snapshot(context))
            .put("config", config)
            .put("action", action)
            .put("storage", JSONObject(prefs.getString(project, "{}")!!))
        val responses = JSONObject()
        val prelude = context.assets.open("api.js").bufferedReader().use { it.readText() }
        val sandbox = JavaScriptSandbox.createConnectedInstanceAsync(context.applicationContext).get(10, TimeUnit.SECONDS)
        sandbox.use {
            repeat(6) {
                val isolate = sandbox.createIsolate()
                val result = try {
                    val code = "const __input=${input};const __responses=${responses};\n$prelude\n" +
                        "try{\n$script\n}catch(e){if(e!==__PENDING)__out.logs.push('Ошибка: '+e.message)}\n;__finish()"
                    JSONObject(isolate.evaluateJavaScriptAsync(code).get(5, TimeUnit.SECONDS))
                } finally {
                    isolate.close()
                }
                val pending = result.optJSONObject("pending")
                if (pending == null) {
                    prefs.edit().putString(project, result.getJSONObject("storage").toString()).apply()
                    return result
                }
                responses.put(pending.getString("key"),
                    http.request(pending.getString("url"), pending.getJSONObject("options")))
            }
        }
        error("Слишком много запросов за один запуск (максимум 5)")
    }

    private fun override(node: Node, texts: JSONObject?, images: JSONObject?, values: JSONObject?): Node {
        val attrs = node.attrs.toMutableMap()
        images?.optString(node.id)?.takeIf { it.isNotEmpty() }?.let { attrs["src"] = it }
        values?.optString(node.id)?.takeIf { it.isNotEmpty() }?.let { attrs["value"] = it }
        val text = if (node.id.isNotEmpty() && texts?.has(node.id) == true) texts.getString(node.id) else node.text
        val copy = Node(node.tag, attrs, node.children.map { override(it, texts, images, values) }.toMutableList(), text)
        copy.style = node.style
        return copy
    }

    private fun escape(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun notify(context: Context, project: String, list: JSONArray) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(
            NotificationChannel("widgets", "Виджеты", NotificationManager.IMPORTANCE_DEFAULT))
        for (i in 0 until minOf(list.length(), 3)) {
            val item = list.getJSONObject(i)
            val notification = android.app.Notification.Builder(context, "widgets")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(item.optString("title"))
                .setContentText(item.optString("text"))
                .build()
            manager.notify(project.hashCode() + i, notification)
        }
    }
}
