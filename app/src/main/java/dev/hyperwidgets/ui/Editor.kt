@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package dev.hyperwidgets.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.hyperwidgets.core.CompatibilityAnalyzer
import dev.hyperwidgets.core.ProjectStore
import dev.hyperwidgets.engine.Engine
import dev.hyperwidgets.engine.Result
import dev.hyperwidgets.engine.store
import dev.hyperwidgets.widget.HyperWidgetProvider
import dev.hyperwidgets.widget.Widgets
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val syntax = Regex(
    "(\"[^\"\\n]*\"|'[^'\\n]*')|(</?[a-zA-Z0-9]+|/?>)|\\b(const|let|var|function|return|if|else|for|of|while|true|false|null)\\b|\\b(\\d+)\\b"
)
private val colors = listOf(Color(0xFF9CCC65), Color(0xFF4FC3F7), Color(0xFFCE93D8), Color(0xFFFFB74D))

private val highlight = VisualTransformation { text ->
    val result = buildAnnotatedString {
        append(text.text)
        if (text.length < 20000) syntax.findAll(text.text).forEach { match ->
            val group = (1..4).first { match.groups[it] != null }
            addStyle(SpanStyle(color = colors[group - 1]), match.range.first, match.range.last + 1)
        }
    }
    TransformedText(AnnotatedString(result.text, result.spanStyles), OffsetMapping.Identity)
}

private val snippets = listOf(
    "Текст" to "<p style=\"color: #FFFFFF\">Текст</p>",
    "Заголовок" to "<h2>Заголовок</h2>",
    "Кнопка" to "<button data-action=\"tap\">Кнопка</button>",
    "Прогресс" to "<progress value=\"50\" max=\"100\"></progress>",
    "Картинка" to "<img src=\"https://\" style=\"height: 64px\">",
    "Блок" to "<div style=\"background: linear-gradient(#3F51B5, #009688); border-radius: 16px; padding: 8px\"></div>",
    "Ряд" to "<div style=\"flex-direction: row\"></div>"
)

@Composable
fun Editor(project: String, fontSize: Int, autosave: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val store = remember { store(context) }
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    val files = remember { mutableStateMapOf<String, String>().apply { ProjectStore.FILES.forEach { put(it, store.read(project, it)) } } }
    var find by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }
    var showHistory by remember { mutableStateOf(false) }

    fun save() = files.forEach { (name, text) -> runCatching { store.write(project, name, text) } }
    fun leave() {
        save(); store.snapshot(project)
        Widgets.ids(context).filter { Widgets.prefs(context).getString("project$it", null) == project }
            .forEach { Widgets.refresh(context, it) }
        close()
    }
    BackHandler { leave() }
    if (autosave) LaunchedEffect(files.toMap()) { delay(1000); save() }

    val tabs = listOf("HTML", "CSS", "JS", "JSON", "Просмотр")
    Column(Modifier.fillMaxSize()) {
        Row {
            TextButton({ leave() }) { Text("← $project") }
            Spacer(Modifier.weight(1f))
            TextButton({ showHistory = true }) { Text("История") }
            TextButton({ save(); store.snapshot(project) }) { Text("Сохранить") }
        }
        ScrollableTabRow(tab, edgePadding = 0.dp) {
            tabs.forEachIndexed { i, title -> Tab(tab == i, { save(); tab = i }, text = { Text(title) }) }
        }
        if (tab == 4) {
            Preview(project)
        } else {
            val name = ProjectStore.FILES[tab]
            val text = files[name].orEmpty()
            Row {
                OutlinedTextField(find, { find = it }, Modifier.weight(1f), label = { Text("Найти") }, singleLine = true)
                OutlinedTextField(replace, { replace = it }, Modifier.weight(1f), label = { Text("Замена") }, singleLine = true)
                TextButton({ files[name] = text.replace(find, replace) }, enabled = find.isNotEmpty()) {
                    Text("${if (find.isEmpty()) 0 else text.split(find).size - 1} ⇄")
                }
            }
            if (tab == 0) Row(Modifier.horizontalScroll(rememberScrollState())) {
                snippets.forEach { (label, code) ->
                    TextButton({
                        val at = text.lastIndexOf("</div>").takeIf { it >= 0 } ?: text.length
                        files[name] = text.substring(0, at) + code + "\n" + text.substring(at)
                    }) { Text("+ $label") }
                }
            }
            val style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = fontSize.sp,
                color = MaterialTheme.colorScheme.onSurface)
            Row(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(8.dp)) {
                Text((1..text.count { it == '\n' } + 1).joinToString("\n"), style = style.copy(color = Color.Gray))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                    BasicTextField(text, { files[name] = it }, textStyle = style,
                        visualTransformation = highlight,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary))
                }
            }
            if (tab < 2) {
                val issues = CompatibilityAnalyzer.analyze(files["index.html"].orEmpty(), files["style.css"].orEmpty())
                Column(Modifier.heightIn(max = 90.dp).verticalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
                    issues.forEach { Text(it.message, color = MaterialTheme.colorScheme.tertiary, fontSize = 12.sp) }
                }
            }
        }
    }

    if (showHistory) AlertDialog(
        onDismissRequest = { showHistory = false },
        confirmButton = { TextButton({ showHistory = false }) { Text("Закрыть") } },
        title = { Text("Версии") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val versions = store.versions(project)
                if (versions.isEmpty()) Text("Версия создаётся при нажатии «Сохранить» и выходе из редактора")
                versions.forEach { version ->
                    TextButton({
                        save(); store.restore(project, version)
                        ProjectStore.FILES.forEach { files[it] = store.read(project, it) }
                        showHistory = false
                    }) { Text(DateFormat.getDateTimeInstance().format(Date(version))) }
                }
            }
        }
    )
}

@Composable
private fun Preview(project: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sizes = listOf("2×2" to (160 to 160), "4×2" to (320 to 160), "4×4" to (320 to 320))
    var size by remember { mutableStateOf(1) }
    var run by remember { mutableStateOf(0) }
    var result by remember { mutableStateOf<Result?>(null) }
    var error by remember { mutableStateOf("") }
    val (width, height) = sizes[size].second

    LaunchedEffect(size, run) {
        withContext(Dispatchers.IO) { runCatching { Engine.build(context, project, 0, width, height, notify = false) } }
            .onSuccess { result = it; error = "" }
            .onFailure { error = it.message.orEmpty() }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp), Arrangement.spacedBy(8.dp)) {
        Row {
            sizes.forEachIndexed { i, s -> FilterChip(size == i, { size = i }, { Text(s.first) }, Modifier.padding(end = 8.dp)) }
            TextButton({ run++ }) { Text("Запустить") }
        }
        result?.let { current ->
            key(current) {
                AndroidView(
                    factory = { FrameLayout(it).apply { addView(current.views.apply(it, this)) } },
                    modifier = Modifier.size(width.dp, height.dp)
                )
            }
            current.log.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        Button({
            scope.launch {
                val manager = AppWidgetManager.getInstance(context)
                if (manager.isRequestPinAppWidgetSupported) {
                    manager.requestPinAppWidget(ComponentName(context, HyperWidgetProvider::class.java), null, null)
                } else error = "Лаунчер не умеет это: добавьте виджет вручную (см. «Справка»)"
            }
        }) { Text("Добавить на экран") }
    }
}
