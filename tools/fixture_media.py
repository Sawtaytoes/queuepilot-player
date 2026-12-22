"""The fixture server's playback facts: streams, chapters, markers, seek thumbnails, and each
profile's plex.tv language settings. Invented data.
"""

import fixture_state as state

# The account's plex.tv language settings: English audio when available, English subtitles
# whenever the audio is in another language.
ACCOUNT_PROFILE = {
    "autoSelectAudio": True,
    "defaultAudioLanguage": "en",
    "defaultSubtitleLanguage": "en",
    "autoSelectSubtitle": 1,
}
# Each queue profile's plex.tv language settings, as the QueuePilot server sends them with a plan.
# Grace's audio language is Japanese, so Japanese audio needs only her forced English subtitles.
PROFILE_LANGUAGES = {
    "Ada": ACCOUNT_PROFILE,
    "Grace": {
        "autoSelectAudio": True,
        "defaultAudioLanguage": "ja",
        "defaultSubtitleLanguage": "en",
        "autoSelectSubtitle": 1,
    },
}
STREAM_CHOICES = {
    "selected": {"audio": 9002, "subtitle": 9004},
    "external": {"audio": 9001, "subtitle": 9005},
    "account": {},
}
EXTERNAL_SRT = "1\n00:00:00,000 --> 00:00:29,000\nSidecar line\n"
# Chapters for the 30-second clip, each with a chapter image.
CHAPTERS = "".join(
    f'<Chapter id="{80 + i}" index="{i + 1}" tag="{tag}" startTimeOffset="{start}" endTimeOffset="{end}" thumb="/library/media/1102/chapterImages/{i + 1}"/>'
    for i, (tag, start, end) in enumerate(
        [("Opening", 0, 10000), ("The relay", 10000, 20000), ("Closing", 20000, 30000)]
    )
)
CONVERSION = "/video/:/transcode/universal"


def plex_media():
    """The episode's Media element: plain for sample.mp4, with Plex streams for tracks.mkv, a WMV
    file's facts for unplayable.wmv, and TrueHD audio for unsupported-audio.mkv."""
    if state.video_fixture == "unsupported-audio.mkv":
        return '<Media container="mkv" videoCodec="h264" audioCodec="truehd"><Part id="1102" container="mkv" key="/video/sample.mp4"/></Media>'
    if state.video_fixture == "dolby-vision-7.mkv":
        return '<Media container="mkv" videoCodec="hevc" audioCodec="aac"><Part id="1102" container="mkv" key="/video/sample.mp4"/></Media>'
    if state.video_fixture == "unplayable.wmv":
        return '<Media container="asf" videoCodec="wmv2" audioCodec="wmav2"><Part id="1102" container="asf" key="/video/sample.mp4"/></Media>'
    if not state.plex_tracks:
        return '<Media><Part id="1102" indexes="sd" key="/video/sample.mp4"/></Media>'

    def sel(kind, ident):
        return ' selected="1"' if state.stream_choice.get(kind) == ident else ""

    streams = (
        '<Stream id="9000" streamType="1" index="0" codec="h264" frameRate="30.000"/>'
        f'<Stream id="9001" streamType="2" index="1" codec="aac" languageCode="jpn" title="Original stereo" default="1"{sel("audio", 9001)}/>'
        f'<Stream id="9002" streamType="2" index="2" codec="aac" languageCode="jpn" title="Commentary"{sel("audio", 9002)}/>'
        f'<Stream id="9003" streamType="3" index="3" codec="srt" languageCode="eng" title="Full subtitles"{sel("subtitle", 9003)}/>'
        f'<Stream id="9004" streamType="3" index="4" codec="srt" languageCode="eng" title="Signs and songs" forced="1"{sel("subtitle", 9004)}/>'
    )
    if state.plex_tracks == "external":
        streams += f'<Stream id="9005" streamType="3" codec="srt" languageCode="eng" title="Sidecar" key="/library/streams/9005"{sel("subtitle", 9005)}/>'
    return f'<Media container="mkv" videoCodec="h264" audioCodec="aac"><Part id="1102" indexes="sd" container="mkv" key="/video/sample.mp4">{streams}</Part></Media>'


# Seek thumbnails for the 30-second clip: a Roku BIF with a frame every five seconds. Each
# frame is a different fixture JPEG, so the preview shows which frame was chosen.
def bif():
    import struct

    names = ["low", "nadia", "omar", "ada", "grace", "low", "nadia"]
    frames = [(state.ROOT / (n + ".jpg")).read_bytes() for n in names]
    header = (
        bytes([0x89, 0x42, 0x49, 0x46, 0x0D, 0x0A, 0x1A, 0x0A])
        + struct.pack("<III", 0, len(frames), 5000)
        + bytes(44)
    )
    offset = 64 + (len(frames) + 1) * 8
    index = b""
    for i, frame in enumerate(frames):
        index += struct.pack("<II", i, offset)
        offset += len(frame)
    index += struct.pack("<II", 0xFFFFFFFF, offset)
    return header + index + b"".join(frames)


# Intro, mid-credits and final credits for the 30-second clip, in Plex's millisecond offsets.
MARKERS = '<Marker type="intro" startTimeOffset="6000" endTimeOffset="14000"/><Marker type="credits" startTimeOffset="18000" endTimeOffset="21000"/><Marker type="credits" final="1" startTimeOffset="25000" endTimeOffset="30000"/>'
# Reserved example domain: the guest has no route to it, so only the server transcoder can serve it.
EXTERNAL_PORTRAIT = "https://images.example.com/portraits/omar.jpg"
