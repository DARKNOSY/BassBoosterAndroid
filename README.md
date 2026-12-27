# BassBoosterAndroid

Bass booster, volume booster and audio mixer for Android. Works with Spotify and other music apps that support Android audio effects. No root required.

![Player, Sound, Mixes and Settings pages](docs/screenshots.png)

## Features

- Bass boost with six types: Classic, Sub, Punch, Rumble, 808 and Warm
- Volume boost up to 700% with an adjustable limiter
- 10-band equalizer
- Vocal, compressor, brightness, muffle, reverb, 8D audio and balance
- 12 built-in mixes and custom mixes
- Player with album cover, playback controls and visualizer
- Automatic skipping of selected artists
- Per-app control, color themes and a quick settings tile

## Requirements

- Android 8.0 or later
- Android 9 or later for the compressor, limiter, 8D audio and balance

Tested on a Samsung Galaxy A56 with Android 17.

## Installation

1. Download the APK from [Releases](../../releases).
2. Open the file and allow installation from the source if prompted.
3. Open Bass Booster and turn it on.
4. Start playback in a music app. The status changes to "Connected to" followed by the app name.

> [!WARNING]
> High boost levels can damage hearing and speakers. Start at a low volume.

## Permissions

| Permission | Purpose |
| --- | --- |
| Modify audio settings | Apply audio effects |
| Foreground service, notifications | Keep the booster running in the background |
| Run at startup | Restart the booster after a reboot |
| Notification access (optional) | Show the current song and control playback |
| Record audio (optional) | Visualizer |

The app has no internet permission. Notifications are not read, and no audio is recorded or stored.

## Troubleshooting

**An app does not connect:** Force stop it and open it again while the booster is on. If it still does not connect, enable **Whole phone mode** in Settings.

**Notification access is restricted:** Open App info, tap the menu and select **Allow restricted settings**.

## Limitations

- Effects apply only to audio played by the device, not to Spotify Connect or cast devices.
- Playback speed and pitch of other apps cannot be changed.
- Reverb is not available in whole phone mode.
- Some devices and apps do not allow audio effects.

## Building

Requires JDK 17 or later and the Android SDK (platform 35). Set `ANDROID_HOME` to the SDK location.

```
./gradlew assembleRelease
```

The APK is created in `app/build/outputs/apk/release/`.

## Credits

Created by [DARKNOSY](https://github.com/DARKNOSY). AI tools were used during development.

## License

Released under the [MIT License](LICENSE).

## Disclaimer

This project is not affiliated with or endorsed by Spotify.
