package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.capability.action.AndroidActionExecutor
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `app name matches Lily - Always`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("Lily - Always", context.getString(R.string.app_name))
    }

    @Test
    fun `companion UI renders primary controls and navigates across hubs`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("active_brain_pill").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_input_field").assertIsDisplayed()
        composeRule.onNodeWithTag("send_message_button").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_tasks").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("autonomy_chip_authorized").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_life").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("save_checkin_button").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_memory").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("memory_search_field").assertIsDisplayed()

        composeRule.onNodeWithTag("nav_system").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("import_model_saf_button").assertIsDisplayed()
    }

    @Test
    fun `open youtube succeeds quickly when installed and reports accurately when missing`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val executor = AndroidActionExecutor(context)

        // When YouTube is NOT installed
        val missingResult = executor.launchApp("YouTube")
        assertFalse(missingResult.succeeded)
        assertTrue(missingResult.summary.contains("not installed", ignoreCase = true))

        // Register YouTube in ShadowPackageManager
        val shadowPm = shadowOf(context.packageManager)
        val ytPackage = "com.google.android.youtube"
        val ytActivityName = "com.google.android.youtube.HomeActivity"
        val resolveInfo = android.content.pm.ResolveInfo().apply {
            nonLocalizedLabel = "YouTube"
            activityInfo = ActivityInfo().apply {
                packageName = ytPackage
                name = ytActivityName
                nonLocalizedLabel = "YouTube"
                exported = true
                applicationInfo = ApplicationInfo().apply {
                    packageName = ytPackage
                    nonLocalizedLabel = "YouTube"
                }
            }
        }
        @Suppress("DEPRECATION")
        run {
            shadowPm.addResolveInfoForIntent(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(ytPackage),
                resolveInfo
            )
            shadowPm.addResolveInfoForIntent(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(ytPackage, ytActivityName),
                resolveInfo
            )
            shadowPm.addResolveInfoForIntent(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(ytPackage).setClassName(ytPackage, ytActivityName),
                resolveInfo
            )
            shadowPm.addResolveInfoForIntent(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                resolveInfo
            )
        }

        val successResult = executor.launchApp("YouTube")
        assertTrue(successResult.summary, successResult.succeeded)
        assertEquals(ytPackage, successResult.resolvedPackage)
    }
}
