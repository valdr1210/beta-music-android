package com.mmsalww.dev.betamusic.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.mmsalww.dev.betamusic.ui.i18n.AppLanguage
import com.mmsalww.dev.betamusic.ui.i18n.stringsFor
import org.junit.Rule
import org.junit.Test

/** Smoke UI test verifying localized βeta Music strings render cleanly in Compose. */
class MainScreenTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun localizedAppName_renders() {
    val strings = stringsFor(AppLanguage.EN)
    composeTestRule.setContent { Text(strings.appName) }
    composeTestRule.onNodeWithText("βeta Music").assertExists()
  }
}
