package dev.hyperwidgets.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CompatibilityTest {
    private fun subjects(html: String, css: String = "") =
        CompatibilityAnalyzer.analyze(html, css).map { it.subject to it.support }

    @Test
    fun supportedMarkupHasNoIssues() =
        assertEquals(emptyList<Any>(), subjects("<div><p>Привет</p></div>", "p { color: red; }"))

    @Test
    fun unsupportedTagIsReportedOnce() =
        assertEquals(listOf("<video>" to Support.UNSUPPORTED), subjects("<video></video><video></video>"))

    @Test
    fun gradientIsBitmap() =
        assertEquals(
            listOf("background" to Support.BITMAP),
            subjects("", "div { background: linear-gradient(red, blue) }")
        )

    @Test
    fun inlineAndEmbeddedStylesAreChecked() =
        assertEquals(
            listOf("transform" to Support.UNSUPPORTED, "filter" to Support.UNSUPPORTED),
            subjects("<div style=\"transform: rotate(5deg)\"></div><style>div{filter:blur(2px)}</style>")
        )

    @Test
    fun commentsAndScriptTextAreIgnored() =
        assertEquals(
            emptyList<Any>(),
            subjects("<!-- <video> --><script>const s = '<canvas>';</script>", "/* a { float: left } */")
        )

    @Test
    fun atRulesAreReported() =
        assertEquals(
            listOf("@keyframes" to Support.UNSUPPORTED),
            subjects("", "@keyframes a { from { color: red } to { color: blue } }")
        )
}
