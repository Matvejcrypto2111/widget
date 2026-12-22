package dev.hyperwidgets.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import dev.hyperwidgets.engine.store

/** Настройка одного экземпляра: проект и параметр (HyperWidgets.config.param). */
class ConfigActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        if (id == 0) return finish()

        val projects = store(this).list()
        val param = EditText(this).apply {
            hint = if (projects.isEmpty()) "Сначала создайте проект в приложении" else "Параметр (необязательно)"
            setText(Widgets.prefs(context).getString("param$id", ""))
        }
        val list = ListView(this)
        list.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, projects)
        list.setOnItemClickListener { _, _, position, _ ->
            Widgets.prefs(this).edit()
                .putString("project$id", projects[position])
                .putString("param$id", param.text.toString())
                .apply()
            Widgets.schedule(this)
            Widgets.refresh(this, id)
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
            finish()
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(param)
            addView(list)
        })
    }
}
