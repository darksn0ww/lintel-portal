package io.github.darksn0ww.lintel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FireTvTest {
    @Test fun onlyTheStockHomeScreenIsCovered() {
        val google = "com.google.android.apps.tv.launcherx"
        assertTrue(isStockHome(google, "$google.home.HomeActivity"))
        assertTrue(isStockHome(AMAZON_LAUNCHER, "com.amazon.tv.launcher.ui.HomeActivity_vNext"))
        assertFalse(isStockHome(AMAZON_LAUNCHER, "com.amazon.tv.launcher.navigation.NavigationActivity"))
        assertFalse(isStockHome("com.amazon.tv.settings.v2", "com.amazon.tv.settings.v2.tv.HomeActivity"))
        assertFalse(isStockHome("com.example.app", "com.example.HomeActivity"))
    }
}
