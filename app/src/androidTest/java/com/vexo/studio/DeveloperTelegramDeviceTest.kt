package com.vexo.studio

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.media3.common.util.UnstableApi
import com.vexo.studio.model.AppSettings
import com.vexo.studio.ui.screens.DeveloperPanel
import com.vexo.studio.ui.theme.VexoTheme
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@UnstableApi
@RunWith(AndroidJUnit4::class)
class DeveloperTelegramDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun developerPresetsLinkOpensExactChannelAndHandlesMissingBrowser() {
        val opened = AtomicReference<String>()
        val unavailable = AtomicBoolean(false)
        val handler = object : UriHandler {
            override fun openUri(uri: String) {
                if (unavailable.get()) throw IllegalArgumentException("No activity found")
                opened.set(uri)
            }
        }
        rule.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                VexoTheme(AppSettings()) {
                    CompositionLocalProvider(LocalUriHandler provides handler) {
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { DeveloperPanel() }
                    }
                }
            }
        }
        rule.onNodeWithText("LATEST APP / RELEASES").performScrollTo().assertIsDisplayed()
        val telegram = rule.onNodeWithTag("developer_telegram_presets").performScrollTo().assertIsDisplayed()
        telegram.performClick()
        rule.runOnIdle { assertEquals("https://t.me/VexoStudioOfficial", opened.get()) }
        unavailable.set(true)
        telegram.performClick()
        telegram.assertIsDisplayed()
    }
}
