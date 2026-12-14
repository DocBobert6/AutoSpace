package app.autospace.car

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** r233 pure-logic coverage: background playback rule, save
 *  what's playing pick, range stripping, storage host list,
 *  HLS/DASH quality options, inventory delta, download record
 *  quality codec. No Android, no Compose. */
class BrowserR233Test {

    @Test
    fun backgroundPlaybackNeedsAllowlistAndNormalTab() {
        val hosts = setOf("music.example.com")
        assertTrue(
            backgroundPlaybackApplies("music.example.com", hosts, false, false),
        )
        assertTrue(
            backgroundPlaybackApplies("MUSIC.example.com", hosts, false, false),
        )
        assertFalse(
            backgroundPlaybackApplies("other.example.com", hosts, false, false),
        )
        // Private tabs never keep playing; delete-on-exit wins.
        assertFalse(
            backgroundPlaybackApplies("music.example.com", hosts, true, false),
        )
        assertFalse(
            backgroundPlaybackApplies("music.example.com", hosts, false, true),
        )
        assertFalse(backgroundPlaybackApplies("", hosts, false, false))
    }

    @Test
    fun stripRangeParamsKeepsEverythingElse() {
        assertEquals(
            "https://rr.example.com/videoplayback?id=1&itag=137&mime=video%2Fmp4",
            stripRangeParams(
                "https://rr.example.com/videoplayback?id=1&bytestart=0" +
                    "&itag=137&byteend=999&mime=video%2Fmp4",
            ),
        )
        assertEquals(
            "https://example.com/a.mp4#t=3",
            stripRangeParams("https://example.com/a.mp4?bytestart=5&byteend=9#t=3"),
        )
        assertEquals(
            "https://example.com/a.mp4",
            stripRangeParams("https://example.com/a.mp4"),
        )
    }

    @Test
    fun savePlanPrefersManifest() {
        val plan = saveWhatsPlayingPlan(
            listOf(
                SaveCandidate("https://cdn.example.com/big.mp4", "video", "video/mp4", 900_000_000),
                SaveCandidate("https://cdn.example.com/master.m3u8", "video"),
            ),
        )
        assertEquals("https://cdn.example.com/master.m3u8", plan?.primary?.url)
        assertNull(plan?.pairedAudio)
    }

    @Test
    fun savePlanLargestVideoPlusPairedAudio() {
        val plan = saveWhatsPlayingPlan(
            listOf(
                SaveCandidate(
                    "https://rr.example.com/videoplayback?itag=18&mime=video%2Fmp4&clen=1000",
                    "video", "video/mp4",
                ),
                SaveCandidate(
                    "https://rr.example.com/videoplayback?itag=137&mime=video%2Fmp4" +
                        "&clen=5000&bytestart=0&byteend=99",
                    "video", "video/mp4",
                ),
                SaveCandidate(
                    "https://rr.example.com/videoplayback?itag=140&mime=audio%2Fmp4&clen=800",
                    "audio", "audio/mp4",
                ),
                SaveCandidate(
                    "https://rr.example.com/videoplayback?itag=251&mime=audio%2Fwebm&clen=600",
                    "audio", "audio/webm",
                ),
            ),
        )
        assertTrue(plan?.primary?.url?.contains("itag=137") == true)
        assertFalse(plan?.primary?.url?.contains("bytestart") == true)
        assertTrue(plan?.pairedAudio?.url?.contains("itag=140") == true)
    }

    @Test
    fun savePlanNoPairWhenVideoCarriesAudio() {
        val plan = saveWhatsPlayingPlan(
            listOf(
                SaveCandidate(
                    "https://cdn.example.com/v.mp4?codecs=avc1,mp4a",
                    "video", "video/mp4", 5000,
                ),
                SaveCandidate("https://cdn.example.com/a.m4a", "audio", "audio/mp4", 800),
            ),
        )
        assertNull(plan?.pairedAudio)
    }

    @Test
    fun savePlanAudioOnlyAndEmptyAndNoise() {
        val audio = saveWhatsPlayingPlan(
            listOf(SaveCandidate("https://cdn.example.com/song.mp3", "audio")),
        )
        assertEquals("https://cdn.example.com/song.mp3", audio?.primary?.url)
        assertNull(saveWhatsPlayingPlan(emptyList()))
        assertNull(
            saveWhatsPlayingPlan(
                listOf(
                    SaveCandidate("https://cdn.example.com/seg-1.m4s", "video", "video/mp4"),
                    SaveCandidate("blob:https://example.com/x", "video"),
                ),
            ),
        )
    }

    @Test
    fun storageHostsCurrentFirstDedupedCapped() {
        val hosts = storageManagerHosts(
            "Example.com",
            listOf("open.example.com", "example.com"),
            listOf(
                "https://news.example.com/a",
                "https://open.example.com/b",
                "https://blog.example.com/c",
            ),
            listOf("https://saved.example.com/"),
            cap = 4,
        )
        assertEquals(
            listOf(
                "example.com", "open.example.com",
                "news.example.com", "blog.example.com",
            ),
            hosts,
        )
    }

    @Test
    fun hlsQualityOptionsAutoFirstLargestFirst() {
        val master = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,CODECS="avc1,mp4a"
            low/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=4500000,RESOLUTION=1920x1080,CODECS="avc1,mp4a"
            hi/index.m3u8
        """.trimIndent()
        val options = hlsQualityOptions("https://cdn.example.com/master.m3u8", master)
        assertEquals(3, options.size)
        assertTrue(options[0].isAuto)
        assertEquals("1080p · 4.5 Mbps", options[1].label)
        assertEquals("https://cdn.example.com/hi/index.m3u8", options[1].downloadUrl)
        assertEquals("360p · 800 kbps", options[2].label)
        // One rendition: Auto only.
        assertEquals(
            1,
            hlsQualityOptions(
                "https://cdn.example.com/master.m3u8",
                "#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nonly.m3u8\n",
            ).size,
        )
    }

    @Test
    fun dashQualityOptionsSkipAudioSets() {
        val mpd = """
            <MPD><Period>
            <AdaptationSet mimeType="video/mp4">
              <Representation id="v1" bandwidth="1000000" width="854" height="480" codecs="avc1"/>
              <Representation id="v2" bandwidth="4000000" width="1920" height="1080" codecs="avc1"/>
            </AdaptationSet>
            <AdaptationSet mimeType="audio/mp4">
              <Representation id="a1" bandwidth="128000" codecs="mp4a"/>
            </AdaptationSet>
            </Period></MPD>
        """.trimIndent()
        val options = dashQualityOptions("https://cdn.example.com/manifest.mpd", mpd)
        assertEquals(3, options.size)
        assertTrue(options[0].isAuto)
        assertEquals(0L, options[0].maxBitrate)
        assertEquals("1080p · 4.0 Mbps", options[1].label)
        assertEquals(4_000_000L, options[1].maxBitrate)
        assertEquals("480p · 1.0 Mbps", options[2].label)
    }

    @Test
    fun filterDashManifestKeepsPickedVideoAndAudio() {
        val mpd = "<MPD><Period>" +
            "<AdaptationSet mimeType=\"video/mp4\">" +
            "<Representation id=\"v1\" bandwidth=\"1000000\"><BaseURL>v1.mp4</BaseURL></Representation>" +
            "<Representation id=\"v2\" bandwidth=\"4000000\"><BaseURL>v2.mp4</BaseURL></Representation>" +
            "</AdaptationSet>" +
            "<AdaptationSet mimeType=\"audio/mp4\">" +
            "<Representation id=\"a1\" bandwidth=\"128000\"><BaseURL>a1.mp4</BaseURL></Representation>" +
            "</AdaptationSet></Period></MPD>"
        val narrowed = filterDashManifest(
            mpd, 1_000_000L, "https://cdn.example.com/vod/manifest.mpd",
        )
        assertTrue(narrowed.contains("v1.mp4"))
        assertFalse(narrowed.contains("v2.mp4"))
        assertTrue(narrowed.contains("a1.mp4"))
        assertTrue(
            narrowed.contains("<BaseURL>https://cdn.example.com/vod/</BaseURL>"),
        )
        // No match: original text, export as offered.
        assertEquals(
            mpd,
            filterDashManifest(mpd, 999L, "https://cdn.example.com/vod/manifest.mpd"),
        )
        assertEquals(
            mpd,
            filterDashManifest(mpd, 0L, "https://cdn.example.com/vod/manifest.mpd"),
        )
    }

    @Test
    fun inventoryDeltaPages() {
        val pages = BROWSER_SETTINGS_INVENTORY.toMap()
        assertEquals(
            BrowserSettingsCategory.THIS_SITE, pages["backgroundPlaybackSite"],
        )
        assertEquals(
            BrowserSettingsCategory.PAGE, pages["backgroundPlaybackSites"],
        )
        assertEquals(
            BrowserSettingsCategory.PRIVACY, pages["siteStorageManager"],
        )
        val ids = BROWSER_SETTINGS_INVENTORY.map { it.first }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun downloadRecordQualityCodecRoundTripAndLegacy() {
        val record = BrowserStore.DownloadRecord(
            id = "q1", url = "https://cdn.example.com/manifest.mpd",
            fileName = "manifest", state = BrowserStore.DownloadState.IN_PROGRESS,
            downloadManagerId = -1L, localSource = null, isPrivate = false,
            createdAtMs = 1L, isMedia = true,
            kind = BrowserStore.DownloadKind.DASH,
            qualityLabel = "720p · 2.5 Mbps", qualityMaxBitrate = 2_500_000L,
        )
        val decoded = BrowserStore.decodeDownloads(
            BrowserStore.encodeDownloads(listOf(record)),
        )
        assertEquals("720p · 2.5 Mbps", decoded[0].qualityLabel)
        assertEquals(2_500_000L, decoded[0].qualityMaxBitrate)
        // A pre-r233 14-field row still decodes, Auto quality.
        val legacy = BrowserStore.encodeDownloads(
            listOf(record.copy(qualityLabel = null, qualityMaxBitrate = 0L)),
        ).split("|").take(14).joinToString("|")
        val legacyDecoded = BrowserStore.decodeDownloads(legacy)
        assertEquals(1, legacyDecoded.size)
        assertNull(legacyDecoded[0].qualityLabel)
        assertEquals(0L, legacyDecoded[0].qualityMaxBitrate)
    }

    @Test
    fun formatBytesKnownOnly() {
        assertNull(formatMediaBytes(null))
        assertNull(formatMediaBytes(0L))
        assertEquals("1.5 MB", formatMediaBytes(1_500_000L))
    }
}
