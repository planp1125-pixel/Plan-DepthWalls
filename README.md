# Depth Clock

A free iOS-style depth-effect lock screen for Android (made for Moto phones, works on any Android 7+).

## Features
- **Auto depth:** pick any photo. On-device AI cuts out the subject (person, pet or object) and puts the clock behind it.
- **8 prebuilt depth wallpapers:** Alpine Sunset, Night City, Palm Beach, Pine Forest, Blue Planet, Desert Cactus, Hot Air Balloon, Aurora.
- **13 clock fonts** and **5 styles**: Solid, Outline, Glow, Gradient, Glass.
- **12 clock colours**, including Auto, which picks a tint from your photo.
- **Resize** the clock with pinch or the slider. **Move** it by dragging up or down.
- **Swipe left/right** for 10 colour effects: Natural, Vivid, Warm, Cool, Mono, Noir, Faded, Duotone Blue, Duotone Rose, Dusk.
- **Live clock:** it's a live wallpaper, so the time updates every minute.
- **Always-On mode (optional):** after the screen turns off, shows a dimmed depth clock that shifts slightly to protect the screen from burn-in. Can be set to run only while charging.

## Build the APK for free (no PC needed)
1. Put this folder in a GitHub repository.
2. GitHub Actions builds it automatically. Open **Actions → Build Depth Clock APK**, then the latest run.
3. Download **DepthClock-apk** (it's a zip), unzip it, and install `app-debug.apk`. Allow "Install unknown apps" when asked.

You can also open the folder in Android Studio and press Run.

## Setup on the phone
1. Open Depth Clock. Choose a photo or a preset, then pick a font, style, colour and effect.
2. Tap **Set as Lock Screen & Home** and choose *Home and lock screen*.
3. Moto still draws its own lock-screen clock on top. Choose the smallest clock style under Settings → Display → Lock screen, or under Wallpaper & style.
4. Always-On setup:
   - Turn on the Always-On switch in the app and allow "Display over other apps".
   - Set the app's Battery to **Unrestricted**.
   - Turn off Moto's own Always-On display.
