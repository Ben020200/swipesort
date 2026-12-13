# SwipeSort

Sort the photos on your Android phone with Tinder-style swipes.

| Swipe | Action |
|---|---|
| → right | **Keep**: nothing changes, the photo is just marked as sorted |
| ← left | **Delete**: queued for the system trash ("Recently deleted") |
| ↑ up | **Album A**: queued to be moved into your first album |
| ↓ down | **Album B**: queued to be moved into your second album |

Tap a card for fullscreen with pinch and double-tap zoom. The buttons under the card do the same as the swipes.

Nothing on the phone changes until you tap **Finish session**. Then you:

1. Review every photo you swiped left. Tap one to keep it after all.
2. Confirm **one** system dialog that allows moving the album photos.
3. Confirm **one** system dialog that moves the deleted photos to the system trash, where they can still be restored.

If you cancel a dialog, those photos stay queued for the next session. Every swipe is saved right away, so
killing the app loses nothing.

> **Google Photos:** deleting a photo on the device may **not** delete the copy backed up to Google Photos.
> Check Google Photos separately.

**Privacy:** the app has no internet permission. Nothing leaves your phone.

Requires Android 11 (API 30) or newer. UI in English and German, following the system language.

---

## For friends: installing the APK (sideloading)

1. Get the file `SwipeSort-x.y.z.apk` onto your phone, e.g. via a messenger, email, USB or Google Drive.
2. Tap the file (in the Files app or the Downloads notification).
3. Android will say that installing apps from this source isn't allowed. Tap **Settings**, turn on
   **Allow from this source** for the app you opened the APK with (e.g. Files, Chrome, WhatsApp), then go back.
4. Tap **Install**. If Google Play Protect warns about an unknown app, choose **More details → Install anyway**.
   (It warns because the app isn't from the Play Store.)
5. Open **SwipeSort** and allow access to **all photos**. "Select photos" isn't enough to sort the whole library.

**Updating:** install the newer APK the same way. Your progress is kept, as long as the APK is signed with the
same key (see below). **Uninstalling** deletes the app's sorting history, but never your photos.

Tip: once installed, you can switch "Allow from this source" off again.

---

## For the developer: building

### Requirements

- JDK 17 or newer (21 recommended)
- Android SDK with **platform android-37.2** (compileSdk 37, minor level 2) and build-tools 37.
  Android Studio installs these automatically. With command-line tools:
  ```sh
  sdkmanager "platforms;android-37.2" "build-tools;37.0.0" "platform-tools"
  ```
- Create `local.properties` with `sdk.dir=/path/to/Android/sdk`, or set `ANDROID_HOME`.

Versions: AGP 9.5, Gradle 9.9 (via the wrapper), Kotlin 2.4, Compose BOM 2026.12, Room 2.8, Coil 3.

### Debug build

```sh
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest      # unit tests
./gradlew installDebug           # install on a connected phone (USB debugging on)
```

The debug build has the id `app.swipesort.debug`, so it can sit next to the release build.

### Signed release APK

1. **Create a signing key, once.** Keep the file and passwords safe and **never** lose them. Updates must be
   signed with the same key, or your friends have to uninstall first and lose their sorting progress.
   ```sh
   keytool -genkeypair -v -keystore swipesort-release.jks -alias swipesort \
     -keyalg RSA -keysize 4096 -validity 10000
   ```
2. **Create `keystore.properties`** in the project root. It's git-ignored, as are `*.jks` files:
   ```properties
   storeFile=swipesort-release.jks
   storePassword=YOUR_STORE_PASSWORD
   keyAlias=swipesort
   keyPassword=YOUR_KEY_PASSWORD
   ```
   `storeFile` is relative to the project root, or an absolute path.
3. **Build:**
   ```sh
   ./gradlew assembleRelease
   ```
   The result is `app/build/outputs/apk/release/app-release.apk` (about 3 MB, minified with R8).
4. **Verify the signature (optional):**
   ```sh
   $ANDROID_HOME/build-tools/37.0.0/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
   ```
5. Rename it to e.g. `SwipeSort-0.1.0.apk` and share it. For each new release, raise `versionCode` and
   `versionName` in `app/build.gradle.kts`.

Without `keystore.properties`, `assembleRelease` produces an unsigned APK that can't be installed.

In Android Studio: **Build → Generate Signed App Bundle / APK → APK** works too. Use the same keystore.

### Building in GitHub Actions

`.github/workflows/release-apk.yml` runs the unit tests and builds the release APK on every push to `main`
and on every pull request. The APK is attached to the run under **Actions → (run) → Artifacts**.

**One-time setup: signing secrets.** Without these secrets, CI builds an *unsigned* APK that can't be installed.
In the repo, open **Settings → Secrets and variables → Actions → New repository secret** and add:

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | the keystore file as Base64: `base64 -w0 swipesort-release.jks` (macOS: `base64 -i swipesort-release.jks`) |
| `KEYSTORE_PASSWORD` | the store password |
| `KEY_ALIAS` | the key alias, e.g. `swipesort` |
| `KEY_PASSWORD` | the key password |

Use the **same** keystore as for local builds, so CI and local APKs can update each other.

**Publishing a release:**
1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, e.g. `versionName = "0.2.0"`, and push.
2. Tag that commit with the same version and push the tag:
   ```sh
   git tag v0.2.0
   git push origin v0.2.0
   ```
3. CI builds the signed APK and creates a GitHub Release `v0.2.0` with `SwipeSort-v0.2.0.apk` attached.
   Send your friends the release link.

The tag build fails on purpose if the tag doesn't match `versionName`, or if the signing secrets are missing.

### Install via USB (adb)

```sh
adb install -r app/build/outputs/apk/release/app-release.apk
```

---

## How it works

### Architecture

MVVM + repositories, manual dependency injection (`AppContainer`).

```
ui/          Compose screens + ViewModels (permission, swipe, review, settings)
domain/      Pure Kotlin logic, unit-tested on the JVM
  StackBuilder     ordering (oldest first) and exclusions
  DecisionEngine   swipe → persisted decision, rescue
  SessionApplier   end-of-session batches, cancelled dialogs, vanished items
  SwipeGeometry    thresholds, fling, rotation
  NameCollision    "_1" suffixes
data/        Android side
  MediaRepository     MediaStore queries, moves, write/trash requests
  RoomDecisionStore   Room (decisions table)
  SettingsRepository  DataStore (albums, session start, first-run flag)
```

### Photo source

- `MediaStore.Images` on the aggregated `external` volume: internal storage **and SD cards**, every folder
  (Camera, Screenshots, WhatsApp, Downloads, …). Images only.
- Trashed and pending items are excluded by MediaStore's defaults (API 30+).
- Already decided photos (any decision in Room) and photos inside the two album folders are excluded.
- Order: oldest first by `DATE_TAKEN`, falling back to `DATE_MODIFIED`, then `DATE_ADDED`, with the id as a
  tie-breaker.
- **Large libraries:** an index of only 6 small columns is read in pages of 2,000 rows (keyset paging on
  `_ID`), then sorted in memory (~50 bytes per photo, so 100k photos ≈ 5 MB). Full details are loaded 30 at a
  time just ahead of the top card. The next 3 images are preloaded into Coil's memory cache at screen size.
- Corrupt or unreadable images are skipped (logged with tag `SwipeSort`). They come back on the next launch
  in case it was a temporary problem.
- Huge images are decoded downsampled to screen size (card) or 2× screen size (fullscreen zoom).

### Decisions & persistence

Room table `decisions`: MediaStore id (primary key), decision (KEEP/TRASH/MOVE), status (PENDING/DONE),
timestamps, size, URI, source and target path. Every swipe is written immediately. On launch, the pending
queues are simply the PENDING rows.

### Moving into albums

- A move changes the item's `RELATIVE_PATH` through `ContentResolver.update`. MediaStore moves the file on
  disk: no copy, no duplicate. Google Photos then shows it in that device folder.
- Write access to other apps' photos comes from **one** `MediaStore.createWriteRequest` dialog for all moves.
- On a name collision, `_1`, `_2`, … is added before the extension.
- A photo on the SD card moves into the album folder **on the SD card**. Android doesn't let apps move
  media between volumes, so Google Photos shows both folders under the same name.
- **Exception: photos saved by other apps in `Android/media/<app>/`, such as WhatsApp images.** Android
  refuses to move those ("Changing ownership … not allowed"), because they belong to that app. SwipeSort
  copies them into the album instead, keeping the file name and date. The original then goes to "Recently
  deleted" in the same delete dialog as the left-swiped photos, so in the end only the copy in the album is
  left. If you cancel that dialog, the copy stays and the original remains queued; it isn't copied twice.
  These originals don't count towards "MB freed".
- Android only allows images under `DCIM/` and `Pictures/`. The album picker therefore lists only those folders,
  and new albums are created as `Pictures/<Name>/`. The folder appears with the first moved photo.

### Deleting

- **One** `MediaStore.createTrashRequest` dialog moves all remaining left-swiped photos (plus the originals of
  copied WhatsApp photos, see above) to the system trash.
  Android keeps them there for about 30 days. Nothing is deleted permanently.
- "MB freed" only counts files that are confirmed to be in the trash afterwards.

### Batches

Each system dialog covers up to 1,000 photos. Larger queues show one dialog per 1,000, so the request
stays below Android's IPC size limits.

### Permissions

- API 30–32: `READ_EXTERNAL_STORAGE`. API 33+: `READ_MEDIA_IMAGES`. No `MANAGE_EXTERNAL_STORAGE`.
- Android 14+: "Select photos" (partial access, `READ_MEDIA_VISUAL_USER_SELECTED`) is detected. The app
  explains why full access is needed and links to the app's settings.

### Stats

Shown above the cards: photos **left** to sort · sorted **this session** · sorted **in total** · **MB freed**.
A session starts when the previous one is finished.

## Known limitations

- Tested end to end on an Android 11 emulator: permission denial and the settings link, swiping, buttons,
  fullscreen, skipping a corrupt JPEG, review and rescue, the write dialog (cancelled, then allowed), a real
  move with a `_1` rename, the trash dialog, a queued photo deleted outside the app, restart, and German UI.
  The Android 13/14 permission paths (`READ_MEDIA_IMAGES`, partial "Select photos" access) are implemented
  but not yet run on a device. Phones from Samsung, Xiaomi and others sometimes behave differently with
  MediaStore, so please report anything odd.
- If you edit a photo in another app after deciding on it, the decision still applies to that MediaStore item.
- A photo restored from "Recently deleted" stays marked as sorted and won't come back into the stack.
