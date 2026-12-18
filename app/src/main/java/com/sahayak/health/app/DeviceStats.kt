package com.sahayak.health.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import java.io.File

/** Phone facts for the speed test and the setup screen. */
object DeviceStats {

    /** Memory this app is using now (resident set size), in MB. Includes the parts of the model file in RAM. */
    fun processRssMb(): Double = readStatusKb("VmRSS") / 1024.0

    /** The most memory this app has used since it started, in MB. */
    fun processPeakMb(): Double = readStatusKb("VmHWM") / 1024.0

    private fun readStatusKb(key: String): Long = try {
        File("/proc/self/status").readLines()
            .firstOrNull { it.startsWith("$key:") }
            ?.replace(Regex("[^0-9]"), "")?.toLongOrNull() ?: 0L
    } catch (e: Exception) {
        0L
    }

    data class Ram(val totalMb: Long, val availableMb: Long, val low: Boolean)

    fun ram(context: Context): Ram {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return Ram(info.totalMem / 1024 / 1024, info.availMem / 1024 / 1024, info.lowMemory)
    }

    /** Battery temperature in °C, a good stand-in for "how hot is the phone". */
    fun batteryTempC(context: Context): Double? {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val tenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        return if (tenths == Int.MIN_VALUE) null else tenths / 10.0
    }

    fun phoneSummary(): String {
        val soc = if (Build.VERSION.SDK_INT >= 31) {
            try { Build::class.java.getField("SOC_MODEL").get(null) as? String ?: "unknown" } catch (e: Exception) { "unknown" }
        } else {
            Build.HARDWARE
        }
        return "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), " +
            "chip $soc, ${Runtime.getRuntime().availableProcessors()} cores, ABI ${Build.SUPPORTED_ABIS.joinToString()}"
    }

    /** True when the installed app does NOT hold the INTERNET permission (the privacy promise). */
    fun hasNoInternetPermission(context: Context): Boolean {
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        return info.requestedPermissions?.none { it == android.Manifest.permission.INTERNET } ?: true
    }
}
