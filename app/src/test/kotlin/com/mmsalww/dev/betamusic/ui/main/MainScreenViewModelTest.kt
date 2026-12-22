package com.mmsalww.dev.betamusic.ui.main

import com.mmsalww.dev.betamusic.data.LyricsClient
import com.mmsalww.dev.betamusic.ui.components.cleanArtistText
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
  fun parseLrc_handlesMultiTimestampAndFractionalMs() {
    val lrc = "[00:10.5][01:02.05]Chorus line\n[00:03.123]First line\n"
    val parsed = LyricsClient.parseLrc(lrc)
    assertEquals(3, parsed.size)
    assertEquals(3_123L, parsed[0].timeMs)
    assertEquals("First line", parsed[0].text)
    assertEquals(10_500L, parsed[1].timeMs)
    assertEquals("Chorus line", parsed[1].text)
    assertEquals(62_050L, parsed[2].timeMs)
    assertEquals("Chorus line", parsed[2].text)
  }

  @Test
  fun cleanArtistText_filtersNoiseWords() {
    assertEquals("Daft Punk", cleanArtistText("Композиция • Daft Punk • 3:45"))
    assertEquals("Radiohead", cleanArtistText("Song • Radiohead"))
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
      assertTrue(s.updateAvailable.contains("%s"))
      assertTrue(s.download.isNotBlank())
      assertTrue(s.back.isNotBlank())
      assertTrue(s.playPause.isNotBlank())
      assertTrue(s.previousTrack.isNotBlank())
      assertTrue(s.nextTrack.isNotBlank())
      assertTrue(s.like.isNotBlank())
      assertTrue(s.popular.isNotBlank())
      assertTrue(s.seeAll.isNotBlank())
      assertTrue(s.noTracksFound.isNotBlank())
    }
  }
}
