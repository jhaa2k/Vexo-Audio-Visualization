package com.vexo.studio

import android.content.Intent
import android.content.IntentFilter
import android.os.PatternMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Open the real Settings screen, scroll to the Developer panel, and intercept
 *  the actual Android VIEW intent so no network or Telegram account is needed. */
@UnstableApi
@RunWith(AndroidJUnit4::class)
class DeveloperTelegramDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun developerPresetsLinkOpensExactChannelFromRealSettings() {
        rule.waitUntil(30_000) {
            rule.onAllNodesWithContentDescription("Studio menu").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithContentDescription("Studio menu").performClick()
        rule.onNodeWithText("Settings", ignoreCase=true).performClick()
        rule.onNodeWithText("LATEST APP / RELEASES",ignoreCase=true).performScrollTo().assertIsDisplayed()
        val telegram = rule.onNodeWithTag("developer_telegram_presets").performScrollTo().assertIsDisplayed()
        val inst = InstrumentationRegistry.getInstrumentation()
        val filter = IntentFilter(Intent.ACTION_VIEW).apply {
            addDataScheme("https")
            addDataAuthority("t.me", null)
            addDataPath("/VexoStudioOfficial", PatternMatcher.PATTERN_LITERAL)
            addCategory(Intent.CATEGORY_DEFAULT)
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val monitor = inst.addMonitor(filter, null, true)
        try {
            telegram.performClick()
            rule.waitUntil(5_000) { monitor.hits > 0 }
            assertEquals(1, monitor.hits)
        } finally {
            inst.removeMonitor(monitor)
        }
        telegram.assertIsDisplayed()
    }
}
