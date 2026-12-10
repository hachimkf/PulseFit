# PulseFit — Material 3 Expressive test build

A renamed, from-scratch test prototype inspired by the structure of the analysed
My Health app (`com.transsion.healthlife` 6.1.1.7, see `../reversing/REPORT.md`).
All Transsion branding, code and assets were left behind; this is a clean-room
Compose app with mock wearable/cloud features and **real Health Connect** integration.

| | |
|---|---|
| App name | **PulseFit** |
| Package | `com.pulsefit.app` |
| Version | 1.4.0 (code 5) |
| minSdk / targetSdk / compileSdk | 26 / 36 / 36 |
| UI | Jetpack Compose + Material 3 (1.4.0), Expressive design tokens |
| Health data | Health Connect client 1.1.0 (read today + test write) |
| Signing | Release key (`keystore/`, not in git) |

## Install & in-app updates

Download the latest APK from [Releases](https://github.com/hachimkf/PulseFit/releases/latest).
Installed copies check GitHub Releases each time the app opens and offer new versions in an
update dialog (download → SHA-256 check → Android installer).

To publish a new version: bump `appVersionCode` + `appVersionName` in `app/build.gradle.kts`, then
`./tools/release.sh "What changed"`. Releases are signed with the release key in `keystore/`
(+ `keystore.properties`), which is kept out of git. Back it up: without it, installed apps can't be updated.

## Install the test APK

Prebuilt debug APK v1.3 (SHA-256 `9398fb16707432ce4a8a82123db82f199a7c471762495a356ad6754a2417b3b7`):

```bash
# from this folder, with a device/emulator connected
adb install -r PulseFit-debug.apk
# or: ../PulseFit-debug.apk (same file, copied to the project root)
```

No device was attached to the build machine, so the APK above is build-verified
(`aapt2 dump badging` + `apksigner verify`) but not install-tested here.

## Test checklist

1. **Home** — animated activity rings (steps / calories / active minutes),
   Day/Week/Month segmented control, heart-rate / sleep / SpO₂ / distance cards.
   Initially these show labelled **demo data**.
2. **Health Connect** — tap *Connect Health Connect* (Home banner or Profile tab),
   grant permissions, then:
   - Home cards switch to **“Live from Health Connect”** with today's real steps,
     latest heart rate (last 6 h), sleep (last 24 h), latest SpO₂, active calories.
   - Tap *Log 1,000 steps* → writes a manual `StepsRecord` (verify in the
     Health Connect app under PulseFit permissions/data), then Home re-reads.
   - If Health Connect is unavailable (older device / not installed), the app
     stays on demo data and says so — try an Android 14+ emulator image, which
     ships Health Connect, or a Pixel-class device.
3. **Activity** — GPS-route preview card with Start/Stop toggle, animated weekly
   bar chart, workout history list (all mock).
4. **Device** — real generic BLE: *Scan for devices* → tap a result to connect
   (GATT). Standard **Heart Rate (0x180D/0x2A37)** notifications and **Battery
   (0x180F/0x2A19)** are read live when the device exposes them, and the
   discovered service UUIDs (short form) are listed on the card. Watch faces
   remain a visual mock; Find/Focus/Alarm were removed in favour of the real
   scanner. **Proprietary Transsion/itel/Oraimo watches:** they may appear in
   the scan and open a GATT connection, but their health data uses per-vendor
   encrypted protocols (see `../reversing/REPORT.md` §4–5: TransConnect,
   Qiancheng, Moyoung, TopStep, Huawo/SiFli, Realtek, JieLi, Persimwear Python).
   Reading that data needs model-specific protocol reversing with the actual
   watch in hand — it is not implemented. Practical alternative today: sync
   the watch with its vendor app, then connect PulseFit to Health Connect
   (step 2 above) if that vendor app writes to Health Connect.
5. **Profile** — user card, Health Connect status/connect/write controls, settings
   rows, About dialog.

## Material 3 Expressive — what is (and isn't) used

Used: expressive coral/violet colour palette (light + dark), expressive shape scale
(36dp hero cards, pill chips/segmented buttons), bolder type scale, spring-physics
animation for rings/bars (`spring(dampingRatio = 0.82)`), expressive-styled
NavigationBar indicator, tonal cards, list items.

Not used, with reason: `MaterialExpressiveTheme` / `MotionScheme.expressive()` /
`ButtonGroup` / `LoadingIndicator` are **internal or token-only in the stable
material3 1.4.0** (verified in the AAR + by the compiler). `PulseFitTheme`
(`ui/Theme.kt`) documents this; when those APIs ship publicly in a stable
release, swap the `MaterialTheme` call for `MaterialExpressiveTheme`.
The Dec-2026 BOM (2026.12.00 / material3 1.5.0) was tried and cascades to
AGP 9.1+ / compileSdk 37, so the build stays on the proven
AGP 8.13.2 + Kotlin 2.2.21 + BOM 2025.12.01 combo.

Host note: the machine's NDK 27.0 install is incomplete (missing `llvm-strip`),
so `app/build.gradle.kts` pins `ndkVersion = "28.2.13676358"` (fully installed).

## Build from source

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME="$HOME/Library/Android/sdk"
./gradlew :app:assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

## Source map

```
app/src/main/java/com/pulsefit/app/
  MainActivity.kt                  scaffold, bottom nav, Health Connect permission flow, refresh on resume
  PermissionsRationaleActivity.kt  Health Connect rationale screen (manifest-required)
  ble/WatchManager.kt              app-wide BLE owner: scan (+ paired/connected devices), GATT op queue,
                                   battery / heart-rate / device-info, auto-reconnect to the last watch
  data/UserPrefs.kt                name + daily goals (SharedPreferences)
  health/HealthConnectManager.kt   aggregates for today, 7-day steps, recent workouts, write heart rate
  ui/Theme.kt                      full light/dark colour schemes + per-metric colours
  ui/Components.kt                 cards, stat tiles, rings, week chart, empty states
  ui/HomeScreen.kt / ActivityScreen.kt / DeviceScreen.kt / ProfileScreen.kt / HealthUiState.kt
```

## v1.3.1 — notifications reach the watch

- The TECNO Watch Neo turned out to be a **MoYoung (CRP)** watch inside (firmware `MOY-W6E2-2.0.8`), not a TransConnect-native one.
  The protocol was taken from the CRP SDK that ships in My Health 6.1.1.7, then confirmed on the watch.
- Service `FEEA`: commands go to `FEE2` (write **without** response — write requests fail with status 3), and the watch replies on `FEE3`.
- Frame: `FE EA <ver> <len> <cmd> <payload>`; ver = `0x10` at a 20-byte chunk size, otherwise `0x20 + (len >> 8)`; len = payload + 5.
  Chunks are min(MTU, 250) − 3, rounded down to a multiple of 4.
- Notification = cmd `0x41`, payload `<type><UTF-8 text>` (text ≤ 230 bytes, cut with "…"). See `watch/MoYoung.kt`.
- Debug builds: `adb shell "am start -a com.pulsefit.app.TEST_PUSH -n com.pulsefit.app/.MainActivity --es text 'hello'"` sends a test.
- Watch faces: the Watch tab now switches between the watch's own faces. Cmd `0x19 <slot>` shows a slot and cmd `0x29` reads it back.
  Slot 1 is the custom photo face and slots 2–5 are the 4 built-in faces. Verified: slot 2 → 3, confirmed by the watch.
- Photo / PulseFit-designed faces are **not** done. The Watch Neo uses CRP's Jieli photo-face path
  (`oxn` / `sendJieliPhotoWatchFace`). Images must first be converted by Jieli's native `libjl_bmp_convert.so` (`BmpConvert`, format 1),
  then packed into a `UBG CODE` container and sent with the CRP file transfer:
  - cmd `0x6E` carries the 4-byte size;
  - the watch replies `0x6E <index>` to request each packet, which is sent raw to `FEE6` (`MOYOUNG-V2` uses MTU-sized packets);
  - the watch ends with `FFFF <crc16>`.
  The converter's output format is undocumented and wasn't found published anywhere.
- Debug builds: `am start -a com.pulsefit.app.RAW -n com.pulsefit.app/.MainActivity --ei cmd 41 --es hex ''` sends a raw command;
  replies are logged under `PulseFitBle`.

## v1.3 changes

- Dark "midnight glow" redesign: glow tiles, watch-complication style widgets (heart-rate range,
  steps capsule, SpO₂ gauge, calorie bars, weekly capsules).
- Floating liquid-glass nav bar (Compose `io.github.kyant0:backdrop:1.0.6` — lens + blur + vibrancy;
  the Compose counterpart of Flutter's liquid_glass_widgets). Lens refraction needs Android 13+.
- Sports: GPS/step workouts in a foreground service, live timer/pace/route, voice every km,
  saved to Health Connect (session + distance + calories + steps).
- Watch: five original faces rendered live + custom photo face editor (HANDOVER §6.3 layout model).
- Notifications: listener → media divert → per-app switch → interval → dedupe → sanitise pipeline
  (HANDOVER §4) with a feed and per-app toggles. Each message is encoded as the TransConnect
  `TCWatchPushMessage` protobuf (HANDOVER §6A). **Not yet sent to the watch:** the layer-4 BLE
  framing is undocumented — `watch/TransConnect.kt` `frame()` is the single missing piece.

## v1.2 changes

- Watch connection moved out of the Device screen: switching tabs no longer disconnects it,
  the last watch reconnects automatically on app start, and dropped links retry 3 times.
- GATT reads/notification writes are queued (Android allows one at a time), so battery and
  heart rate no longer cancel each other. State updates are thread-safe.
- Scan also lists paired/already-connected watches (they often stop advertising), hides
  unnamed devices by default, sorts by signal and stops after 20 s.
- Home shows live watch heart rate and battery; Health Connect uses aggregates (no double
  counting across apps), real 7-day steps, real distance and workouts.
- Removed fake controls (Week/Month multiplier, dead buttons, mock GPS run, watch faces,
  test-step writing). Goals and name are editable in Profile.
- Redesigned: neutral background, consistent cards, one accent colour, proper dark theme.

## Known limitations

- Wearable pairing is real only for generic BLE (scan/connect/standard HR+battery);
  proprietary vendor protocols, watch faces, alarms, GPS recording and cloud sync are not implemented.
- Weekly chart and goals are demo series; only *today's* snapshot reads Health Connect.
- Debug-signed test APK — not for release. Needs a signed release build (keystore,
  minify/shrink review, icon production assets) before any distribution.

## v1.4 — Watch features from My Health (MoYoung/CRP protocol)

Re-implemented from the CRP SDK inside My Health 6.1.1.7 (`com.crrepa.ble` + TECNO's `CrpWatchConnection`), in `watch/MoYoungFeatures.kt` and `watch/WatchWeather.kt`. Not yet tested on the watch.

| Feature | Command (FEE2) | Watch → phone |
|---|---|---|
| SpO₂ measurement | `6B 00` (stop `6B FF`) | `6B <percent>` |
| Blood pressure | `69 00 00 00` | `69 <x> <sys> <dia>` |
| Find my watch | `61` | — |
| Find my phone | — | `62 00` start, else stop |
| Music / calls | `7B <1 playing/0 paused>`, `44 00 <title>` | `67 <op>` 0 toggle,1 prev,2 next,3 end call,4 vol+,5 vol−,6 play,7 pause |
| Time sync | `31 <u32 BE local-as-GMT+8> 08` | — |
| Weather | `43` legacy, `B5` today, `42` 7 days | `64` asks for update |
| Alarms | `11 <id on mode h m dateBE16 mask>` | — |
| Time format / units | `17 <1=24h>` / `1A <0=metric>` | — |
| Raise to wake / DND | `18 <b>` / `71 <sh sm eh em>` | — |
| Move reminder | `1D <b>`, `73 60 50 10 22` | — |
| All-day HR | `1F <1/0>` | — |
| Screen time / brightness | `7D <s>` / `7F <level>` | — |
| Step goal | `16 <u32 BE>` | — |

Not done yet: remote camera shutter (`66` enter / watch sends `66` to shoot), contacts, workout/HR history sync from the watch.

Screenshots without an emulator: `./gradlew :app:testDebugUnitTest --rerun` → `app/build/outputs/roborazzi/`.

## v1.5: Pixel-style watch faces (full face files)

The Watch Neo takes complete "store" face files (MoYoung type 146) on command `0x74`. The transfer is the same as the photo face's `0x6E`. Before it, the phone sends `BA 01` (package length); after it, `B4 11 00000008` registers the face, and the watch switches to slot 6. The format was decoded from a MoYoung store face (`watch/MoYoungFaceFile.kt`):

- **Header:** api_ver, thumbnail offset, then the font and element table offsets.
- **Digit fonts:** four fonts, ten glyphs each.
- **Element table:** time (4 digits), date, heart rate, steps, kcal and battery, each with its own x/y.
- **Images:** Jieli RLE bitmaps with alpha (RGB565 + A8, 8×8 snake blocks).

`watch/PixelFaces.kt` draws four designs (Bold, Concentric, Active, Minimal) in five accents, using Google Sans Flex (SIL OFL, `assets/fonts`). The Watch page has a "Pixel faces" picker with an Install button.
