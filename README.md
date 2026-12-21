# X-Scanner

A fun Android app that scans the WiFi networks and Bluetooth devices around you.

**Screens**
- **Scan:** live lists of WiFi networks and Bluetooth devices.
  - WiFi shows name, MAC, signal, band, channel, security and WiFi 4/5/6/7.
  - Bluetooth shows name, MAC, maker (Apple, Samsung…) and type (AirPods, AirTag/Find My, Tile…).
  - **Classic Bluetooth** (switch at the top of the Bluetooth tab) also finds Android phones while their Bluetooth settings screen is open, plus headphones, speakers and cars in pairing mode, with their real names and device type.
  - Tap any item for a live signal graph.
- **Radar:** everything around you on a sweeping radar.
  - Distance comes from signal strength.
  - The direction of each dot is for show, because a phone can't tell where a signal comes from.
- **Find it** (from any item's detail sheet):
  - Hot/cold mode: it beeps faster as you get closer.
  - Spin scan: hold the phone to your chest and turn around. Your body blocks the signal, which gives a real direction hint.
- **Map:**
  - **Outdoor walk:** walk around with GPS. Every reading is saved with your position. The app marks where each device probably is (where its signal was strongest), and you can pick one device to see its signal along your path. Free OpenStreetMap maps, no API key.
  - **Indoor room:** tap where you're standing on a grid to save the signals at that spot. You get a heat map and an estimated router position.
- **Tools:**
  - **Channels:** WiFi channel chart, plus the best channel for your router.
  - **History:** every device ever seen.
  - **Saved:** export walks and rooms as CSV (Excel) or KML (Google Earth).
  - **Settings:** turn alerts for new devices on or off.

Built with Kotlin and Jetpack Compose. Android 8.0 or newer.

## Get the APK

GitHub Actions builds the APK on every push. You don't need Android Studio.

- **Latest build:** **Actions** tab → newest "Build APK" run → **Artifacts** → `x-scanner-apk` (a zip with the APK inside)
- **Release:** push a tag such as `v0.1`, and the APK is attached to a page under **Releases**. Open that page on your phone to install directly:
  ```
  git tag v0.1
  git push origin v0.1
  ```

To install it, open the APK on your phone and allow "Install unknown apps" for your browser or file manager.

## One-time setup: signing key (so updates install over the old app)

Android only installs an update when it is signed with the same key as the installed app.
A key was made on your PC in the `signing/` folder. Git ignores that folder, so it is never uploaded.

In your GitHub repo, go to **Settings → Secrets and variables → Actions → New repository secret** and add:

| Name               | Value                                          |
|--------------------|------------------------------------------------|
| `KEYSTORE_BASE64`  | the whole content of `signing/KEYSTORE_BASE64.txt` |
| `KEYSTORE_PASSWORD`| the content of `signing/KEYSTORE_PASSWORD.txt`     |

**Back up the `signing/` folder.** If you lose it, you'll have to uninstall the app once before installing builds signed with a new key.

Without these secrets the build still works, but it uses a temporary key that changes on every run.

## Tips

- **WiFi list updates slowly?** Android allows only 4 WiFi scans every 2 minutes.
  To get live updates on your own phone: Settings → About phone → tap "Build number" 7 times → Developer options → turn off **Wi-Fi scan throttling**.
- **Location must be on.** Android hides WiFi results from apps while the Location switch is off.
- **Distances are guesses.** They come from signal strength, and walls make signals weaker.
- **The same phone can show up more than once** in the Bluetooth list, because phones change their Bluetooth MAC address on purpose for privacy.

- **Walks and room maps record only while the app is open on screen.** The screen stays on by itself while recording.

## Roadmap

- [x] Phase 1: WiFi and Bluetooth lists, live signal graph, GitHub APK builds
- [x] Phase 2: radar screen
- [x] Phase 3: walk-and-map (GPS heat dots and estimated device spots), indoor room grid
- [x] Phase 4: hot/cold finder and spin scan, channel chart, history, CSV/KML export, new-device alerts

## Where things are in the code

| Folder | What's inside |
|---|---|
| `scan/` | WiFi and Bluetooth scanners |
| `survey/` | walk/room recording and the "where is the router" estimate |
| `data/` | SQLite database, device history, settings |
| `location/` | GPS |
| `export/` | CSV / KML export |
| `ui/` | all screens |
