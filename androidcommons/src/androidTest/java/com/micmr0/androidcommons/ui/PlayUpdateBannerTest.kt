package com.micmr0.androidcommons.ui

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.play.core.appupdate.testing.FakeAppUpdateManager
import com.micmr0.androidcommons.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlayUpdateBannerTest {
    @get:Rule val compose = createComposeRule()

    @Test fun flexibleUpdate() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fake = FakeAppUpdateManager(context)
        val prefs = context.getSharedPreferences("play_updates", 0)
        prefs.edit().clear().commit()
        var time by mutableLongStateOf(1_000L)
        var generation by mutableIntStateOf(0)
        val action = context.getString(R.string.play_update_action)
        compose.setContent {
            key(generation) { UpdateBanner(fake, now = { time }) }
        }
        compose.onNodeWithText(action).assertDoesNotExist()
        compose.runOnIdle {
            fake.setUpdateAvailable(1000000)
            generation++
        }
        compose.onNodeWithText(action).assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.play_update_later)).performClick()
        compose.onNodeWithText(action).assertDoesNotExist()
        compose.runOnIdle {
            time += 86_340_000L
            generation++
        }
        compose.onNodeWithText(action).assertDoesNotExist()
        compose.runOnIdle { time += 60_000L }
        compose.onNodeWithText(action).performClick()
        compose.runOnIdle {
            assertTrue(fake.isConfirmationDialogVisible)
            fake.userAcceptsUpdate()
        }
        compose.onNodeWithText(context.getString(R.string.play_update_downloading)).assertIsDisplayed()
        compose.onNodeWithText(action).assertDoesNotExist()
        compose.runOnIdle { fake.downloadStarts() }
        compose.onNodeWithText(context.getString(R.string.play_update_downloading)).assertIsDisplayed()
        compose.onNodeWithText(action).assertDoesNotExist()
        compose.runOnIdle { fake.downloadCompletes() }
        compose.onNodeWithText(context.getString(R.string.play_update_restart)).performClick()
        compose.runOnIdle { assertTrue(fake.isInstallSplashScreenVisible) }
    }

    @Test fun canceledUpdateRestoresAction() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fake = FakeAppUpdateManager(context)
        context.getSharedPreferences("play_updates", 0).edit().clear().commit()
        val action = context.getString(R.string.play_update_action)
        var generation by mutableIntStateOf(0)
        compose.setContent { key(generation) { UpdateBanner(fake) } }
        compose.runOnIdle {
            fake.setUpdateAvailable(1000000)
            generation++
        }
        compose.onNodeWithText(action).performClick()
        compose.runOnIdle {
            assertTrue(fake.isConfirmationDialogVisible)
            fake.userRejectsUpdate()
        }
        compose.onNodeWithText(action).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.play_update_downloading)).assertDoesNotExist()
    }
}
