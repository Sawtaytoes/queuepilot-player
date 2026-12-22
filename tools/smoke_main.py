"""End-to-end emulator smoke entrypoint invoked by tools/smoke.py."""

import json
import time
import urllib.request

import smoke_page


def run(s):
    hardware = s.adb("shell", "getprop", "ro.hardware").decode().strip()
    assert hardware in ("ranchu", "goldfish"), "This test must never target a physical TV"
    s.post("_online")
    s.adb("logcat", "-b", "crash", "-c")
    s.adb("shell", "pm", "clear", s.PACKAGE)
    s.launch()
    s.contains("Your people. Your queues.")
    s.shot("welcome")
    s.click("Explore the demo")
    s.home()
    s.shot("queue-home")
    assert not any(n.get("class") == "android.widget.EditText" for n in s.screen().iter("node"))
    s.adb("shell", "input", "keyevent", "21")
    s.adb("shell", "input", "keyevent", "22")
    before = next(n for n in s.screen().iter("node") if n.get("focused") == "true").get(
        "content-desc", ""
    )
    s.adb("shell", "input", "keyevent", "22")
    after = next(n for n in s.screen().iter("node") if n.get("focused") == "true").get(
        "content-desc", ""
    )
    assert before != after, "D-pad right must move between queue cards"
    s.click("Ready when you are")
    s.contains("Orbit Nine")
    s.click("Episode 9")
    s.click("Mark watched")
    s.back()
    s.contains("Next: Orbit Nine · OVA")
    s.adb("shell", "am", "force-stop", s.PACKAGE)
    s.launch()
    s.contains("Next: Orbit Nine · OVA")
    s.click("Settings")
    s.click("Connect Plex")
    s.contains("ABCD")
    s.shot("plex-link")
    s.back()
    s.post("_claim")
    time.sleep(3)
    s.contains("Settings")  # canceled authorization cannot save an account
    state = s.app_file("shared_prefs/state.xml")
    assert state is None or "fixture-root" not in state
    s.post("_expire_next")
    s.click("Connect Plex")
    s.contains("This code has expired")
    s.click("New code")
    s.contains("ABCD")
    s.post("_claim")
    # No profile choice before Home: sign-in opens the account's own profile, because queues play
    # as the profile each queue names. The picker stays one press away on the rail avatar.
    s.home()
    s.contains("Demo Cinema")
    s.shot("signed-in-own-profile")
    s.click("Switch profile, Ada")
    s.contains("Choose a Plex profile")
    s.shot("profile-picker")
    s.click("Morgan")
    s.enter_pin("1111")
    s.contains("Plex couldn't unlock that profile")
    s.click("Choose profile")
    s.click("Ada")
    s.home()
    s.contains("Demo Cinema")
    s.shot("signed-in-home")
    s.click("Series")
    s.open_library("Series")
    s.contains("Orbit Nine")
    s.shot("library")
    s.click("Orbit Nine")
    smoke_page.wait_card(s, "Season 1")
    s.click("Season 1")
    s.contains("S1 · E9 · The signal")
    s.click("Orbit Nine, S1 · E9 · The signal")
    s.contains("Watch with Ada")
    s.contains("Orbit Nine")
    s.shot("title")
    s.click("Play")
    s.answer_resume("Resume from 0:04")
    time.sleep(3)
    s.adb("shell", "input", "keyevent", "127")
    s.contains("Decoded video: 1280 × 720")
    s.adb("shell", "input", "keyevent", "20")
    time.sleep(0.5)
    s.contains("CAST & X-RAY")
    s.click("Nadia Lane, Captain Mira")
    s.contains("Nadia Lane")
    s.contains("Omar Reed")
    s.cast_photos("Nadia Lane", "Omar Reed")
    s.shot("cast")
    s.click("Close")
    s.back()
    s.back()
    s.back()
    s.contains("Watch with Ada")
    s.back()
    s.contains("The signal")
    s.back()
    smoke_page.wait_card(s, "Season 1")
    s.back()
    s.contains("Orbit Nine")
    s.click("Home")
    s.click("Switch profile, Ada")
    s.click("Grace")
    s.home()
    s.contains("Demo Cinema")
    s.click("Series")
    s.open_library("Series")
    s.contains("Orbit Nine")
    s.post("_cloud_offline")
    s.post("_offline")
    s.click("Home")
    s.click("Switch profile, Grace")
    s.click("Ada")
    s.home()
    s.click("Series")
    s.contains("Saved listing")
    s.open_library("Series")
    s.contains("Saved listing")
    s.contains("Orbit Nine")
    s.shot("cached-library")
    s.post("_online")
    s.click("Home")
    s.click("Switch profile, Ada")
    s.click("Morgan")
    s.enter_pin("2468")
    s.home()
    s.contains("Demo Cinema")
    encrypted = s.app_file("shared_prefs/secrets.xml")
    assert encrypted is None or (
        "ciphertext" in encrypted
        and not any(
            token in encrypted
            for token in ("fixture-root", "fixture-ada", "fixture-grace", "fixture-morgan")
        )
    )
    requests = json.load(urllib.request.urlopen("http://127.0.0.1:9010/_requests"))
    assert any(r["path"] == "/video/sample.mp4" and r["profile"] == "ada" for r in requests)
    assert any(r["profile"] == "grace" for r in requests)
    assert all(r["profile"] != "unknown" for r in requests), (
        "No Plex account token may be sent to a media server"
    )
    # QueuePilot's server skips log lines with this mark, so the app never reads as the Plex app.
    unmarked = [r["path"] for r in requests if not r["isMarked"] and not r.get("isCheck")]
    assert not unmarked, "Every request to a Plex server carries queuepilot-client=tv: " + repr(
        unmarked[:5]
    )
    crashes = s.adb("logcat", "-d", "-b", "crash").decode()
    assert "FATAL EXCEPTION" not in crashes, crashes
    print(
        "PASS: queue-first UI, D-pad navigation, code expiry/cancel, sign-in straight to Home, profile PIN enforcement, server discovery, encrypted tokens, direct playback/cast, back navigation, cached profile/library access, and demo order persistence"
    )
