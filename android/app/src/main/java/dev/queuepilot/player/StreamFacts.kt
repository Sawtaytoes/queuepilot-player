package dev.queuepilot.player

import java.util.Locale

/**
 * Pure formatting of video, audio, and subtitle chip labels and bitrates from Media3 [Format]
 * fields and Plex stream metadata. Describes the source streams only and never claims passthrough
 * or tone-mapping quality.
 */
internal object StreamFacts {
    data class VideoInfo(
        val width: Int,
        val height: Int,
        val mimeType: String,
        val codecs: String,
        val colorTransfer: Int,
        val frameRate: Float,
        val averageBitrate: Int,
        val peakBitrate: Int
    )

    data class AudioInfo(
        val mimeType: String,
        val codecs: String,
        val channelCount: Int,
        val language: String,
        val label: String,
        val averageBitrate: Int,
        val peakBitrate: Int
    )

    data class SubtitleInfo(
        val isOff: Boolean,
        val language: String,
        val label: String,
        val mimeType: String,
        val isForced: Boolean
    )

    /** ColorTransfer constants matching androidx.media3.common.C without requiring Android runtime. */
    const val TRANSFER_ST2084 = 6
    const val TRANSFER_HLG = 7

    fun videoLabel(
        info: VideoInfo?,
        plex: PlexTracks.Stream?,
        isFrameRateMatched: Boolean
    ): String {
        val parts = ArrayList<String>(4)
        val res = resolution(info?.width ?: 0, info?.height ?: 0)
        if (res.isNotEmpty()) parts.add(res)
        val codec =
            videoCodec(info?.mimeType.orEmpty(), info?.codecs.orEmpty(), plex?.codec.orEmpty())
        if (codec.isNotEmpty()) parts.add(codec)
        val hdr =
            hdrRange(
                info?.mimeType.orEmpty(),
                info?.colorTransfer ?: -1,
                plex?.displayTitle.orEmpty()
            )
        if (hdr.isNotEmpty()) parts.add(hdr)
        val fps =
            when {
                info != null && info.frameRate > 0f -> info.frameRate.toDouble()
                plex != null && plex.frameRate() > 0.0 -> plex.frameRate()
                else -> 0.0
            }
        if (isFrameRateMatched && fps > 0.0) parts.add(formatFps(fps))
        if (parts.isNotEmpty()) return parts.joinToString(" · ")
        val fallback = plex?.extendedDisplayTitle()?.ifBlank { plex.displayTitle() }.orEmpty()
        return fallback.ifBlank { "Video" }
    }

    fun audioLabel(info: AudioInfo?, plex: PlexTracks.Stream?): String {
        val codec =
            audioCodec(
                info?.mimeType.orEmpty(),
                info?.codecs.orEmpty(),
                plex?.codec.orEmpty(),
                plex?.extendedDisplayTitle().orEmpty()
            )
        val channels = channelsLabel(
            if ((info?.channelCount ?: 0) > 0) info!!.channelCount else (plex?.channels() ?: 0)
        )
        val isAtmos =
            isAtmos(
                info?.mimeType.orEmpty(),
                info?.codecs.orEmpty(),
                plex?.extendedDisplayTitle().orEmpty(),
                plex?.title().orEmpty()
            )
        val lang = shortLanguage(
            info?.language?.ifBlank { null } ?: plex?.language().orEmpty()
        )
        val core = buildList {
            if (codec.isNotEmpty()) add(codec)
            if (channels.isNotEmpty()) add(channels)
            if (isAtmos && !codec.contains("Atmos")) add("Atmos")
        }.joinToString(" ")
        if (core.isNotEmpty()) {
            return if (lang.isNotEmpty()) "$core · $lang" else core
        }
        val fallback = plex?.extendedDisplayTitle()?.ifBlank { plex.displayTitle() }.orEmpty()
        if (fallback.isNotEmpty()) return fallback
        return info?.label?.ifBlank { "Audio" } ?: "Audio"
    }

    fun subtitleLabel(info: SubtitleInfo?, plex: PlexTracks.Stream?): String {
        if (info == null || info.isOff) return "Off"
        val lang = displayLanguage(info.language.ifBlank { plex?.language().orEmpty() })
        val format = subtitleCodec(info.mimeType, plex?.codec.orEmpty())
        val parts = buildList {
            if (lang.isNotEmpty()) {
                add(lang)
            } else if (info.label.isNotBlank()) {
                add(info.label)
            }
            if (format.isNotEmpty()) add(format)
            if (info.isForced || plex?.isForced() == true) add("Forced")
        }
        return if (parts.isNotEmpty()) parts.joinToString(" · ") else "Subtitles"
    }

    /**
     * Resolves a single track's bitrate in bits/sec using strict non-invented precedence:
     * 1. Measured average (when >= [minMeasuredSamples] seconds sampled)
     * 2. Plex Stream@bitrate (kbps * 1000)
     * 3. Media3 Format.averageBitrate, then Format.peakBitrate
     * 4. -1 (unknown)
     */
    fun resolveTrackBps(
        measuredAverageBps: Long,
        measuredSamples: Int,
        plexBitrateKbps: Long,
        formatAverageBitrate: Int,
        formatPeakBitrate: Int,
        minMeasuredSamples: Int = 10
    ): Long {
        if (measuredSamples >= minMeasuredSamples &&
            measuredAverageBps > 0L
        ) {
            return measuredAverageBps
        }
        if (plexBitrateKbps > 0L) return plexBitrateKbps * 1000L
        if (formatAverageBitrate > 0) return formatAverageBitrate.toLong()
        if (formatPeakBitrate > 0) return formatPeakBitrate.toLong()
        return -1L
    }

    /**
     * Resolves total stream bitrate in bits/sec: video + audio when known, else Plex Media@bitrate.
     */
    fun resolveTotalBps(videoBps: Long, audioBps: Long, plexTotalKbps: Long): Long {
        if (videoBps > 0L && audioBps > 0L) return videoBps + audioBps
        if (plexTotalKbps > 0L) return plexTotalKbps * 1000L
        if (videoBps > 0L) return videoBps
        if (audioBps > 0L) return audioBps
        return -1L
    }

    /** Formats a bitrate as "62.4 Mb/s", "4.12 Mb/s", or "640 kb/s"; empty when unknown. */
    fun formatRate(bitsPerSecond: Long): String {
        if (bitsPerSecond <= 0L) return ""
        val mbps = bitsPerSecond / 1_000_000.0
        return when {
            mbps >= 10.0 -> String.format(Locale.ROOT, "%.1f Mb/s", mbps)
            mbps >= 1.0 -> String.format(Locale.ROOT, "%.2f Mb/s", mbps)
            else -> String.format(Locale.ROOT, "%d kb/s", Math.round(bitsPerSecond / 1000.0))
        }
    }

    fun resolution(width: Int, height: Int): String = when {
        height >= 2000 || width >= 3600 -> "4K"
        height >= 1400 -> "1440p"
        height >= 1000 || width >= 1800 -> "1080p"
        height >= 700 || width >= 1200 -> "720p"
        height >= 460 -> "480p"
        height > 0 -> "${height}p"
        else -> ""
    }

    fun videoCodec(mime: String, codecs: String, plexCodec: String): String {
        val m = mime.lowercase(Locale.ROOT)
        val c = codecs.lowercase(Locale.ROOT)
        val p = plexCodec.lowercase(Locale.ROOT)
        return when {
            m == "video/hevc" || c.startsWith("hev1") || c.startsWith("hvc1") || p == "hevc" ||
                p == "h265" -> "HEVC"

            m == "video/dolby-vision" -> when {
                c.startsWith("dvhe") || c.startsWith("dvh1") || p == "hevc" -> "HEVC"
                c.startsWith("dvav") || c.startsWith("dva1") || p == "h264" || p == "avc" -> "AVC"
                c.startsWith("dav1") || p == "av1" -> "AV1"
                else -> "HEVC"
            }

            m == "video/av01" || c.startsWith("av01") || p == "av1" -> "AV1"

            m == "video/avc" || c.startsWith("avc1") || p == "h264" || p == "avc" -> "AVC"

            m == "video/x-vnd.on2.vp9" || p == "vp9" -> "VP9"

            m == "video/mpeg2" || p == "mpeg2video" -> "MPEG-2"

            p.isNotEmpty() -> p.uppercase(Locale.ROOT)

            else -> ""
        }
    }

    fun hdrRange(mime: String, colorTransfer: Int, plexDisplay: String): String {
        val m = mime.lowercase(Locale.ROOT)
        val d = plexDisplay.lowercase(Locale.ROOT)
        return when {
            m == "video/dolby-vision" || d.contains(
                "dovi"
            ) || d.contains("dolby vision") -> "Dolby Vision"

            colorTransfer == TRANSFER_ST2084 || d.contains("hdr10") -> "HDR10"

            colorTransfer == TRANSFER_HLG || d.contains("hlg") -> "HLG"

            else -> ""
        }
    }

    fun audioCodec(mime: String, codecs: String, plexCodec: String, extended: String): String {
        val m = mime.lowercase(Locale.ROOT)
        val c = codecs.lowercase(Locale.ROOT)
        val p = plexCodec.lowercase(Locale.ROOT)
        val e = extended.lowercase(Locale.ROOT)
        return when {
            m == "audio/true-hd" || p == "truehd" -> "TrueHD"
            m == "audio/eac3-joc" || (m == "audio/eac3" && e.contains("atmos")) -> "EAC3"
            m == "audio/eac3" || p == "eac3" -> "EAC3"
            m == "audio/ac3" || p == "ac3" -> "AC3"
            e.contains("dts-hd ma") || (m == "audio/vnd.dts.hd" && e.contains("ma")) -> "DTS-HD MA"
            m == "audio/vnd.dts.hd" || e.contains("dts-hd") -> "DTS-HD"
            m == "audio/vnd.dts.uhd" || e.contains("dts:x") -> "DTS:X"
            m == "audio/vnd.dts" || p == "dts" || p == "dca" -> "DTS"
            m == "audio/flac" || p == "flac" -> "FLAC"
            m == "audio/opus" || p == "opus" -> "Opus"
            m == "audio/mp4a-latm" || c.startsWith("mp4a") || p == "aac" -> "AAC"
            m == "audio/mpeg" || p == "mp3" -> "MP3"
            m == "audio/raw" || p.startsWith("pcm") -> "PCM"
            p.isNotEmpty() -> p.uppercase(Locale.ROOT)
            else -> ""
        }
    }

    private fun isAtmos(mime: String, codecs: String, extended: String, title: String): Boolean {
        val m = mime.lowercase(Locale.ROOT)
        val c = codecs.lowercase(Locale.ROOT)
        return m == "audio/eac3-joc" ||
            c.contains("ec+3") ||
            extended.contains("atmos", ignoreCase = true) ||
            title.contains("atmos", ignoreCase = true)
    }

    fun channelsLabel(channels: Int): String = when (channels) {
        8 -> "7.1"
        6 -> "5.1"
        3 -> "2.1"
        2 -> "2.0"
        1 -> "1.0"
        else -> if (channels > 0) "${channels}ch" else ""
    }

    fun subtitleCodec(mime: String, plexCodec: String): String {
        val m = mime.lowercase(Locale.ROOT)
        val p = plexCodec.lowercase(Locale.ROOT)
        return when {
            m == "text/x-ssa" || p == "ass" || p == "ssa" -> "ASS"
            m == "application/x-subrip" || p == "srt" || p == "subrip" -> "SRT"
            m == "text/vtt" || p == "vtt" || p == "webvtt" -> "VTT"
            m == "application/pgs" || p == "pgs" || p == "hdmv_pgs_subtitle" -> "PGS"
            m == "application/vobsub" || p == "vobsub" -> "VobSub"
            p.isNotEmpty() -> p.uppercase(Locale.ROOT)
            else -> ""
        }
    }

    private fun shortLanguage(raw: String): String {
        val norm = PlexTracks.normalize(raw)
        if (norm.isEmpty() || norm == "und") return ""
        return norm.uppercase(Locale.ROOT)
    }

    private fun displayLanguage(raw: String): String {
        val norm = PlexTracks.normalize(raw)
        if (norm.isEmpty() || norm == "und") return ""
        return Locale(norm).getDisplayLanguage(Locale.ENGLISH).ifBlank {
            norm.uppercase(Locale.ROOT)
        }
    }

    private fun formatFps(fps: Double): String {
        val rounded = Math.round(fps)
        return if (Math.abs(fps - rounded) < 0.01) {
            rounded.toString()
        } else {
            String.format(Locale.ROOT, "%.3f", fps)
        }
    }
}
