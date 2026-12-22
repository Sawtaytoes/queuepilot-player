# QueuePilot Test environment

One Android TV emulator, reachable from a browser, that people and automated tests share.
A person opens the page to start it, drives it with an on-screen remote or the keyboard,
and stays signed in between sessions. An automated test borrows the same emulator: it
takes a lock, the page shows that a test is running and blocks input, and the person's
session is restored exactly when the test finishes.

The image builds on the player toolchain image from `tools/Dockerfile` (Google Android
SDK, emulator, Android TV API 30 x86 system image).

```sh
docker build -t queuepilot-player-build:0.1 tools
docker build -t queuepilot-test test-environment
```

## How it works

| Part | Role |
| --- | --- |
| `supervisor.py` | Always running. Serves the page, starts and stops the emulator, carries input, stops after an idle period, coordinates automated tests. About 30 MB when the emulator is stopped. Its parts: `emulator.py` (the processes), `guest_setup.py` (the virtual device and the app), `owner_session.py` (save and restore around a test), `remote_input.py` (buttons and text). |
| Xvfb + the emulator window | The emulator draws its normal window, 1:1 at 1920 x 1080, into a virtual X display. |
| x11vnc | Reads that display. Loopback only, view-only: it accepts no input. |
| noVNC | Draws the display in the browser. The supervisor carries its WebSocket, so websockify is not used. |
| `queuepilot-test` | The command-line tool for tests and branch builds, run inside the container. |

The supervisor has no Docker socket and no host access. It controls only its own child
processes. Opening the page sends a start request; requesting the HTML alone, as a link
checker does, starts nothing. After `QPT_IDLE_MINUTES` without remote input (30 by default)
and with no automated test running, the emulator stops. The page warns five minutes before.

### Remote input

D-pad, OK, Home and the typed keys travel as X key events into the emulator window, which
forwards them to the guest keyboard. Back is the emulator's Ctrl+Backspace shortcut and Menu
is Ctrl+M. Play/Pause, Rewind and Fast-forward use `input keyevent` on a persistent ADB shell.
Text uses `input text`, which handles punctuation the window does not translate.
`sendevent` is refused to the shell user on this system image, and the emulator console's
`event send` does not reach it.

| Keyboard | Remote |
| --- | --- |
| Arrow keys | D-pad |
| Enter | OK |
| Esc or Backspace | Back |
| H or Home | Home |
| Space or K | Play/Pause |
| `,` and `.` | Rewind and Fast-forward |
| M | Menu |

The text box on the remote types into the field that has focus in Android.

### Persistence

The AVD lives in the state directory and is not wiped. Sign-in, profiles and settings
survive a stop, a start and a container restart. Each start is a cold boot
(`-no-snapshot`); booting the stored AVD takes about 30 seconds on KVM.

On every start the supervisor installs the newest `queuepilot-lab-<version>.apk` from
the artifacts directory when it differs from the installed APK. It installs over the
existing app (`install -r -d`), which keeps the app's data, and it never uninstalls.

## Automated tests

Tests use `queuepilot-test run`. It is the only supported path, and it never overlaps
another run:

1. It takes the lock file `/state/test.lock` in arrival order. A second run waits, 30
   minutes by default, with a ticket in `/state/queue`, and only the oldest live ticket may
   take the lock (`turnqueue.py`). A waiter that is killed loses its place at the next
   check. `queuepilot-test status` lists the queued runs.
2. The supervisor starts the emulator if needed and saves an emulator snapshot of the
   shared session. The page shows the automated-test banner and refuses input.
3. It installs the test APK, starts `tools/fixture_server.py` from the given checkout,
   and runs the command. The command starts only after the fixture server answers and the
   emulator can open `10.0.2.2:9010`. If it can't within a minute, the run ends with "this is
   the environment, not the build" and the emulator's network, instead of failing every check.
4. Whatever the result, the supervisor loads the snapshot and deletes it, then reinstalls
   the release APK if it differs. If the test had to start the emulator, it stops it again.

A snapshot restores the whole guest, including the Android Keystore entries that
`pm clear` deletes. Copying the app's data directory cannot restore those keys, so a
data backup would sign the person out.

A stop (SIGTERM, SIGHUP, or Ctrl-C) while a run waits removes it from the queue. Once the run
has the lock, a stop ends the test command and every process in its process group (SIGTERM,
then SIGKILL after 10 seconds), and only then restores the session and releases the lock.
A process that leaves the group with `setsid`, such as the shared adb server, is not
followed.

If the test process dies, the kernel releases the lock and the supervisor restores the
session on its own. If the container stops during a test, the next start boots from the
saved snapshot.

If the emulator itself exits during a test (for example, the kernel's out-of-memory
killer), the end of the run boots it again from the saved snapshot instead of failing,
so the person's session comes back and the environment keeps running. A test that had to
start the emulator leaves it stopped, and the next start restores the session. When ADB
keeps a restored emulator `offline`, the supervisor runs `adb reconnect offline` until it
reports `device`.

A saved session can be unrestorable: on 2026-12-13 the guest in one never answered ADB,
on the in-place load and on every boot from it, and the environment stayed in "Start
failed". Now an in-place load that does not attach to ADB stops the emulator and boots
from the saved session, like an emulator that exited. A boot from the saved session that
does not attach to ADB within 2 minutes moves the snapshot's folder and its
`test-session.json` to `/state/kept-snapshots/<name>-<time>/` and boots fresh. The folder
holds the snapshot's memory and device state. Its disk state stays inside the AVD's
`*.qcow2` images (`qemu-img snapshot -U -l`) until the next test saves a session over it.
Each kept folder takes about 1 GB; delete old ones by hand.

```sh
queuepilot-test run --source /source/.worktrees/my-branch --label "my-branch smoke" -- \
  python3 -u /source/.worktrees/my-branch/tools/smoke.py
```

`--source` defaults the APK to that checkout's `android/app/build/outputs/apk/debug/app-debug.apk`;
`--apk` overrides it. The command receives `QUEUEPILOT_TEST_SOURCE` and `FIXTURE_ROOT`.
The guest reaches the fixture server at the emulator's standard `10.0.2.2` alias.

## Branch builds for people

```sh
queuepilot-test install /source/.worktrees/my-branch/android/app/build/outputs/apk/debug/app-debug.apk --label "my-branch"
queuepilot-test install --release
```

`install` copies the APK into the state directory, installs it over the app and keeps it
on later starts. The page labels it as a test build. A build signed with a different key
is refused instead of uninstalling the signed-in app. `--release` returns to the newest
release.

## Other commands

```sh
queuepilot-test status
queuepilot-test start
queuepilot-test stop
queuepilot-test idle 5    # change the idle stop until the container restarts
```

## Container settings

| Mount | Purpose |
| --- | --- |
| `/state` (read-write) | AVD, Android home, logs, lock and pinned build. |
| `/fixtures` (read-write) | Generated fixtures; the checks write screenshots here. |
| `/artifacts` (read-only) | Release APKs named `queuepilot-lab-<version>.apk`. |
| `/source` (read-only) | The player checkout; worktrees appear beneath it. |

Give the container `/dev/kvm`, six CPUs and a 12 GiB memory limit (see [Memory](#memory)).
 Publish only port 8080. ADB, the
emulator console and VNC listen on loopback inside the container.

| Variable | Default | Meaning |
| --- | --- | --- |
| `QPT_IDLE_MINUTES` | `30` | Minutes without input before the emulator stops. |
| `QPT_AUTHZ_URL` | empty | A forward-auth endpoint (`/api/authz/auth-request` style). When set, every request must carry a session that it accepts, so the published port is not an unauthenticated side door. |
| `QPT_PUBLIC_URL` | empty | The public origin sent to that endpoint as `X-Original-URL`. |
| `QPT_EMULATOR_MEMORY`, `QPT_EMULATOR_CORES` | `4096`, `4` | Guest RAM in MiB and vCPUs. |
| `QPT_EMULATOR_GPU` | `swangle` | The emulator's `-gpu` mode. See [Memory](#memory). |

## Memory

The emulator renders in software on the host, so the guest's surfaces and textures are
host memory inside the emulator process, in addition to the guest's RAM. That memory
grows while the checks open screens, play video and restart the app, and a snapshot load
releases it. Measured through the same three checks (`smoke`, `native_smoke`,
`panels_smoke`) from a fresh boot, the emulator's memory outside guest RAM:

| `-gpu` | At the start | Highest |
| --- | --- | --- |
| `swiftshader_indirect` (the old default) | 0.8 GiB | 2.4 GiB |
| `swiftshader` | 0.7 GiB | 2.2 GiB |
| `swangle` (default) | 0.4 GiB | 1.3 GiB |

The emulator allocates with tcmalloc, which keeps freed memory by default. The supervisor
starts it with `TCMALLOC_AGGRESSIVE_DECOMMIT=true`, so the memory a snapshot load releases
goes back to the system: after a test the emulator returns to about its starting size
instead of keeping its highest. Turning off transparent huge pages for the emulator
changed nothing.

The growth during a run is inherent to software rendering: about 0.1 GiB for each minute
of checks with `swangle`, and the guest's RAM fills toward its 4 GiB as well. The whole
`tools/tv-checks.sh` suite (about 30 minutes) peaked at 7.7 GiB and 8.1 GiB for the
container in two runs (the second, from `c3129ed`, passed every check). With
`swiftshader_indirect` the same suite was killed at the old 10 GiB limit. The 12 GiB
limit leaves about 4 GiB for the suite to grow; a longer suite needs a larger limit, or a
snapshot load between its checks.

## Limits

- Audio is not streamed to the browser yet; the emulator runs with `-no-audio`.
- The 4K experiment in [testing](../docs/testing.md) needs a different boot and is not
  available in the shared environment.
- Each automated test writes a snapshot of the guest's memory to the state directory and
  deletes it afterward.
