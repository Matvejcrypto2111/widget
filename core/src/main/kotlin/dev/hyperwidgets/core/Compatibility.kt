package dev.hyperwidgets.core

/** Как элемент попадёт в виджет. */
enum class Support { NATIVE, BITMAP, UNSUPPORTED }

data class Issue(val support: Support, val subject: String, val message: String)

/**
 * Проверяет, что из HTML/CSS можно перенести в RemoteViews.
 * NATIVE-элементы в отчёт не попадают.
 */
object CompatibilityAnalyzer {

    private val nativeTags = setOf(
        "html", "head", "body", "meta", "title", "link", "style", "script",
        "clock", "div", "span", "p", "h1", "h2", "h3", "img", "button", "progress", "br"
    )

    private val nativeProperties = setOf(
        "color", "background-color", "font-size", "font-weight", "font-style",
        "text-align", "padding", "padding-left", "padding-right", "padding-top",
        "padding-bottom", "width", "height", "display", "flex-direction",
        "visibility", "max-lines"
    )

    private val bitmapProperties = setOf(
        "background", "background-image", "border", "border-radius",
        "box-shadow", "text-shadow", "opacity"
    )

    private val htmlComment = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val rawBlock = Regex(
        "(<(script|style)\\b[^>]*>).*?(</\\2\\s*>)",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val styleBlock = Regex(
        "<style\\b[^>]*>(.*?)</style\\s*>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val openTag = Regex("<([a-zA-Z][a-zA-Z0-9-]*)((?:\"[^\"]*\"|'[^']*'|[^'\">])*)>")
    private val styleAttribute = Regex("\\sstyle\\s*=\\s*(\"([^\"]*)\"|'([^']*)')", RegexOption.IGNORE_CASE)
    private val cssComment = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)
    private val atRule = Regex("@([a-zA-Z-]+)")
    private val declarationBlock = Regex("\\{([^{}]*)\\}")

    fun analyze(html: String, css: String = ""): List<Issue> {
        val issues = LinkedHashSet<Issue>()
        val noComments = html.replace(htmlComment, "")
        val styles = StringBuilder(css)
        styleBlock.findAll(noComments).forEach { styles.append('\n').append(it.groupValues[1]) }

        val markup = noComments.replace(rawBlock, "$1$3")
        openTag.findAll(markup).forEach { match ->
            val tag = match.groupValues[1].lowercase()
            if (tag !in nativeTags) {
                issues += Issue(Support.UNSUPPORTED, "<$tag>", "Тег <$tag> не переносится в виджет")
            }
            styleAttribute.find(match.groupValues[2])?.let {
                checkDeclarations(it.groupValues[2] + it.groupValues[3], issues)
            }
        }

        val cleanCss = styles.toString().replace(cssComment, "")
        atRule.findAll(cleanCss).forEach {
            val name = "@" + it.groupValues[1].lowercase()
            issues += Issue(Support.UNSUPPORTED, name, "Правило $name не поддерживается")
        }
        declarationBlock.findAll(cleanCss).forEach { checkDeclarations(it.groupValues[1], issues) }
        return issues.toList()
    }

    private fun checkDeclarations(block: String, issues: MutableSet<Issue>) {
        block.split(';').forEach { declaration ->
            if (':' !in declaration) return@forEach
            val name = declaration.substringBefore(':').trim().lowercase()
            val value = declaration.substringAfter(':').trim().lowercase()
            when {
                name.isEmpty() -> Unit
                "gradient(" in value ->
                    issues += Issue(Support.BITMAP, name, "Градиент в $name будет нарисован картинкой")
                name in nativeProperties -> Unit
                name in bitmapProperties ->
                    issues += Issue(Support.BITMAP, name, "$name будет нарисовано картинкой")
                else ->
                    issues += Issue(Support.UNSUPPORTED, name, "Свойство $name не поддерживается")
            }
        }
    }
}
