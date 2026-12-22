package com.mmsalww.dev.betamusic.ui.main

import com.mmsalww.dev.betamusic.ui.components.formatTimeMs
import com.mmsalww.dev.betamusic.ui.i18n.AppLanguage
import com.mmsalww.dev.betamusic.ui.i18n.stringsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MainScreenViewModelTest {
  @Test
  fun formatTimeMs_formatsMinutesAndHours() {
    assertEquals("0:00", formatTimeMs(0L))
    assertEquals("3:05", formatTimeMs(185_000L))
    assertEquals("1:12:05", formatTimeMs(4_325_000L))
  }

  @Test
  fun appLanguage_resolvesKnownAndFallbackCodes() {
    assertEquals(AppLanguage.EN, AppLanguage.fromCode("en_US"))
    assertEquals(AppLanguage.JA, AppLanguage.fromCode("ja_JP"))
    assertEquals(AppLanguage.EN, AppLanguage.fromCode("unknown_CODE"))
  }

  @Test
  fun allLocales_provideRequiredStrings() {
    for (lang in AppLanguage.entries) {
      val s = stringsFor(lang)
      assertTrue(s.appName.isNotBlank())
      assertTrue(s.chooseArtist.isNotBlank())
      assertTrue(s.cancel.isNotBlank())
      assertTrue(s.close.isNotBlank())
      assertTrue(s.signInTitle.isNotBlank())
      assertTrue(s.done.isNotBlank())
    }
  }
}
