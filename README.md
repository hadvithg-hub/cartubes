# CarTube – parked-mode + rear-screen YouTube player

## What it does
- **Main screen:** YouTube (m.youtube.com) plays only when the car is PARKED.
  When the car moves, the video pauses and a "Drive safe" screen covers it.
- **Rear screen:** if the head unit exposes a *separate* rear display, tap
  **Rear screen** while parked, pick a screen from the list, and confirm the red
  test page appeared on the BACK-SEAT screen. Only a confirmed screen is used.
  Long-press the button to clear the choice and set it up again. Any video you pick on the main screen then plays on the rear
  screen, which keeps playing while driving. A REAR SCREEN control bar
  (Back / Play-Pause / Home) appears at the bottom of the main screen.

## How "parked" is detected (no GPS)
The app reads the car's own signals through the Android Automotive car API:
- Handbrake ON (and not rolling) → PARKED
- Gear in P (and not rolling) → PARKED
- Anything else → MOVING
- No car signal available → front screen stays locked; rear screen still works.

## Build the APK
1. Install Android Studio (Ladybug or newer).
2. File → Open → select the `CarTubePlayer` folder. Let Gradle sync.
3. Build → Build Bundle(s) / APK(s) → Build APK(s).
4. APK: `app/build/outputs/apk/debug/app-debug.apk`. Copy it to the head unit
   (USB stick or ADB) and install it. Allow "install unknown apps".
5. On first launch, allow the car permissions if asked.

## Notes / limits
- A rear output that only *mirrors* the main screen is not a separate display, so
  rear mode won't turn on. That's intended, because the driver can see a mirrored screen.
- The rear screen plays while CarTube is open on the main screen. If you switch the
  main screen to Maps, Android may hide the rear player.
- Sign in to YouTube in the main screen while parked if you want your playlists.
