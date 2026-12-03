package io.github.darksn0ww.lintel

import android.os.Build

// Amazon Fire TV (Fire OS) support is experimental and has not been tried on a device.

val onFireTv = Build.MANUFACTURER.equals("Amazon", ignoreCase = true)

const val AMAZON_LAUNCHER = "com.amazon.tv.launcher"
private const val AMAZON_HOME = "com.amazon.tv.launcher.ui.HomeActivity_vNext"

/**
 * Whether a window that just opened is the TV's own home screen, to be covered by the dashboard.
 * On Fire TV only that one screen counts: its settings and menus, and the children's profile home,
 * are left alone.
 */
fun isStockHome(packageName: String, className: String): Boolean = when (packageName) {
    HomeOverrideService.GOOGLE_TV_LAUNCHER -> className.contains("HomeActivity")
    AMAZON_LAUNCHER -> className == AMAZON_HOME
    else -> false
}
