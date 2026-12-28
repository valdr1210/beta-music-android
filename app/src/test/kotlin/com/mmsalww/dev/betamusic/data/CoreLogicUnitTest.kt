package com.mmsalww.dev.betamusic.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CoreLogicUnitTest {

    // --- UpdateInstaller ---

    @Test
    fun isSafeApkUrl_acceptsValidReleaseAsset() {
        val url = "https://github.com/valdr1210/beta-music-android/releases/download/v1.6.1/beta-music.apk"
        assertTrue(UpdateInstaller.isSafeApkUrl(url))
    }

    @Test
    fun isSafeApkUrl_rejectsPathTraversalQueryFragmentAndOtherRepos() {
        assertFalse(
            UpdateInstaller.isSafeApkUrl(
                "https://github.com/valdr1210/beta-music-android/releases/download/../../other/repo/evil.apk",
            ),
        )
        assertFalse(
            UpdateInstaller.isSafeApkUrl(
                "https://github.com/valdr1210/beta-music-android/releases/download/%2e%2e/other/repo/evil.apk",
            ),
        )
        assertFalse(
            UpdateInstaller.isSafeApkUrl(
                "https://github.com/valdr1210/beta-music-android/releases/download/v1.6.1/app.apk?token=abc",
            ),
        )
        assertFalse(
            UpdateInstaller.isSafeApkUrl(
                "https://github.com/valdr1210/beta-music-android/releases/download/v1.6.1/app.apk#frag",
            ),
        )
        assertFalse(
            UpdateInstaller.isSafeApkUrl(
                "http://github.com/valdr1210/beta-music-android/releases/download/v1.6.1/app.apk",
            ),
        )
        assertFalse(
            UpdateInstaller.isSafeApkUrl(
                "https://github.com/evil/repo/releases/download/v1.0/app.apk",
            ),
        )
    }

    @Test
    fun normalizeExpectedSha256_failsClosedOnMissingOrInvalid() {
        assertNull(UpdateInstaller.normalizeExpectedSha256(null))
        assertNull(UpdateInstaller.normalizeExpectedSha256(""))
        assertNull(UpdateInstaller.normalizeExpectedSha256("sha256:not-hex"))
        assertNull(UpdateInstaller.normalizeExpectedSha256("sha256:abcd"))

        val valid = "a".repeat(64)
        assertEquals(valid, UpdateInstaller.normalizeExpectedSha256("sha256:${valid.uppercase()}"))
        assertEquals(valid, UpdateInstaller.normalizeExpectedSha256("  $valid  "))
    }

    // --- TrackDownloader ---

    @Test
    fun detectAudioFormat_identifiesMagicBytesAndFallsBackToContentType() {
        assertEquals("mp3", TrackDownloader.detectAudioFormat("ID3\u0003\u0000".toByteArray(), null).extension)
        assertEquals("flac", TrackDownloader.detectAudioFormat("fLaC\u0000\u0000".toByteArray(), null).extension)
        assertEquals("ogg", TrackDownloader.detectAudioFormat("OggS\u0000\u0002".toByteArray(), null).extension)
        val mp4Header = byteArrayOf(0, 0, 0, 0x18, 'f'.code.toByte(), 't'.code.toByte(), 'y'.code.toByte(), 'p'.code.toByte())
        assertEquals("m4a", TrackDownloader.detectAudioFormat(mp4Header, null).extension)
        val webmHeader = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())
        assertEquals("webm", TrackDownloader.detectAudioFormat(webmHeader, null).extension)
        assertEquals("flac", TrackDownloader.detectAudioFormat(ByteArray(4), "audio/flac").extension)
        assertEquals("m4a", TrackDownloader.detectAudioFormat(ByteArray(4), "audio/mp4; codecs=mp4a").extension)
    }

    @Test
    fun computeId3Bounds_skipsLeadingId3v2AndTrailingId3v1() {
        val tmp = File.createTempFile("id3_test_", ".mp3")
        try {
            // ID3v2 header: 10 bytes + 20 bytes payload (syncsafe 20)
            val id3v2 = ByteArray(30)
            id3v2[0] = 'I'.code.toByte()
            id3v2[1] = 'D'.code.toByte()
            id3v2[2] = '3'.code.toByte()
            id3v2[3] = 3
            id3v2[9] = 20

            val audio = ByteArray(256) { 0x55 }

            // ID3v1 tail: 128 bytes starting with "TAG"
            val id3v1 = ByteArray(128)
            id3v1[0] = 'T'.code.toByte()
            id3v1[1] = 'A'.code.toByte()
            id3v1[2] = 'G'.code.toByte()

            tmp.writeBytes(id3v2 + audio + id3v1)
            val (start, end) = TrackDownloader.computeId3Bounds(tmp)
            assertEquals(30L, start)
            assertEquals(30L + 256L, end)
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun sanitizeFileName_stripsInvalidChars() {
        assertEquals("Artist_Name - Track_ 1", TrackDownloader.sanitizeFileName("  Artist/Name - Track: 1.. "))
        assertEquals("track", TrackDownloader.sanitizeFileName("..."))
    }

    // --- InnerTubeClient ---

    @Test
    fun accountCacheKey_isolatesDifferentCookies() {
        val anon = InnerTubeClient.accountCacheKey(null)
        val a = InnerTubeClient.accountCacheKey("SAPISID=userA;")
        val b = InnerTubeClient.accountCacheKey("SAPISID=userB;")
        assertEquals("anon", anon)
        assertNotEquals(anon, a)
        assertNotEquals(a, b)
        assertEquals(a, InnerTubeClient.accountCacheKey("SAPISID=userA;"))
    }

    @Test
    fun collectShelves_handlesMalformedJsonWithoutThrowing() {
        val malformed = Json.parseToJsonElement(
            """
            {
              "musicCarouselShelfRenderer": {
                "header": "not-an-object",
                "contents": "not-an-array"
              }
            }
            """.trimIndent(),
        )
        val out = mutableListOf<HomeShelf>()
        InnerTubeClient.collectShelves(malformed, out)
        assertTrue(out.isEmpty())
    }

    @Test
    fun collectSearchResults_handlesMalformedNodesSafely() {
        val malformed = Json.parseToJsonElement(
            """
            {
              "musicCardShelfRenderer": {
                "title": 123,
                "subtitle": null,
                "thumbnail": []
              },
              "musicResponsiveListItemRenderer": {
                "navigationEndpoint": "bad",
                "flexColumns": 42
              }
            }
            """.trimIndent(),
        )
        val artists = mutableListOf<ArtistResult>()
        val tracks = mutableListOf<Track>()
        InnerTubeClient.collectSearchResults(malformed, artists, tracks)
        assertTrue(artists.isEmpty())
        assertTrue(tracks.isEmpty())
    }

    // --- SponsorBlockClient ---

    @Test
    fun parseSegments_parsesValidAndIgnoresMalformedEntries() {
        val raw = """
            [
              {"segment": [10.5, 25.0], "category": "sponsor"},
              {"segment": "bad", "category": "intro"},
              {"segment": [30.0], "category": "outro"},
              {"segment": [40.0, 50.0]}
            ]
        """.trimIndent()
        val parsed = SponsorBlockClient.parseSegments(raw)!!
        assertEquals(2, parsed.size)
        assertEquals(10_500L, parsed[0].startMs)
        assertEquals(25_000L, parsed[0].endMs)
        assertEquals("sponsor", parsed[0].category)
        assertEquals("skip", parsed[1].category)
        assertNull(SponsorBlockClient.parseSegments("not-json"))
    }

    // --- UncutClient ---

    @Test
    fun isAllowedAudioUrl_allowsOnlyHttpsRawGithub() {
        assertTrue(UncutClient.isAllowedAudioUrl("https://raw.githubusercontent.com/valdr1210/beta-bd/main/index.json"))
        assertFalse(UncutClient.isAllowedAudioUrl("http://raw.githubusercontent.com/valdr1210/beta-bd/main/index.json"))
        assertFalse(UncutClient.isAllowedAudioUrl("https://evil.example.com/index.json"))
        assertFalse(UncutClient.isAllowedAudioUrl("https://user@raw.githubusercontent.com/a/b.mp3"))
    }
}
