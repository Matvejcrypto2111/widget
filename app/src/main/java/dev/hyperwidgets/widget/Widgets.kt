package dev.hyperwidgets.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import dev.hyperwidgets.engine.Engine
import java.util.concurrent.TimeUnit

class HyperWidgetProvider : AppWidgetProvider() {
    companion object {
        const val ACTION = "dev.hyperwidgets.ACTION"
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Widgets.schedule(context)
        ids.forEach { Widgets.refresh(context, it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        Widgets.refresh(context, id)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION) {
            Widgets.refresh(context, intent.getIntExtra("id", 0), intent.getStringExtra("action").orEmpty())
        }
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        val editor = Widgets.prefs(context).edit()
        ids.forEach { editor.remove("project$it").remove("param$it") }
        editor.apply()
    }

    override fun onDisabled(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork("periodic")
    }
}

object Widgets {
    fun prefs(context: Context) = context.getSharedPreferences("widgets", Context.MODE_PRIVATE)

    fun ids(context: Context): IntArray = AppWidgetManager.getInstance(context)
        .getAppWidgetIds(ComponentName(context, HyperWidgetProvider::class.java))

    fun schedule(context: Context, replace: Boolean = false) {
        val minutes = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            .getInt("interval", 30).coerceAtLeast(15)
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "periodic",
            if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<RefreshWorker>(minutes.toLong(), TimeUnit.MINUTES).build()
        )
    }

    fun refresh(context: Context, id: Int, action: String = "") {
        val data = Data.Builder().putInt("id", id).putString("action", action).build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "widget$id", ExistingWorkPolicy.APPEND_OR_REPLACE,
            OneTimeWorkRequestBuilder<RefreshWorker>().setInputData(data).build()
        )
    }

    fun update(context: Context, id: Int, action: String) {
        val project = prefs(context).getString("project$id", null) ?: return
        val manager = AppWidgetManager.getInstance(context)
        val options = manager.getAppWidgetOptions(id)
        val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 } ?: 250
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 110
        manager.updateAppWidget(id, Engine.build(context, project, id, width, height, action).views)
    }
}

class RefreshWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val single = inputData.getInt("id", 0)
        val ids = if (single != 0) intArrayOf(single) else Widgets.ids(applicationContext)
        ids.forEach { id ->
            runCatching { Widgets.update(applicationContext, id, inputData.getString("action").orEmpty()) }
                .onFailure { android.util.Log.e("HyperWidgets", "widget $id", it) }
        }
        return Result.success()
    }
}
