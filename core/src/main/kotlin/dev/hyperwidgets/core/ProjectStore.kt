package dev.hyperwidgets.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Проект = папка с четырьмя файлами; прошлые версии лежат в history/. */
class ProjectStore(private val root: File) {
    companion object {
        val FILES = listOf("index.html", "style.css", "script.js", "config.json")
        private const val LIMIT = 512 * 1024
        private const val VERSIONS = 30
    }

    private fun dir(name: String): File {
        require(name.isNotBlank() && name.length <= 60 && name.none { it in "/\\" } && !name.startsWith(".")) {
            "Недопустимое имя проекта"
        }
        return File(root, name)
    }

    fun list(): List<String> = root.listFiles()?.filter { it.isDirectory }?.map { it.name }?.sorted().orEmpty()
    fun exists(name: String) = dir(name).isDirectory

    fun freeName(base: String): String =
        generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base $it" }.first { !exists(it) }

    fun create(name: String, files: Map<String, String>) {
        check(!exists(name)) { "Проект уже существует" }
        dir(name).mkdirs()
        FILES.forEach { File(dir(name), it).writeText(files[it].orEmpty()) }
    }

    fun read(name: String, file: String): String {
        require(file in FILES)
        val target = File(dir(name), file)
        return if (target.exists()) target.readText() else ""
    }

    fun write(name: String, file: String, content: String) {
        require(content.length <= LIMIT) { "Файл слишком большой" }
        check(exists(name)) { "Проект не найден" }
        File(dir(name), file.also { require(it in FILES) }).writeText(content)
    }

    fun delete(name: String) {
        dir(name).deleteRecursively()
    }

    fun rename(from: String, to: String) {
        check(!exists(to)) { "Имя занято" }
        check(dir(from).renameTo(dir(to))) { "Не удалось переименовать" }
    }

    fun copy(from: String, to: String) = create(to, FILES.associateWith { read(from, it) })

    fun snapshot(name: String) {
        val history = File(dir(name), "history").apply { mkdirs() }
        val latest = versions(name).firstOrNull()
        if (latest != null && FILES.all { File(history, "$latest/$it").readText() == read(name, it) }) return
        val stamp = maxOf(System.currentTimeMillis(), (latest ?: 0L) + 1)
        val target = File(history, stamp.toString()).apply { mkdirs() }
        FILES.forEach { File(target, it).writeText(read(name, it)) }
        versions(name).drop(VERSIONS).forEach { File(history, it.toString()).deleteRecursively() }
    }

    fun versions(name: String): List<Long> =
        File(dir(name), "history").list()?.mapNotNull { it.toLongOrNull() }?.sortedDescending().orEmpty()

    fun restore(name: String, version: Long) {
        val source = File(dir(name), "history/$version")
        check(source.isDirectory) { "Версия не найдена" }
        val content = FILES.associateWith { File(source, it).readText() }
        snapshot(name)
        content.forEach { (file, text) -> write(name, file, text) }
    }

    /** Архив: <проект>/<файл>. Подходит и для одного проекта, и для резервной копии всех. */
    fun export(names: List<String>, out: OutputStream) = ZipOutputStream(out).use { zip ->
        names.forEach { name ->
            FILES.forEach { file ->
                zip.putNextEntry(ZipEntry("$name/$file"))
                zip.write(read(name, file).toByteArray())
                zip.closeEntry()
            }
        }
    }

    fun import(input: InputStream): List<String> {
        val projects = LinkedHashMap<String, MutableMap<String, String>>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val parts = entry.name.split('/')
                if (entry.isDirectory || parts.size != 2 || parts[1] !in FILES) continue
                val bytes = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = zip.read(buffer)
                    if (count < 0) break
                    bytes.write(buffer, 0, count)
                    require(bytes.size() <= LIMIT) { "Файл в архиве слишком большой" }
                }
                projects.getOrPut(parts[0]) { mutableMapOf() }[parts[1]] = bytes.toString("UTF-8")
                require(projects.size <= 100) { "Слишком много проектов в архиве" }
            }
        }
        require(projects.isNotEmpty()) { "В архиве нет проектов" }
        return projects.map { (name, files) -> freeName(name).also { create(it, files) } }
    }
}
