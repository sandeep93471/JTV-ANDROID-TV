<div align="center">

<img src="screenshot/jtv-mark.svg" width="120" alt="JTV" />

# JTV — Live TV, made easy

**Live TV that anyone at home can use: on the big TV with a plain remote, on your phone, and on your tablet.**

![Android](https://img.shields.io/badge/Android-7.0%20%E2%86%92%2016-3DDC84?logo=android&logoColor=white)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)

<a href="https://raw.githubusercontent.com/sandeep93471/JTV-ANDROID-TV/main/download/JTV.apk"><b>⬇️ Download JTV.apk</b></a>

</div>

---

## 📥 Download & install

**On your Android TV's browser:** open this page, tap **⬇️ Download JTV.apk** above, then open the downloaded file to install. (Allow "install unknown apps" for your browser/file manager if Android asks.)

Direct link (works in any browser, phone or TV):

```
https://raw.githubusercontent.com/sandeep93471/JTV-ANDROID-TV/main/download/JTV.apk
```

**Other ways:**
- Copy `JTV.apk` to a USB stick and open it with a file manager like **X-plore** or **File Commander**.
- Or with ADB:
  ```bash
  adb connect <YOUR_TV_IP>:5555
  adb install -r download/JTV.apk
  ```

**Sign in** with your Jio number and OTP — that's all the setup there is.

---

## ✨ What's inside

### 📺 Live TV
- Home with categories (Favourites · Recent · All channels · genres) and a **language filter** — Telugu, Hindi, Tamil, Assamese… — that combines with the genre, so "Telugu + Sports" shows exactly that.
- Guide with **Replay**: watch past shows up to 7 days back.
- Pause and rewind live TV; browse channels over the picture without stopping it.
- Smart stream fallback: if a channel's DASH video track is dead (audio-only black screen), JTV automatically switches to the working HLS stream — and recovers mid-playback if a video track drops.

### 🎬 On Demand
- The **On Demand** tab lists the streaming services in your Jio plan (Discovery+, Zee5, Lionsgate Play…): provider → catalog → title → play, with seasons and episodes for shows.
- Each provider's catalog has its own **language / genre / type filter chips** — whatever Jio offers, server-side.
- **Search covers On Demand too**: type a show or movie name and OTT results appear under the channel results.

### 📱 Everywhere
- YouTube-style player on phone and tablet, mini player, picture-in-picture.
- Favourites sync over home Wi-Fi between paired devices, plus backup/restore.
- Voice Boost dialogue enhancer, sleep timer, light & dark themes, Hindi UI.
- Tiny: ~3.6 MB APK, smooth on cheap TV boxes.

---

## 🎮 Remote controls

| Button | On Home | While watching |
|---|---|---|
| **↑ / ↓** | Move | Change channel |
| **CH+ / CH−** | — | Change channel |
| **←** | Categories & language filter | Channel list |
| **→** | — | Player panel (audio, quality, sleep…) |
| **OK** | Play channel | Show/hide info |
| **Hold OK** | Channel options | — |
| **0–9** | — | Jump to channel number |
| **Back** | Exit | Close overlay / exit player |

---

## 🛠️ Build from source

JDK 17+ and the Android SDK:

```bash
git clone https://github.com/sandeep93471/JTV-ANDROID-TV.git
cd JTV-ANDROID-TV/android
./gradlew assembleRelease   # → app/build/outputs/apk/release/app-release.apk
```

| Area | Technology |
|---|---|
| UI | Jetpack Compose (Compose for TV), custom design system |
| Media | AndroidX Media3 / ExoPlayer (HLS + DASH/Widevine) |
| Architecture | MVVM · Coroutines · StateFlow · Navigation 3 |
| Storage | DataStore + on-disk cache |

---

## ⚖️ Disclaimer

JTV is an unofficial client made for **educational purposes**. It is not affiliated with, authorised, maintained, or endorsed by JioTV, Jio Platforms or Reliance. You need a valid Jio account to sign in, and you're responsible for how you use it.

## 📄 License

[Apache License 2.0](LICENSE) — see [NOTICE](NOTICE) for copyright details.
