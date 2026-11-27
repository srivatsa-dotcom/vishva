# Vishva

3D scanner for Android. Walk around an object or a small room with your phone and Vishva builds a coloured 3D point cloud of it. You can then turn it around in a 3D viewer and export it as a `.ply` file, which opens in Blender, MeshLab and CloudCompare.

Everything happens on the phone. Nothing is uploaded and there are no accounts.

Stack: Kotlin, Jetpack Compose, ARCore (motion tracking + Depth API) and OpenGL ES 2.

## How it works

| File | What it does |
|---|---|
| `ScanRenderer.kt` | Shows the camera feed. About 4 times a second it reads ARCore's depth image, places each depth pixel in world space using the camera pose, takes its colour from the camera image and adds it to the cloud. Phones without the Depth API fall back to ARCore's feature points, which gives sparse scans. |
| `PointCloud.kt` | Stores the points, keeping at most one per 5 mm cube (up to 1M points). Reads and writes binary PLY. |
| `CloudViewer.kt` | Orbit viewer: drag to rotate, pinch to zoom. |
| `MainActivity.kt` | Welcome (first launch), gallery, scan and viewer screens. Also handles export through the share sheet. |
| `Settings.kt` | Settings: scan range, detail level, storage (delete all) and about/privacy. Saved in SharedPreferences. |
| `Theme.kt` | Night-sky look inspired by Vishvamitra's second heaven for Trishanku: colours, serif type, star field, constellation mark. |

## Run it

1. Open the folder in Android Studio, connect an [ARCore-supported phone](https://developers.google.com/ar/devices) and press Run.
2. Or from the command line:

```bash
./gradlew installDebug
```

```bash
./gradlew testDebugUnitTest
```

The unit tests also render every screen to `app/build/screenshots/*.png`, so you can review the UI without a phone.

## Before publishing

1. **Change `applicationId`** in `app/build.gradle.kts` (currently `com.vishva.scanner`). It can never change after your first upload.
2. **Signing:** Build → Generate Signed Bundle → create an upload keystore. Back it up and never commit it (`.gitignore` already excludes `*.jks`). Turn on Play App Signing.
3. **Build:** `./gradlew bundleRelease` writes `app/build/outputs/bundle/release/app-release.aab`. R8 and resource shrinking are already on.
4. **Store graphics:** a 512×512 icon, a 1024×500 feature graphic and at least 2 screenshots. The launcher icon in `res/` is a placeholder.
5. **Play Console answers for this app:**
   - Data safety: *no data collected or shared*. The camera is used on the device only, and exports go wherever the user chooses to send them.
   - App access: no login needed.
   - Content rating: utility, no user-generated content shared in-app.
   - Ads: none.
6. **Privacy policy:** still required because the app uses the camera. Host something like this at a public URL:
   > Vishva uses your camera to build 3D scans. Camera images and scans are processed and stored only on your device. Vishva does not collect, transmit or share any personal data. Scans you export are sent only where you choose. Contact: <your support email>.
7. Run the closed test (12 testers for 14 days) before you apply for production.

Manifest note: the app is marked **AR Required**, so Play shows it only on ARCore phones and installs Google Play Services for AR automatically.

## Not built yet (Scaniverse-level features)

- Mesh output (Poisson reconstruction) and Gaussian splats. Both need native code (C++/NDK) or a server.
- Exporting to glTF/OBJ/USDZ, or sharing through links in the cloud.
- Pose refinement and loop closure. Long scans drift a little.
- Using LiDAR/ToF sensors through Camera2. ARCore's Depth API already uses them on supported phones.
