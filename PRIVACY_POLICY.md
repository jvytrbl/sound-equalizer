# Privacy Policy — Trblwave

**Effective date:** 2026-12-19
**App:** Trblwave (`com.jvytrbl.trblwave`)
**Developer:** jvytrbl
**Source code:** https://github.com/jvytrbl/sound-equalizer
**License:** GNU General Public License v3.0

---

## Short version

Trblwave **does not collect, store or send any personal data to the developer or anyone else**. It has no accounts, no analytics, no ads, no trackers and no third-party SDKs. Your settings stay on your phone. The app only uses the network for the optional **TV remote** feature, which talks directly to your own devices on your local Wi-Fi and never to the internet.

---

## Detailed version

### 1. What data is collected

**None.** Trblwave does not:

- Collect personal information (name, email, phone number, contacts, location, advertising ID or other identifiers).
- Create, require or sync to any account.
- Send data to any server run by the developer or a third party.
- Track usage, crashes or install sources, or log any analytics event.
- Show advertising, or include any SDK that could collect data on its behalf.

### 2. Network access

The app declares the `INTERNET`, `ACCESS_WIFI_STATE` and `CHANGE_WIFI_MULTICAST_STATE` permissions **only** for the optional **TV remote** feature (Advanced mode), which lets one of your devices control the EQ on another.

- It is **off by default** and only runs after you turn it on in Advanced mode.
- When on, it finds your other device on the same Wi-Fi (local network discovery) and talks to it directly over your local network. Nothing goes to the internet or to the developer.
- Pairing uses a 6-digit PIN shown on the screen. A paired remote is remembered with a random token stored only in the app's private storage.
- The connection is not encrypted, so only use TV remote on a network you trust, such as your home Wi-Fi.

Apart from this, the app makes no network connections. The "About" link opens the project page in your browser only when you tap it.

### 3. Permissions used and why

| Permission | Why it's needed |
|---|---|
| `MODIFY_AUDIO_SETTINGS` | Attach Android's `DynamicsProcessing` audio effect, which is how the equalizer and volume boost work. |
| `RECORD_AUDIO` | Feed Android's `Visualizer` for the on-screen spectrum and compressor/limiter meters, and (only if you turn it on) the Virtual surround feature. Audio is processed in memory frame by frame and thrown away. It is **never saved, copied off the phone or sent anywhere**. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Keep the EQ running while other apps play music. |
| `FOREGROUND_SERVICE_MEDIA_PROJECTION` | Only for the optional Virtual surround feature (Advanced mode), which processes other apps' playback live on the phone. Android asks for your permission each time it starts. |
| `POST_NOTIFICATIONS` | Show the ongoing notification with your sound, device, volume and the Turn Off / Normal buttons. |
| `BLUETOOTH_CONNECT` | Read the name of your connected Bluetooth device (e.g. your earbuds), so each device can keep its own sound. |
| `RECEIVE_BOOT_COMPLETED` | Turn the EQ back on after a restart if it was on before. |
| `INTERNET`, `ACCESS_WIFI_STATE`, `CHANGE_WIFI_MULTICAST_STATE` | Optional TV remote on your local network only (see section 2). |
| `DUMP` (optional, granted by you with adb) | Lets the app see which apps are playing audio (e.g. YouTube, browsers) so the EQ can follow them. Android never grants it automatically; you can only give it yourself from a computer. The app reads only the audio service's list of playing apps and outputs. |

**Notification access** (Settings → Sound check → *See which app is playing*): Android requires this special access before an app may see which media app is playing. Trblwave uses it **only** to read the list of active media players (app names and play/pause state). It is set up to receive **no notifications at all**, so it never reads your messages or other notification content.

The app does **not** request location, contacts, SMS, camera, phone, photos/media or storage permissions.

### 4. What is stored on your phone

Your presets, devices you have used (their names and type, such as "Bluetooth"), sound and boost per device, and app settings are saved in the app's private storage (`SharedPreferences`). Other apps cannot read them, and they are deleted when you uninstall the app.

- **Backups:** *Save a backup* writes a file only to the place you choose. *Restore a backup* reads a file you pick and checks it before using it. Just before restoring, the app keeps a copy of your current settings in its private storage, so a restore can be undone.
- **Android backup:** like most apps, Trblwave allows Android's own device backup, so your settings can move to a new phone through your Google account if you have that turned on in Android's settings.

### 5. Problem report

*Settings → Problem report* builds a text report **only when you tap it**. It contains your Trblwave settings, your audio outputs (e.g. your earbuds' name), which apps the EQ is currently working on, and Trblwave's own recent log (no other app's log). It is never sent automatically: it goes to your clipboard (*Copy*) or to the app you pick (*Share*), and you decide who receives it. Read it before sharing if you like; it is plain text.

### 6. Audio processing

Trblwave shapes the sound of other apps using Android's built-in audio effects, either on the phone's whole audio output or on each playing app. Audio is processed live inside Android's audio system. Trblwave does not record it, store it or send it anywhere.

### 7. Third-party services and libraries

The app uses only Android's built-in audio APIs and open-source libraries (AndroidX, Material Components, Kotlin and kotlinx.coroutines), listed in `app/build.gradle.kts`. None of them is used to send data. There is no third-party analytics, crash reporting, advertising or tracking.

### 8. Data sharing

No data is collected, so none is shared or sold. Neither the developer nor any third party can see what the app does on your phone.

### 9. Children's privacy

The app does not knowingly collect data from anyone, including children, because it collects nothing.

### 10. Your rights

There is no personal data held by the developer to access, correct, export or delete. To remove everything the app stored, uninstall it, or clear its storage in Android's app settings.

### 11. Changes to this policy

If the app's data practices change, this document will be updated with a new effective date. Its full history is visible in the repository's git log.

### 12. Contact

- **Questions or concerns:** open an issue at https://github.com/jvytrbl/sound-equalizer/issues
- **Source code:** https://github.com/jvytrbl/sound-equalizer

Trblwave is based on [Equalizer314](https://github.com/bearinmindcat/Equalizer314) by bearinmindcat.
