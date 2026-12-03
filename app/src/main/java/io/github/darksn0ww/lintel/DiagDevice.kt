package io.github.darksn0ww.lintel

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The TV's side of a bug report: what Android can say about it. */

class LintelApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty()
        runCatching { Diag.start(filesDir, version) }
    }
}

fun aboutThisTv(ctx: Context): List<String> {
    fun yes(check: () -> Boolean) = runCatching { if (check()) "yes" else "no" }.getOrDefault("unknown")
    val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull()
    val memory = ActivityManager.MemoryInfo().also { ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
    val mb = 1024 * 1024
    return listOf(
        "Lintel $version",
        "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        "Language: ${Locale.getDefault().toLanguageTag()}",
        "TV on for: ${SystemClock.elapsedRealtime() / 3_600_000} hours",
        "Memory free: ${memory.availMem / mb} of ${memory.totalMem / mb} MB" + if (memory.lowMemory) " (low)" else "",
        "Storage free: " + runCatching { "${StatFs(ctx.filesDir.path).availableBytes / mb} MB" }.getOrDefault("unknown"),
        "Home button allowed: " + yes {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .orEmpty().contains(ctx.packageName + "/")
        },
        "Notification access: " + yes { ctx.packageName in NotificationManagerCompat.getEnabledListenerPackages(ctx) },
        "May install updates: " + yes { ctx.packageManager.canRequestPackageInstalls() },
    )
}

/** Why Android last closed the app (Android 11 and later). Its descriptions are left out. */
fun recentExits(ctx: Context): List<String> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return listOf("not known on this Android version")
    val stamp = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault())
    return runCatching {
        ctx.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 10).map {
            val why = when (it.reason) {
                ApplicationExitInfo.REASON_ANR -> "stopped responding"
                ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "crashed"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "closed to free memory"
                ApplicationExitInfo.REASON_USER_REQUESTED -> "stopped by the user or adb"
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "used too much of the TV"
                ApplicationExitInfo.REASON_SIGNALED -> "killed by the system"
                else -> "reason ${it.reason}"
            }
            "${stamp.format(Instant.ofEpochMilli(it.timestamp))}  $why (memory ${it.pss / 1024} MB)"
        }
    }.getOrDefault(emptyList())
}
