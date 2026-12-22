@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.hyperwidgets

import android.Manifest
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.hyperwidgets.engine.Http
import dev.hyperwidgets.engine.Secrets
import dev.hyperwidgets.engine.store
import dev.hyperwidgets.ui.Editor
import dev.hyperwidgets.widget.Widgets
import org.json.JSONObject

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { App() }
    }
}

private val accents = listOf(Color(0xFF7C9CFF), Color(0xFF4DD0A1), Color(0xFFFFA45B), Color(0xFFE47BD5))

@Composable
private fun App() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var dark by remember { mutableStateOf(prefs.getBoolean("dark", true)) }
    var accent by remember { mutableStateOf(prefs.getInt("accent", 0)) }
    var font by remember { mutableStateOf(prefs.getInt("font", 13)) }
    var autosave by remember { mutableStateOf(prefs.getBoolean("autosave", true)) }
    var interval by remember { mutableStateOf(prefs.getInt("interval", 30)) }
    var tab by remember { mutableStateOf(0) }
    var editing by remember { mutableStateOf<String?>(null) }

    val scheme = if (dark) darkColorScheme(primary = accents[accent]) else lightColorScheme(primary = accents[accent])
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                val project = editing
                if (project != null) {
                    Editor(project, font, autosave) { editing = null }
                    return@Column
                }
                val tabs = listOf("Мои", "Шаблоны", "API", "Настройки", "Справка")
                ScrollableTabRow(tab, edgePadding = 0.dp) {
                    tabs.forEachIndexed { i, title -> Tab(tab == i, { tab = i }, text = { Text(title) }) }
                }
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
                    when (tab) {
                        0 -> Projects { editing = it }
                        1 -> templates.forEach { template ->
                            Card(onClick = {
                                val store = store(context)
                                val name = store.freeName(template.name)
                                store.create(name, template.files)
                                editing = name
                            }, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp)) {
                                    Text(template.name, style = MaterialTheme.typography.titleMedium)
                                    Text(template.about)
                                }
                            }
                        }
                        2 -> Api()
                        3 -> {
                            Row { Text("Тёмная тема", Modifier.weight(1f)); Switch(dark, { dark = it; prefs.edit().putBoolean("dark", it).apply() }) }
                            Row { Text("Автосохранение", Modifier.weight(1f)); Switch(autosave, { autosave = it; prefs.edit().putBoolean("autosave", it).apply() }) }
                            Text("Акцентный цвет")
                            Row { accents.forEachIndexed { i, c -> RadioButton(accent == i, { accent = i; prefs.edit().putInt("accent", i).apply() }, colors = RadioButtonDefaults.colors(selectedColor = c, unselectedColor = c)) } }
                            Text("Шрифт редактора: $font")
                            Slider(font.toFloat(), { font = it.toInt(); prefs.edit().putInt("font", font).apply() }, valueRange = 10f..22f)
                            Text("Обновление виджетов: не чаще раза в $interval мин")
                            Slider(interval.toFloat(), { interval = it.toInt() }, valueRange = 15f..180f,
                                onValueChangeFinished = { prefs.edit().putInt("interval", interval).apply(); Widgets.schedule(context, replace = true) })
                            OutlinedButton({ Http(context).clearCache() }) { Text("Очистить кэш") }
                            val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
                            if (Build.VERSION.SDK_INT >= 33) OutlinedButton({ permission.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                                Text("Разрешить уведомления")
                            }
                        }
                        else -> Text(help)
                    }
                }
            }
        }
    }
}

@Composable
private fun Projects(open: (String) -> Unit) {
    val context = LocalContext.current
    val store = remember { store(context) }
    var names by remember { mutableStateOf(store.list()) }
    var newName by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var exporting by remember { mutableStateOf(emptyList<String>()) }

    fun attempt(block: () -> Unit) {
        message = runCatching(block).exceptionOrNull()?.message.orEmpty()
        names = store.list()
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        if (uri != null) attempt { store.export(exporting, context.contentResolver.openOutputStream(uri)!!) }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) attempt { context.contentResolver.openInputStream(uri)!!.use { store.import(it) } }
    }

    OutlinedTextField(newName, { newName = it }, Modifier.fillMaxWidth(), label = { Text("Имя проекта") }, singleLine = true)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ attempt { store.create(newName.trim(), templates[0].files); newName = "" } }, enabled = newName.isNotBlank()) { Text("Создать") }
        OutlinedButton({ import.launch(arrayOf("application/zip", "application/octet-stream")) }) { Text("Импорт") }
        OutlinedButton({ exporting = names; export.launch("hyperwidgets-backup.zip") }, enabled = names.isNotEmpty()) { Text("Копия всех") }
    }
    if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)
    if (names.isEmpty()) Text("Проектов пока нет. Создайте свой или возьмите шаблон.")
    names.forEach { name ->
        Card(onClick = { open(name) }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Row {
                    TextButton({ attempt { store.copy(name, store.freeName(name)) } }) { Text("Копия") }
                    TextButton({ attempt { store.rename(name, newName.trim()); relink(context, name, newName.trim()); newName = "" } },
                        enabled = newName.isNotBlank()) { Text("Переим.") }
                    TextButton({ exporting = listOf(name); export.launch("$name.zip") }) { Text("Экспорт") }
                    var confirm by remember { mutableStateOf(false) }
                    TextButton({ if (confirm) attempt { store.delete(name) } else confirm = true }) {
                        Text(if (confirm) "Точно?" else "Удалить")
                    }
                }
            }
        }
    }
}

private fun relink(context: Context, from: String, to: String) {
    val prefs = Widgets.prefs(context)
    val editor = prefs.edit()
    prefs.all.filter { it.key.startsWith("project") && it.value == from }.keys.forEach { editor.putString(it, to) }
    editor.apply()
}

@Composable
private fun Api() {
    val context = LocalContext.current
    val secrets = remember { Secrets(context) }
    var names by remember { mutableStateOf(secrets.names()) }
    var name by remember { mutableStateOf("") }
    var host by remember { mutableStateOf("") }
    var value by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("https://") }
    var method by remember { mutableStateOf("GET") }
    var headers by remember { mutableStateOf("{}") }
    var body by remember { mutableStateOf("") }
    var response by remember { mutableStateOf("") }

    Text("Проверка запроса", style = MaterialTheme.typography.titleMedium)
    Row { listOf("GET", "POST", "PUT", "DELETE").forEach { FilterChip(method == it, { method = it }, { Text(it) }, Modifier.padding(end = 4.dp)) } }
    OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("URL") })
    OutlinedTextField(headers, { headers = it }, Modifier.fillMaxWidth(), label = { Text("Заголовки (JSON)") })
    OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth(), label = { Text("Тело") })
    Button({
        response = "Загрузка…"
        Thread {
            response = runCatching {
                val options = JSONObject().put("method", method).put("headers", JSONObject(headers)).put("body", body)
                val result = Http(context).request(url, options)
                "HTTP ${result.getInt("status")} ${result.optString("error")}\n${result.getString("body").take(3000)}"
            }.getOrElse { it.message.orEmpty() }
        }.start()
    }) { Text("Отправить") }
    Text(response)

    HorizontalDivider()
    Text("Токены. В заголовке пишите {{secret:имя}}", style = MaterialTheme.typography.titleMedium)
    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Имя") })
    OutlinedTextField(host, { host = it }, Modifier.fillMaxWidth(), label = { Text("Хост, например api.example.com") })
    OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth(), label = { Text("Значение") }, visualTransformation = PasswordVisualTransformation())
    Button({ secrets.put(name.trim(), host, value); name = ""; host = ""; value = ""; names = secrets.names() },
        enabled = name.isNotBlank() && host.isNotBlank() && value.isNotEmpty()) { Text("Сохранить") }
    names.forEach { item ->
        Row {
            Text(item, Modifier.weight(1f))
            TextButton({ secrets.remove(item); names = secrets.names() }) { Text("Удалить") }
        }
    }
}

private val help = """Добавить виджет в HyperOS
Долгое нажатие на пустом месте рабочего стола → Виджеты → найдите HyperWidgets (раздел Android-виджетов) → перетащите и выберите проект. Названия пунктов зависят от версии HyperOS.

Чтобы виджет обновлялся
В настройках приложения HyperWidgets включите автозапуск и снимите ограничения батареи. После перезагрузки откройте приложение, если виджет не обновился. Android не гарантирует точное время обновления, минимум 15 минут. Секунды идут только в <clock>.

HTML
div, p, span, h1–h3, img (https), progress, button (до 3, в нижнем ряду), clock (сверху).
data-action: app:пакет, url:https://…, или имя действия для скрипта.

CSS
color, background, linear-gradient (цвета #RRGGBB), border-radius, padding, margin, width, height, opacity, font-size, font-weight, text-align, max-lines, flex-direction.

JavaScript
HyperWidgets.device: getBattery, getModel, getAndroidVersion, getHyperOsVersion, getStorage, getRam, getTime, getNetwork
HyperWidgets.network.fetch(url, {method, headers, body, timeout, cache}) — синхронный, до 5 за запуск
HyperWidgets.widget: setText(id, t), setImage(id, url), setProgress(id, n), setVariable(name, v) для {{name}}, openApp(пакет)
HyperWidgets.storage: get(key), set(key, value)
HyperWidgets.notification.show(title, text)
HyperWidgets.action, HyperWidgets.config (config.json и config.param)
"""
