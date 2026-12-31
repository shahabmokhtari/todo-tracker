# Store assets

Screenshots and graphics for the App Store and Google Play, all from the made-up demo board (never anyone's tasks).
Each set has `raw/` (the app as captured) and `framed/` (the caption from the screenshot plan above it, on the brand
gradient, at the same size: these are the ones to upload).

| Folder | Size | Shots |
| --- | --- | --- |
| `screenshots/iphone-6.9` | 1320 × 2868 | I1 Today, I2 Later, I3 Workstreams, I5 Board, I6 widgets |
| `screenshots/ipad-13` | 2064 × 2752 | P1 Today, P2 details, P3 Board, P4 Plan, P5 Reports |
| `screenshots/mac` | 2880 × 1800 | M1 Today, M2 details, M3 Board, M4 Plan, M5 Reports, M6 Today in dark |
| `screenshots/apple-tv` | 3840 × 2160 | T1 Now, T2 Board, T3 Done |
| `screenshots/android-phone` | 1080 × 2400 | A1 Today, A2 Later, A4 Board, A5 details |
| `screenshots/android-tv` | 1920 × 1080 | V1 Now, V2 focus timer, V3 Board, V4 Done |
| `play-feature-graphic.png` | 1024 × 500 | The Play feature graphic (no alpha) |
| `play-icon.png` | 512 × 512 | The Play store icon (32-bit PNG, full bleed: Play rounds it), from `build/icons.py` |

The sets are from 2026-12-29, but for P5 and M5 (2026-12-31) and I6: that one is from 2026-11-22, and the widgets
haven't changed since.
Upload `framed/` (no alpha); the raw ones have an alpha channel, which App Store Connect refuses.

Not captured yet: Android's notification shade and widgets, the Mac menu bar glance and desktop widgets (the Mac
widgets would show the demo board through the App Group an installed One Thing shares, so they need a Mac without it).

The iPhone's I2, I3 and I6 need a tap after launch: I2 is the **Later** menu on the focus card, I3 is Today scrolled
until Workstreams shows, and I6 is the home screen in dark mode with the Today and Now widgets added from the widget
gallery. For I6, start the app with `SIMCTL_CHILD_ONETHING_WIDGETS=1` as well, so the widgets show the demo board.

## Making them again

* **The hour:** the demo greets you by the clock. When it isn't morning, pass a time zone where it is (best: where it's about 9:41, as the status bar says): `DEMO_TZ=Asia/Dubai` to
  `capture-mac.sh`, `SIMCTL_CHILD_TZ=Asia/Dubai` to a simulator. The iPad's status bar shows the date too: give
  `status_bar --time` a full date (`2026-12-30T17:41:00.000Z`) that matches the app's, in a call of its own after the rest
  (else the weekday is wrong).
* **Mac:** `store/capture-mac.sh` builds a Debug app and captures each view in a 1440 × 900 window (Screen Recording
  for the terminal; a Retina screen). It runs beside an installed One Thing and leaves it as it was.
* **iPhone and iPad:** a Debug build in a simulator, started with
  `SIMCTL_CHILD_ONETHING_DEMO=1 SIMCTL_CHILD_ONETHING_VIEW=<today|board|plan|reports> [SIMCTL_CHILD_ONETHING_OPEN=1]
  xcrun simctl launch <udid> app.awesomehq.onething`, the status bar set with
  `xcrun simctl status_bar <udid> override --time 9:41 --batteryState charged --batteryLevel 100 --cellularBars 4`, then
  `xcrun simctl io <udid> screenshot`. Use an iOS 27 simulator (iPhone 17 Pro Max, iPad Pro 13-inch): the iOS 26.3
  ones draw every emoji as a box.
* **Apple TV:** a Debug build in an Apple TV simulator, started with `SIMCTL_CHILD_ONETHING_DEMO=1
  SIMCTL_CHILD_ONETHING_TAB=<now|board|done>`, the same app id, then `simctl io <udid> screenshot`. App Store Connect takes
  1920 × 1080 or 3840 × 2160, without alpha.
* **Android:** a debug build on a Pixel emulator, `adb shell am start -n dev.onething/.app.MainActivity --ez demo true`,
  then `adb exec-out screencap -p`. Its demo banner shows in the frame. **Android TV:** the same on an Android TV emulator, with
  `dev.onething/.app.tv.TvActivity` (no banner there); start the focus timer for V2 and switch tabs with the remote for the rest.
* **The Play icon:** `python3 build/icons.py` writes it with every other icon (pip install cairosvg pillow).
* **Framing and the graphic:** `/usr/bin/python3 store/frame.py` and `/usr/bin/python3 store/graphic.py` (Pillow, and
  the SF Pro font macOS ships; `/usr/bin/python3 -m pip install --user pillow` if it's missing).
