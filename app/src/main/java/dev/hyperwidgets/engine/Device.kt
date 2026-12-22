package dev.hyperwidgets.engine

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.json.JSONObject

/** Снимок данных устройства, который видит скрипт. */
object Device {
    fun snapshot(context: Context): JSONObject {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = battery?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val memory = ActivityManager.MemoryInfo().also {
            (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(it)
        }
        val disk = StatFs(Environment.getDataDirectory().path)
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        val type = when {
            network == null -> "none"
            network.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            network.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            else -> "other"
        }
        return JSONObject()
            .put("battery", JSONObject()
                .put("level", if (level < 0) JSONObject.NULL else level * 100 / scale)
                .put("charging", status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
                .put("temperature", (battery?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0))
            .put("model", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("android", Build.VERSION.RELEASE)
            .put("hyperos", systemProperty("ro.mi.os.version.name"))
            .put("ram", JSONObject().put("total", memory.totalMem).put("free", memory.availMem))
            .put("storage", JSONObject().put("total", disk.totalBytes).put("free", disk.availableBytes))
            .put("network", type)
            .put("time", JSONObject()
                .put("millis", System.currentTimeMillis())
                .put("time", SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()))
                .put("date", SimpleDateFormat("d MMMM, EEEE", Locale("ru")).format(Date())))
    }

    /** Неофициальный способ: публичного API для версии HyperOS нет. */
    private fun systemProperty(name: String): String = try {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
            .invoke(null, name) as String
    } catch (e: Exception) {
        ""
    }
}
