package dev.hyperwidgets.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import dev.hyperwidgets.core.Node

/** Строит обычные View по дереву и рисует их в картинку для виджета. */
class Renderer(private val context: Context, private val images: Map<String, ByteArray>) {
    private val density = context.resources.displayMetrics.density

    fun render(root: Node, widthPx: Int, heightPx: Int): Bitmap {
        val width = widthPx.coerceIn(1, 1200)
        val height = heightPx.coerceIn(1, 1200)
        val view = build(root)
        view.measure(exactly(width), exactly(height))
        view.layout(0, 0, width, height)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    }

    private fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)

    private fun px(value: String?): Int? =
        value?.trim()?.removeSuffix("px")?.removeSuffix("dp")?.toFloatOrNull()?.let { (it * density).toInt() }

    private fun color(value: String?): Int? = value?.let { runCatching { Color.parseColor(it.trim()) }.getOrNull() }

    private fun build(node: Node): View {
        val style = node.style
        val view: View = when (node.tag) {
            "img" -> ImageView(context).apply {
                images[node.attrs["src"]]?.let { setImageBitmap(decode(it)) }
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            "progress" -> ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = node.attrs["max"]?.toIntOrNull() ?: 100
                progress = node.attrs["value"]?.toFloatOrNull()?.toInt() ?: 0
                color(style["color"])?.let { progressDrawable.setTint(it) }
            }
            "p", "span", "h1", "h2", "h3" -> TextView(context).apply {
                text = node.text
                val base = when (node.tag) { "h1" -> 28f; "h2" -> 22f; "h3" -> 18f; else -> 14f }
                textSize = style["font-size"]?.removeSuffix("px")?.toFloatOrNull() ?: base
                setTextColor(color(style["color"]) ?: Color.WHITE)
                if (style["font-weight"] == "bold" || node.tag.startsWith("h")) setTypeface(typeface, Typeface.BOLD)
                gravity = when (style["text-align"]) {
                    "center" -> Gravity.CENTER_HORIZONTAL
                    "right" -> Gravity.END
                    else -> Gravity.START
                }
                style["max-lines"]?.toIntOrNull()?.let { maxLines = it }
            }
            else -> LinearLayout(context).apply {
                orientation = if (style["flex-direction"] == "row") LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
                val row = orientation == LinearLayout.HORIZONTAL
                node.children.filter { it.tag != "button" && it.tag != "clock" && it.style["display"] != "none" }
                    .forEach { child -> addView(build(child), params(child, row)) }
            }
        }
        background(node)?.let { view.background = it }
        px(style["padding"])?.let { view.setPadding(it, it, it, it) }
        style["opacity"]?.toFloatOrNull()?.let { view.alpha = it.coerceIn(0f, 1f) }
        if (style["visibility"] == "hidden") view.visibility = View.INVISIBLE
        return view
    }

    private fun params(node: Node, row: Boolean): LinearLayout.LayoutParams {
        val width = px(node.style["width"])
        val height = if (node.style["height"] == "100%") ViewGroup.LayoutParams.MATCH_PARENT else px(node.style["height"])
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        return LinearLayout.LayoutParams(width ?: if (row) 0 else match, height ?: wrap).apply {
            if (row && width == null) weight = 1f
            px(node.style["margin"])?.let { setMargins(it, it, it, it) }
        }
    }

    private fun background(node: Node): GradientDrawable? {
        val value = node.style["background"] ?: node.style["background-image"] ?: node.style["background-color"]
        val radius = px(node.style["border-radius"])
        if (value == null && radius == null) return null
        return GradientDrawable().apply {
            setCornerRadius((radius ?: 0).toFloat())
            val stops = value?.takeIf { "gradient(" in it }
                ?.let { Regex("#[0-9a-fA-F]{3,8}").findAll(it).mapNotNull { m -> color(m.value) }.toList() }
            if (stops != null && stops.size >= 2) {
                orientation = GradientDrawable.Orientation.TL_BR
                setColors(stops.toIntArray())
            } else {
                setColor(color(value) ?: Color.TRANSPARENT)
            }
        }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 800) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
