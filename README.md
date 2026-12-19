<h1><img width="88" src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="" align="absmiddle"> Trblwave</h1>

**A simple, good-looking equalizer for Android that actually works on your earbuds.**
Pick a sound, shape it with a few big sliders, and Trblwave remembers it for each device: your earbuds, USB-C headphones and phone speaker each keep their own sound and switch by themselves.

<a href="https://github.com/jvytrbl/sound-equalizer/releases/latest"><img src="https://raw.githubusercontent.com/NeoApplications/Neo-Backup/034b226cea5c1b30eb4f6a6f313e4dadcbb0ece4/badge_github.png" alt="Get it on GitHub" height="64"></a>
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/{%22id%22:%22com.jvytrbl.trblwave%22,%22url%22:%22https://github.com/jvytrbl/sound-equalizer%22,%22author%22:%22jvytrbl%22,%22name%22:%22Trblwave%22}"><img src="https://raw.githubusercontent.com/ImranR98/Obtainium/b1c8ac6f2ab08497189721a788a5763e28ff64cd/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="64"></a>

<img src="https://img.shields.io/badge/Requires-Android%209.0%2B-3DDC84?logo=android&logoColor=white" alt="Requires Android 9.0+">
<img src="https://img.shields.io/badge/License-GPL--3.0-blue" alt="License: GPL-3.0">

<p>
<img src="docs/screenshots/sound.png" width="24%" alt="Sound screen: device card, curve, hold-to-compare button and Bass sliders">
<img src="docs/screenshots/devices.png" width="24%" alt="Devices screen: each device with its own sound and boost">
<img src="docs/screenshots/presets.png" width="24%" alt="Presets screen: your sounds and built-in sounds">
<img src="docs/screenshots/settings.png" width="24%" alt="Settings screen: Easy mode, low-volume loudness and Sound check">
</p>

## What it does

- **Easy mode.** Plain words and big controls. Sliders are grouped as **Bass, Mids and Treble**, with friendly names like *Rumble*, *Warmth* and *Sparkle*, so a fingertip only lands on one.
- **A sound per device.** Each device (Bluetooth earbuds, USB-C, wired, phone speaker) keeps its own preset and volume boost, and switches when it connects.
- **Presets.** Built-in sounds (Normal, Bass boost, Clear bass, Clear vocals, Bright, Podcast / Voice) plus your own. One preset can be shared by several devices.
- **Safe editing.** Changes stay a *draft* until you save them. You can update the preset, save it as a new one, or discard, and Undo is always there.
- **Hold to hear original.** Press and hold to hear your music without the EQ, and let go to hear your sound again.
- **Volume boost.** Up to +12 dB louder than your phone's maximum, per device.
- **Low-volume loudness** (optional). At low volume your ears hear less bass and treble, so Trblwave adds a gentle lift as you turn down and fades it out above 60%.
- **Works on earbuds.** The *Headphones fix* and per-app processing reach Bluetooth and USB-C audio, including Pixel phones with Spatial Audio.
- **A useful notification.** Shows your sound, device, volume and boost, with **Turn Off** and **Normal / Back to my sound** buttons.
- **Help when something's off.** *Sound check* shows whether the EQ is reaching your music app, *Refresh EQ* rebuilds it, and *Problem report* copies a report you can paste to whoever is helping you.
- **Advanced mode** is still one switch away, with the full parametric EQ, compressor, limiter, AutoEQ import and more.

<p><img src="docs/screenshots/notification.png" width="48%" alt="Notification showing sound, device, volume, boost and loudness, with Turn Off and Normal buttons"></p>

## Install

1. **With Obtainium** (gets updates automatically): tap the Obtainium badge above, or add `https://github.com/jvytrbl/sound-equalizer` as a new app in Obtainium.
2. **Or by hand:** download the latest `.apk` from [Releases](https://github.com/jvytrbl/sound-equalizer/releases/latest) and open it on your phone.

Needs Android 9 or newer.

## First-time setup

1. Open Trblwave and choose **Easy**.
2. Tap the **power button** on the Sound tab.
3. Go to **Settings → Sound check** and tap **See which app is playing**, then allow Trblwave in the list that opens. This lets it see which app is playing, so the EQ can follow your music app.
4. If the EQ works on the speaker but not on your earbuds, turn on **Headphones fix**.

### Optional: let it find every app (one time, about 5 minutes)

Some apps, like YouTube and browsers, can only be detected with an extra permission that has to be granted from a computer once. It stays granted through updates.

<details>
<summary><b>Steps for Windows</b></summary>

1. Download **SDK Platform-Tools for Windows** from Google ([developer.android.com/tools/releases/platform-tools](https://developer.android.com/tools/releases/platform-tools)) and unzip it, for example to `C:\platform-tools`.
2. On the phone, turn on **Developer options**: Settings → About phone → tap **Build number** 7 times.
3. In **Settings → System → Developer options**, turn on **Wireless debugging** (the phone and PC must be on the same Wi-Fi). Tap it, then **Pair device with pairing code**.
4. On the PC, open **Command Prompt** in that folder (type `cmd` in the folder's address bar and press Enter) and run, using the address your phone shows for pairing:
   ```
   adb pair 192.168.1.23:37000
   ```
   Enter the pairing code. Then connect using the IP address and port shown on the main Wireless debugging screen (it's a different port):
   ```
   adb connect 192.168.1.23:41000
   ```
5. Grant the permission:
   ```
   adb shell pm grant com.jvytrbl.trblwave android.permission.DUMP
   ```
6. Back in Trblwave, **Settings → Sound check** should now say **Find every app: On**. You can turn Wireless debugging off again.

If adb says *more than one device*, run `adb devices` and add `-s <device>` after `adb`, for example `adb -s 192.168.1.23:41000 shell pm grant …`.
</details>

## FAQ

**The EQ does nothing on my earbuds.**
Turn on **Headphones fix** in Settings, start playing music, then check **Sound check**. If it still doesn't reach your app, tap **Refresh EQ**.

**I hear stuttering.**
Tap **Refresh EQ**. If it comes back, open **Settings → Problem report → Copy** while it's happening and [open an issue](https://github.com/jvytrbl/sound-equalizer/issues) with the report.

**Why does my preset sound subtle on a Pixel?**
Pixel phones run the EQ in a compatibility mode with coarser bass resolution, and sliders go up to ±12 dB. Presets like *Clear bass* and *Bass boost* are tuned with that in mind.

**Does it collect data?**
No. There are no accounts, ads or analytics, and your settings stay on your phone. The only network use is the optional **TV remote** feature, which talks to your own devices on your home Wi-Fi.

## Build it yourself

Requirements: JDK 17+ (CI uses 21), Android SDK with platform 36, NDK 27.2.12479018 and CMake 3.22.1.

```
./gradlew assembleDebug        # debug APK in app/build/outputs/apk/debug/
./gradlew testDebugUnitTest    # unit tests
```

Releases are built by GitHub Actions: **Actions → Release → Run workflow** builds a signed APK, tags it `Trblwave-v<version>` and publishes it. The signing key comes from the repository secrets `TRBLWAVE_KEYSTORE_BASE64`, `TRBLWAVE_STORE_PASSWORD`, `TRBLWAVE_KEY_ALIAS` and `TRBLWAVE_KEY_PASSWORD`. Release notes live in `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`.

## Based on Equalizer314

Trblwave is a fork of **[Equalizer314](https://github.com/bearinmindcat/Equalizer314)** by **bearinmindcat**, an excellent system-wide parametric EQ built on Android's DynamicsProcessing. All of its DSP engine and Advanced mode come from that project. Thank you!

Trblwave adds:
- the Easy mode app (new screens, design and logo),
- per-device sounds and boosts, drafts and presets,
- earbud and Pixel fixes, including per-app processing only while an app plays,
- Sound check, Refresh EQ and Problem report,
- hold-to-compare, low-volume loudness and the new notification,
- security hardening.

## License

[GNU General Public License v3.0](LICENSE), the same as Equalizer314. You may use, change and share this app, but changed versions must stay open source under the same license.
