package com.vishva.scanner

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureScreenRoboImage
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders each screen to a PNG (a Pixel-sized phone) so the design can be reviewed without a device. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private fun shot(name: String, content: @Composable () -> Unit) {
        compose.setContent { VishvaTheme { Box(Modifier.fillMaxSize().background(Night)) { content() } } }
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    private fun scanDir(n: Int) = File(ApplicationProvider.getApplicationContext<android.content.Context>().filesDir, "scans").apply {
        deleteRecursively(); mkdirs()
        repeat(n) { i ->
            val c = PointCloud()
            repeat(2000 * (i + 1)) { c.add(it * 0.01f, 0f, 0f, 0xFFFFFF) }
            File(this, "scan-$i.ply").outputStream().use(c::writePly)
        }
    }

    @Test fun welcome() = shot("1-welcome") { WelcomeScreen {} }
    @Test fun galleryEmpty() = shot("2-gallery-empty") { GalleryScreen(scanDir(0), {}, {}, {}) }
    @Test fun gallery() = shot("3-gallery") { GalleryScreen(scanDir(3), {}, {}, {}) }
    @Test fun settings() = shot("4-settings") { SettingsScreen(scanDir(3)) {} }
    /** Taps through the real app like a user, saving one frame per step (dialogs included). */
    @Test fun walkthrough() {
        scanDir(3)
        compose.setContent { VishvaTheme { VishvaApp() } }
        var n = 0
        fun frame() { compose.waitForIdle(); captureScreenRoboImage("build/screenshots/walk/${n++}.png") }
        fun tap(text: String) { compose.onNodeWithText(text).performClick(); frame() }
        frame() // welcome
        tap("Get started")
        tap("Settings")
        tap("Balanced")
        tap("Delete all scans")
        tap("Keep them")
        tap("Back")
        compose.onAllNodesWithText("Delete")[0].performClick(); frame()
        tap("Delete scan")
    }

    @Test fun scanPanel() = shot("5-scan-panel") {
        // Grey stands in for the live camera feed.
        Box(Modifier.fillMaxSize().background(Color(0xFF5A5A55))) {
            ScanPanel(48_210, null, saving = false, onDiscard = {}, onFinish = {}, modifier = Modifier.align(Alignment.BottomCenter))
        }
    }
}
