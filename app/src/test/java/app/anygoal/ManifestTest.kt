package app.anygoal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Fails the build if anyone adds the Internet permission to the manifest. */
class ManifestTest {
    private fun manifest(): String {
        val candidates = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml"))
        return candidates.first { it.exists() }.readText()
    }

    @Test fun doesNotRequestInternet() {
        assertFalse(manifest().contains("android.permission.INTERNET"))
    }

    @Test fun onlyExpectedPermissions() {
        val perms = Regex("uses-permission android:name=\"([^\"]+)\"").findAll(manifest()).map { it.groupValues[1] }.toSet()
        val expected = setOf(
            "android.permission.POST_NOTIFICATIONS", "android.permission.RECEIVE_BOOT_COMPLETED",
            "android.permission.SYSTEM_ALERT_WINDOW", "android.permission.PACKAGE_USAGE_STATS",
            "android.permission.FOREGROUND_SERVICE", "android.permission.FOREGROUND_SERVICE_SPECIAL_USE",
        )
        assertTrue("Unexpected permissions: $perms", perms == expected)
    }

    @Test fun canBeChosenAsHomeApp() {
        val m = manifest()
        assertTrue(m.contains("android.intent.category.HOME"))
    }
}
