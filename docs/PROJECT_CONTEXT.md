# KaiAutoFade — Project Context & Development Handoff

Last updated: 2026-12-16  
Repository: https://github.com/wichan5989/KaiAutoFade  
Default branch: `main`

> This file is the durable project memory. Read it before every development session, including sessions started in a different ChatGPT chat or on another machine. Update it in the same change whenever behavior, feature status, architecture, or validation status changes.

## 1. Non-negotiable development rules

1. **Do not remove or regress existing functionality.** Existing features are part of the product, not disposable prototypes.
2. Prefer additive changes and small, isolated patches. Avoid broad rewrites, replacement screens, mass refactors, or simplifying code that may support a working feature.
3. Before editing, inspect the current implementation and identify every caller, state owner, persistence path, timer, service, receiver, OSC route, and UI entry point affected.
4. Preserve existing UI controls and behavior when adding controls. Do not silently relocate, rename, hide, or repurpose controls.
5. Preserve app identity and signing continuity:
   - applicationId: `com.kaisoundgood.autofade`
   - Do not change package/application ID.
   - Do not generate a new signing key or replace the existing persistent signing key.
   - Preserve monotonic CI version-code behavior.
6. Do not change M32 write behavior or automatic sequences without explicit user approval. Readback/verification guards and safety checks must remain.
7. Do not infer hardware validation from a successful CI build. Mark source implementation, CI validation, and real-device/M32 validation separately.
8. After every change: build, inspect logs, report exactly what changed, and update this document. If build or validation fails, report the failure rather than claiming success.
9. Never delete caches, secrets, signing material, or workflows as a shortcut to solve a build issue.
10. Keep Thai-facing UI and landscape usability intact where already implemented.

## 2. Project purpose

KaiAutoFade is an Android application for live sound operation with a Midas M32-family mixer. It combines:
- Live M32 network/OSC monitoring and control.
- RTA with GEQ/PEQ tools and feedback assistance.
- Scheduled fade/show/timer workflows with safeguards.
- Offline local music playback and scheduled playback.
- Operational status, diagnostics, and event reporting.

## 3. Confirmed repository/build baseline

Verified from repository files and GitHub Actions metadata on 2026-12-16:
- Repository is public: `wichan5989/KaiAutoFade`.
- Default branch: `main`; only branch returned by branch search.
- Gradle root project: `KaiAutoFade`; module: `:app`.
- Android namespace and applicationId: `com.kaisoundgood.autofade`.
- compileSdk 35; minSdk 28; targetSdk 35.
- Java/Kotlin toolchain: Java 17.
- Compose enabled; dependencies include Activity Compose and Material 3.
- Gradle versionName: `1.3.1`; versionCode uses `kaiVersionCode` Gradle property with fallback 16.
- Latest commit found: `53634e771748ca686a52d43c389a5aab1861ac51` — “Render GEQ feedback markers above dark fader rails and RTA, below fader handles” (2026-12-01).
- Referenced Actions run: [46678661974](https://github.com/wichan5989/KaiAutoFade/actions/runs/46678661974).
  - Build job conclusion: **success**.
  - Checkout, Java setup, Gradle setup, persistent signing-key restore, APK build, and artifact upload steps all completed successfully.
  - Artifact: `KaiAutoFade-debug`, 8,137,064 bytes; created 2026-12-01; GitHub reported it unexpired at inspection time.
- CI success confirms APK compilation and artifact upload for that commit. It does **not** prove live M32 communication, audio playback, or every feature on a physical device.

## 4. Feature inventory from commit history and prior development notes

The items below are documented as implemented in repository history. Unless explicitly stated otherwise, physical-device and real-mixer verification is not confirmed by this handoff.

### 4.1 RTA / GEQ / PEQ / M32

- M32 and microphone RTA sources; network and microphone permissions.
- RTA dashboard/waterfall and graph rendering optimizations, including packet draining without rendering backlog, UDP buffer reuse, averaging, and higher refresh cadence.
- Recent development target: approximately 60 FPS / 16 ms rendering cadence; an earlier 20 Hz refresh improvement is also in history. Preserve the latest implementation rather than reverting to an older cadence.
- GEQ overlay/faders on RTA, including manual drag preview and OSC write on release.
- GEQ support for FX algorithm replies represented as integer or string; Dual/Stereo GEQ and TruEQ handling; rack selection 1–8; readback dB and sync/write diagnostics.
- Auto-sync GEQ when entering RTA and when rack/source/A-B state changes, with bounded retries (up to three retries documented in prior development notes).
- Peak Hold across 31 bands with 3-second / infinite / off modes and reset.
- RTA display styles: Area / Bar / Line; preserve style switching and GEQ faders across styles.
- PEQ graph with touch band dragging, pinch-Q interaction, live OSC updates, gesture hit testing, and guarded undo/redo.
- GEQ undo/redo, individual band reset gestures, and EQ A/B curve comparison.
- Mix Bus PEQ editor and selectable feedback-analysis gain/count controls.
- GEQ/PEQ feedback markers, frequency labels, severity-scaled marker height, confidence indicators, and bounded feedback spectrogram/history.
- Read-only feedback assistance with bounded manual cut suggestions; advisory/prediction states must not be represented as confirmed feedback.
- Selectable illustrative RTA target curves and adjustable reference level.
- RTA settings, source selection, graph controls, connection details, and read-only OSC round-trip/output-meter diagnostics.
- RTA socket watchdog and automatic reconnect after stale OSC stream.
- OSC reconnect guards, stale GEQ queue discard, and reduced unnecessary GEQ polling in PEQ mode.
- GEQ write verification through OSC readback; stop writes on verification mismatch.
- Settings and write-intent persistence, screen-edge alerts, optional shared alert color, alert size/speed/brightness/style/placement, and reset settings.
- Landscape settings layout grouped into four full-screen control groups; RTA settings grouped into compact landscape columns.
- GEQ feedback marker layering: above dark fader rails and RTA, below fader handles (latest recorded commit).

### 4.2 Fade / shutdown / timer / show lineup

- Timed M32 DCA5 fade sequence with readback and shutdown validation guard.
- Selected M32 fader/channel support and scheduled fader rise to an absolute dB target.
- Fade stage/progress and sequence status visible until completion.
- Guarded fade/shutdown behavior against scheduled bands, changed fader values, invalid readback, zero-volume DCA gate, and verification mismatch.
- Existing band schedule parser shared with timer safety checks.
- Weekly/overnight band lineup editor, date-scoped nightly schedule overrides, validation, and automatic expiry.
- Daily recurring timer arming with explicit confirmation; guarded overtime extension while preserving the next daily schedule.
- Standby countdown, next-band display, END/STANDBY/SHOW lineup states, and configurable lineup presentation.
- Automatic show countdown and manual show restart using shared lineup state.
- Three-column band timer; separate band-name and show-timer panels; start/pause/resume and schedule reset.
- Show/standby visual state indication (red show, orange standby pulsing border).
- Timer result reporting: completion, interruption, cancellation, overtime, and persistent bounded workday event report.
- Timer recovery guards prevent replay of interrupted fade or shutdown.

### 4.3 Offline music player / alarms

- Offline local music playback integrated from KaiAutoMusic.
- Folder playback, named playlists, local queue, shuffle order display, manual next track, long-press queue reorder.
- Two-column playlist/transport layout with Thai labels, large play/pause/next controls, playback status, and playlist rows.
- Loop modes and foreground media session/service.
- Separate playlist and timer dialogs.
- Scheduled local playback and recurring daily playback alarms.
- Alarm receiver registration and restoration of armed alarms after reboot.
- Guard idle transport commands and prevent unintended track advance/resume after timed fade.
- Confirm local music pause before the existing M32 fade sequence.
- Session FFT playing indicator.
- Active Android media-session playback controls/status and media key controls.
- Home music entry and live M32 connection indicator.

### 4.4 Diagnostics / backup / reporting

- Local bounded crash diagnostics with copy and clear controls.
- Read-only OSC round-trip monitor and output-meter diagnostic dialog with strict packet validation.
- JSON settings backup and confirmed restore, with active-timer guard and write lock.
- Persistent bounded workday event report and feedback/event logging.
- Fade progress and status text on both relevant pages.

### 4.5 Build / release infrastructure

- Persistent signing key restored from repository secret.
- Monotonically increasing CI version code.
- Debug APK artifact upload in GitHub Actions.
- Preserve existing signing secret names/values and workflow behavior. Inspect the current workflow before making any changes to it.

## 5. Critical safety and behavior invariants

These are product requirements, not optional polish:
- Never issue destructive mixer writes from a read-only feedback-analysis or diagnostic feature.
- Keep manual confirmation/acceptance for feedback suggestions; do not silently apply automatic EQ cuts.
- Preserve GEQ/PEQ write enable/lock semantics and readback verification.
- Stop or refuse a write when readback mismatches or the target state is invalid.
- Keep OSC reconnects, retries, polling, queues, and diagnostic buffers bounded.
- Do not replay interrupted fade/shutdown sequences during timer recovery.
- Respect changed fader values and scheduled band states before fade/shutdown.
- Ensure local music pause behavior remains coordinated with the fade sequence; do not let the player unexpectedly advance/resume after a timed fade.
- Keep recurring alarms recoverable after reboot without triggering unintended playback.
- Preserve timer overtime behavior without shifting or destroying the next daily schedule.

## 6. Known validation gaps

Do not describe these as verified until tested and recorded:
- Live M32/M32R connection and OSC read/write behavior on the actual mixer.
- GEQ rack/type variants and readback under real mixer conditions.
- RTA MIC and M32 source accuracy/latency on the target Android device.
- PEQ/GEQ touch gestures and feedback marker readability on the physical screen.
- Real audio behavior during timed fade, local music pause, show timer, and shutdown interlocks.
- Scheduled music playback and alarm restoration after an actual Android reboot.
- Persistent signing-key continuity on a clean CI run and APK install/update on the target device.

## 7. Current working baseline and resume point

Start from `main` at or after:
- Commit: `53634e771748ca686a52d43c389a5aab1861ac51`
- Commit message: GEQ feedback marker layering above rails/RTA and below fader handles.
- Last specifically referenced successful Actions run: [46678661974](https://github.com/wichan5989/KaiAutoFade/actions/runs/46678661974).

No subsequent code changes should be assumed from this document. Always re-check the branch head and current source before editing.

## 8. Required workflow for every future task

1. Read this document and the latest commit history.
2. Inspect the exact files and code paths related to the requested change.
3. Write a short impact plan: existing behaviors that must remain untouched and any shared state/services/timers/OSC paths affected.
4. Implement the smallest additive patch possible.
5. Run the existing build workflow; do not alter package identity or signing setup.
6. Inspect build logs and generated artifact details.
7. If relevant, test on Android and with the real M32. Record exactly what was tested, device/mixer details if available, and pass/fail.
8. Update this document with:
   - date and commit SHA;
   - changed files and behavior;
   - features preserved;
   - build result and Actions run URL;
   - physical-device/M32 test results or explicitly “not tested”;
   - remaining issues and next action.
9. Commit the documentation update alongside the feature change, or immediately after it if the feature change is already committed.

## 9. Session handoff template

Append a new entry below for each substantial development session.

### YYYY-MM-DD — Short task title
- Starting commit:
- New commit:
- Files changed:
- Added/changed behavior:
- Existing features explicitly preserved:
- Build result / Actions URL:
- Android device test:
- M32/M32R test:
- Known issue / regression:
- Next step:

## 10. Change log summary from repository history

The project history shows concentrated development from 2026-11-28 through 2026-12-01:
- 2026-11-28: RTA dashboard, microphone/network access, GEQ overlay/manual OSC controls, 20 Hz RTA, peak hold, media controls, signing continuity and CI version code.
- 2026-11-29: GEQ/PEQ touch editing and undo/redo, feedback assist/markers/spectrogram, OSC readback verification/watchdog, timer/lineup safety, JSON settings backup/restore, event reporting, GIF logo, alert controls, PEQ and A/B tools.
- 2026-11-30: offline player/playlist/alarms, M32 scheduled fader rise, music/fade coordination, show countdown/timer redesign, auto boot/volume restoration, landscape settings.
- 2026-12-01: final RTA settings layout and GEQ feedback marker layering.

This summary is derived from commit messages and prior development notes. Inspect source code and commit diffs when exact implementation details are needed.
