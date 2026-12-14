package dev.queuepilot.player

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamFactsTest {
    @Test
    fun formatsVideoDolbyVisionAndHdr10() {
        val dv = StreamFacts.VideoInfo(
            width = 3840,
            height = 2160,
            mimeType = "video/dolby-vision",
            codecs = "dvhe.07.06",
            colorTransfer = StreamFacts.TRANSFER_ST2084,
            frameRate = 23.976f,
            averageBitrate = 62_400_000,
            peakBitrate = -1
        )
        assertEquals("4K · HEVC · Dolby Vision · 23.976", StreamFacts.videoLabel(dv, null, true))
        assertEquals("4K · HEVC · Dolby Vision", StreamFacts.videoLabel(dv, null, false))

        val hdr10 = dv.copy(mimeType = "video/hevc", codecs = "hvc1", frameRate = 24f)
        assertEquals("4K · HEVC · HDR10 · 24", StreamFacts.videoLabel(hdr10, null, true))

        val dvAvc = dv.copy(codecs = "dvav.09.06")
        assertEquals("4K · AVC · Dolby Vision", StreamFacts.videoLabel(dvAvc, null, false))
    }

    @Test
    fun formatsAudioWithoutClaimingPassthrough() {
        val trueHd = StreamFacts.AudioInfo(
            mimeType = "audio/true-hd",
            codecs = "",
            channelCount = 8,
            language = "eng",
            label = "",
            averageBitrate = 4_120_000,
            peakBitrate = -1
        )
        val plexTrueHd = PlexTracks.Stream(
            1, PlexTracks.AUDIO, 1, "eng", "TrueHD 7.1 Atmos", "truehd",
            true, true, false, "", 0.0, 4120, 8, "English (TRUEHD 7.1 Atmos)", "English"
        )
        assertEquals("TrueHD 7.1 Atmos · EN", StreamFacts.audioLabel(trueHd, plexTrueHd))

        val eac3 = trueHd.copy(mimeType = "audio/eac3", channelCount = 6, language = "jpn")
        assertEquals("EAC3 5.1 · JA", StreamFacts.audioLabel(eac3, null))

        val dtsHd = trueHd.copy(mimeType = "audio/vnd.dts.hd", channelCount = 6, language = "eng")
        assertEquals("DTS-HD 5.1 · EN", StreamFacts.audioLabel(dtsHd, null))
        val plexDtsGermanHra = PlexTracks.Stream(
            2, PlexTracks.AUDIO, 2, "deu", "German (DTS-HD 5.1)", "dca",
            false, false, false, "", 0.0, 2046, 6, "German (DTS-HD 5.1)", "German"
        )
        assertEquals(
            "DTS-HD 5.1 · DE",
            StreamFacts.audioLabel(dtsHd.copy(language = "deu"), plexDtsGermanHra)
        )
        val plexDtsMa = PlexTracks.Stream(
            2, PlexTracks.AUDIO, 2, "eng", "DTS-HD MA 5.1", "dca",
            false, false, false, "", 0.0, 3200, 6, "English (DTS-HD MA 5.1)", "English"
        )
        assertEquals("DTS-HD MA 5.1 · EN", StreamFacts.audioLabel(dtsHd, plexDtsMa))
        val plexDtsMasterAudio = PlexTracks.Stream(
            2, PlexTracks.AUDIO, 2, "eng", "DTS-HD Master Audio 5.1", "dca",
            false, false, false, "", 0.0, 3200, 6, "English (DTS-HD Master Audio 5.1)", "English"
        )
        assertEquals("DTS-HD MA 5.1 · EN", StreamFacts.audioLabel(dtsHd, plexDtsMasterAudio))
    }

    @Test
    fun formatsSubtitlesAndRatesWithStrictPrecedence() {
        val ass = StreamFacts.SubtitleInfo(
            isOff = false,
            language = "en",
            label = "",
            mimeType = "text/x-ssa",
            isForced = false
        )
        assertEquals("English · ASS", StreamFacts.subtitleLabel(ass, null))
        assertEquals("Off", StreamFacts.subtitleLabel(ass.copy(isOff = true), null))

        assertEquals("62.4 Mb/s", StreamFacts.formatRate(62_400_000L))
        assertEquals("4.12 Mb/s", StreamFacts.formatRate(4_120_000L))
        assertEquals("640 kb/s", StreamFacts.formatRate(640_000L))
        assertEquals("", StreamFacts.formatRate(-1L))

        // Measured average wins only once >= 10 samples exist.
        assertEquals(
            50_000_000L,
            StreamFacts.resolveTrackBps(50_000_000L, 10, 40_000L, 30_000_000, 35_000_000)
        )
        assertEquals(
            40_000_000L,
            StreamFacts.resolveTrackBps(50_000_000L, 9, 40_000L, 30_000_000, 35_000_000)
        )
        assertEquals(
            30_000_000L,
            StreamFacts.resolveTrackBps(-1L, 0, 0L, 30_000_000, 35_000_000)
        )
        assertEquals(
            35_000_000L,
            StreamFacts.resolveTrackBps(-1L, 0, 0L, -1, 35_000_000)
        )
        assertEquals(
            -1L,
            StreamFacts.resolveTrackBps(-1L, 0, 0L, -1, -1)
        )
    }
}
