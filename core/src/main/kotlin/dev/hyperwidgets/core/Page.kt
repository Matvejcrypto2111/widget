package dev.hyperwidgets.core

class Node(
    val tag: String,
    val attrs: Map<String, String> = emptyMap(),
    val children: MutableList<Node> = mutableListOf(),
    var text: String = ""
) {
    var style: Map<String, String> = emptyMap()
    val id: String get() = attrs["id"].orEmpty()
    fun all(): Sequence<Node> = sequenceOf(this) + children.asSequence().flatMap { it.all() }
}

/** Разбор подмножества HTML и CSS (селекторы: тег, .класс, #id). */
object Page {
    private val voidTags = setOf("br", "img", "meta", "link", "input", "hr")
    private val inherited = setOf("color", "font-size", "font-weight", "font-style", "text-align")
    private val skip = Regex(
        "<!--.*?-->|<!DOCTYPE[^>]*>|<(script|title)\\b[^>]*>.*?</\\1\\s*>",
        setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
    )
    private val token = Regex("</?[a-zA-Z][^\\s/>]*(?:\"[^\"]*\"|'[^']*'|[^'\">])*>|[^<]+|<")
    private val attr = Regex("([a-zA-Z-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')")
    private val rule = Regex("([^{}]+)\\{([^{}]*)\\}")

    fun parse(html: String, css: String = ""): Node {
        val root = Node("body")
        val stack = mutableListOf(root)
        val sheet = StringBuilder(css)
        var inStyle = false
        token.findAll(html.replace(skip, "")).forEach { match ->
            val raw = match.value
            if (raw.startsWith("</")) {
                val name = raw.drop(2).dropLast(1).trim().lowercase()
                if (name == "style") inStyle = false
                val index = stack.indexOfLast { it.tag == name }
                if (index > 0) while (stack.size > index) stack.removeAt(stack.lastIndex)
            } else if (raw.length > 1 && raw.startsWith("<")) {
                val name = raw.drop(1).takeWhile { !it.isWhitespace() && it != '>' && it != '/' }.lowercase()
                if (name == "style") {
                    inStyle = true
                    return@forEach
                }
                if (name in setOf("html", "head", "body", "meta", "link")) return@forEach
                val attrs = attr.findAll(raw).associate {
                    it.groupValues[1].lowercase() to decode(it.groupValues[2] + it.groupValues[3])
                }
                val node = Node(name, attrs)
                stack.last().children += node
                if (name !in voidTags && !raw.endsWith("/>")) stack += node
            } else if (inStyle) {
                sheet.append('\n').append(raw)
            } else {
                val text = decode(raw.replace(Regex("\\s+"), " ").trim())
                if (text.isEmpty()) return@forEach
                val parent = stack.last()
                if (parent.tag in setOf("div", "body")) parent.children += Node("span", text = text)
                else parent.text = (parent.text + " " + text).trim()
            }
        }
        applyStyles(root, rules(sheet.toString()), emptyMap())
        return root
    }

    private fun decode(value: String) = value.replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&nbsp;", "\u00a0").replace("&amp;", "&")

    private fun declarations(block: String) = block.split(';').filter { ':' in it }.associate {
        it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim()
    }

    private fun rules(css: String): List<Pair<String, Map<String, String>>> =
        rule.findAll(css.replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), ""))
            .flatMap { match ->
                val body = declarations(match.groupValues[2])
                match.groupValues[1].split(',').map { it.trim() to body }
            }
            // тег слабее класса, класс слабее id
            .sortedBy { (selector, _) -> if (selector.startsWith("#")) 2 else if (selector.startsWith(".")) 1 else 0 }
            .toList()

    private fun applyStyles(node: Node, rules: List<Pair<String, Map<String, String>>>, parent: Map<String, String>) {
        val style = LinkedHashMap(parent.filterKeys { it in inherited })
        val classes = node.attrs["class"].orEmpty().split(' ')
        rules.forEach { (selector, body) ->
            val hit = when {
                selector.startsWith("#") -> selector.drop(1) == node.id
                selector.startsWith(".") -> selector.drop(1) in classes
                else -> selector.lowercase() == node.tag
            }
            if (hit) style.putAll(body)
        }
        style.putAll(declarations(node.attrs["style"].orEmpty()))
        node.style = style
        node.children.forEach { applyStyles(it, rules, style) }
    }
}
