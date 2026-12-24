package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
class MainActivityLaunchTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `MainActivity renders onboarding screen without crash`() {
        composeRule.onNodeWithTag("create_wallet_button").assertIsDisplayed()
        composeRule.onNodeWithTag("restore_wallet_button").assertIsDisplayed()
        composeRule.onNodeWithTag("language_toggle_button").assertIsDisplayed()
    }
}
