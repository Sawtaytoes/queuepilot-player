"""Second half of guide_home_smoke.py: people picked, QueuePilot down, bedtimes, and a long last
block."""

import time

import smoke as s
from guide_home_ui import (
    EVERYONE,
    TIME,
    WHO,
    everyone,
    flags,
    focus_is,
    focused,
    fresh_home,
    heads,
    key,
    long_last_block,
    markers_whole,
    notches,
    ruler_whole,
    texts,
    wait,
    wait_text,
    watching,
)


def run():
    # 7. People picked: only their queues, and the control names them.
    s.click("Watching")
    s.choose_people("Ada")
    s.click("Home")
    s.home(30)
    wait(
        lambda: watching() == "Watching, Ada. Change people" and len(heads()) == 4, "Home with Ada"
    )
    time.sleep(2)
    s.shot("guide-home-filtered")
    markers_whole("Home with Ada")
    ruler_whole("Home with Ada")
    s.click("Watching")
    s.choose_people()
    s.click("Home")
    s.home(30)
    wait(lambda: watching() == EVERYONE and len(heads()) == 5, "Home with Everyone again")

    # 8. QueuePilot down: the saved queues and their note; the Watching control still opens Who's
    # watching, and Back returns to Home.
    s.post("_native_offline")
    fresh_home()
    wait_text("Saved queues · reconnect to start playback")
    wait(
        lambda: texts().count("Reconnect to QueuePilot to see what plays next") == 5,
        "five saved rows",
    )
    for _ in range(3):
        if focused() == EVERYONE:
            break
        key(19)
    assert focused() == EVERYONE, focused()
    s.shot("guide-queuepilot-down")
    key(23)
    wait_text(WHO)
    s.back()
    s.home(30)
    s.post("_online")

    # 9. Bedtimes. Ada and Grace share one: one flag names both, and each row's notches name only its
    # own people. The first block ends before it; the movie below runs past Grace's.
    s.post("_guide_bedtimes_shared")
    fresh_home()
    everyone()
    wait(lambda: len(flags()) == 1, "one shared bedtime flag")
    assert flags()[0].endswith(" · Ada and Grace"), flags()
    wait(
        lambda: {"Bedtime, Ada", "Bedtime, Grace", "Bedtime, Ada and Grace"} <= notches(),
        "each row's notches",
    )
    focus_is("the first block", lambda f: f.endswith(". starts now. Movies & Shows"))
    wait(
        lambda: any(t.startswith("Done ") and t.endswith(" before Ada's bedtime") for t in texts()),
        "Done before Ada's bedtime",
    )
    s.shot("guide-bedtime-shared")
    ruler_whole("a shared bedtime")
    key(20)
    focus_is(
        "the movie", lambda f: f.startswith("Glass City.") and f.endswith(". starts now. Movies")
    )
    wait(
        lambda: any(t.startswith("Runs ") and t.endswith(" past Grace's bedtime") for t in texts()),
        "Runs past Grace's bedtime",
    )
    s.shot("guide-bedtime-runs-past")
    print("Bedtime flags:", flags(), "notches:", sorted(notches()), flush=True)
    # Two times: two flags, earliest first. With only Ada picked, Grace's bedtime is not shown.
    s.post("_guide_bedtimes_split")
    fresh_home()
    everyone()
    wait(lambda: len(flags()) == 2, "two bedtime flags")
    assert flags()[0].endswith(" · Ada") and flags()[1].endswith(" · Grace"), flags()
    s.shot("guide-bedtime-two-flags")
    print("Ruler with two bedtimes:", ruler_whole("two bedtimes"), flush=True)
    # Every half hour in view keeps its time: a flag has its own lane above them.
    shown_times = [t for t in ruler_whole("two bedtimes") if TIME.match(t)]
    assert len(shown_times) >= 4, ("A flag hid a time", shown_times)
    # Sideways, the flags and times stay whole at the edges.
    key(22, 5)
    focus_is("the sixth episode", lambda f: f.startswith("Harbor Lights, S2 · E5 · Lights out."))
    wait_text("Stops after 6 episodes")
    time.sleep(1)
    print(
        "Ruler with two bedtimes, sideways:",
        ruler_whole("two bedtimes scrolled sideways"),
        flush=True,
    )
    s.shot("guide-bedtime-scrolled")
    s.back()
    focus_is("the first block after Back", lambda f: f.endswith(". starts now. Movies & Shows"))
    s.click("Watching")
    s.choose_people("Ada")
    s.click("Home")
    s.home(30)
    wait(
        lambda: watching() == "Watching, Ada. Change people" and len(flags()) == 1,
        "Ada's flag alone",
    )
    assert flags()[0].endswith(" · Ada"), flags()
    wait(lambda: notches() == {"Bedtime, Ada"}, "only Ada's notches")
    s.shot("guide-bedtime-ada-only")
    ruler_whole("Ada alone")
    s.post("_online")
    s.click("Watching")
    s.choose_people()
    s.click("Home")
    s.home(30)
    wait(lambda: watching() == EVERYONE, "Everyone watching again")

    # 10. A last block wider than the view: Right brings its marker in whole.
    long_last_block("a long last block")

    # 11. QueuePilot down with no saved copy: Android's cache trim deletes the app's saved lists.
    # Home says so in plain words, keeps the Watching control and Continue watching, and fills in
    # when QueuePilot is back (a resume asks again at once).
    s.post("_native_offline")
    s.adb("shell", "am", "force-stop", s.PACKAGE)
    s.adb("shell", "pm", "trim-caches", "999G")
    s.launch()
    s.home(30)
    UNREACHABLE = "QueuePilot couldn't be reached. Your library is still here, and Watching still changes the people."
    wait_text(UNREACHABLE)
    assert not heads(), ("No queue rows without QueuePilot or a saved copy", heads())
    assert "Saved queues · reconnect to start playback" not in texts()
    focus_is("the Watching control", lambda f: f == EVERYONE or f.startswith("Watching, "))
    wait(lambda: any(t == "Continue watching" for t in texts()), "Continue watching")
    s.shot("guide-queuepilot-down-no-saved-copy")
    s.post("_online")
    s.adb("shell", "input", "keyevent", "3")
    s.wait_backgrounded()
    s.launch()
    s.home(30)
    wait(lambda: len(heads()) == 5, "the rows once QueuePilot is back")
    assert UNREACHABLE not in texts()

    assert "FATAL EXCEPTION" not in s.adb("logcat", "-d", "-b", "crash").decode()
    print(
        "PASS: the guide asks for rows three at a time with the device and proof and fills them in as they answer, lists every queue with its blocks and end marker, draws every marker whole and keeps an ended row's marker at the left edge, reaches the Watching control and the rail, scrolls every row together, moves by time, starts from a chosen block and returns to it, opens a Rules queue at a chosen film, returns to a Continue watching card and leaves it Left for the rail, shows empty and failed rows in plain words, moves focus off a row that empties, filters by people, keeps the Watching control with QueuePilot down with and without a saved copy, brings a long last block's marker in with Right, shows each bedtime only for the people being watched for, and keeps every ruler label and flag whole and apart",
        flush=True,
    )
