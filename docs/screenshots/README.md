# Capture the Cirrus gallery

The screenshots come from the Android and desktop apps running against synthetic project
files and conversations. The example is a photo walk at blue hour. It has a brief, a CSS
palette and a small website. No personal data, provider key, Spotify account or inference
credits are required. Never take a screenshot of a chat protected by Focus.

## Run on GitHub

Open [App screenshots](https://github.com/klaibercore/cirrus/actions/workflows/screenshots.yml)
and choose **Run workflow** on the revision to capture. A push to a branch under
`qa/screenshots/` also starts a run. The workflow has read-only repository access. Download
the artifacts within 14 days.

| Artifact | Source | Coverage |
|---|---|---|
| `macos-gallery` | GitHub macOS runner, 2400 × 1760 | Compose app content without OS window borders, using the release UI and test data |
| `android-gallery-35` | Android 15 emulator, 1080 × 2160 | Phone screens for publication |
| `android-gallery-29` | Android 10 emulator, 1080 × 2160 | The same journey on the oldest supported Android release |
| `macos-tests` | JDK 17 | Desktop JVM test report |

The macOS job also builds the DMG. The desktop test uses a mock stream to suggest a
volume change in Music, captures the review step and cancels. Android checks the HTTP
warning, Modal URL normalization, Focus protection, file menus, unsaved edits, preview
start and stop, and receiving a share while editing the workspace. Compare the full test
results before using a capture. Failed runs also upload partial galleries for diagnosis.

## Reproduce locally

Use JDK 17 and the [build prerequisites](../../README.md#building). The desktop command
writes PNGs in the directory you supply. Without the environment variable, the off-screen
gallery test skips rendering while the interaction tests still run.

```bash
CIRRUS_CAPTURE_DIR="$PWD/build/gallery" ./gradlew :desktop:test
```

For Android, boot a **fresh, disposable emulator** with the matching API image, a Pixel 6
profile and animations disabled. Select it with `ANDROID_SERIAL` if you have multiple
devices. The script sets the display size, density and demo status bar. It refuses physical
devices and emulators with Cirrus Debug installed. Discard the AVD after capture.

```bash
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
bash docs/screenshots/android.sh
```

The test seeds a new profile and writes `app/build/gallery/`. It requires the standard
application ID. The separate Fieldnote edition uses a different package.

## Publish reviewed files

Copy unmodified captures from the same passing run. Put `chat.png`, `providers.png`,
`workspace.png` and `music.png` in [macos/](macos/). Use the following order in
[phoneScreenshots](../../fastlane/metadata/android/en-US/images/phoneScreenshots/).

| File | Android capture |
|---|---|
| 1.png | chat.png |
| 2.png | providers.png |
| 3.png | workspace.png |
| 4.png | welcome.png |
| 5.png | focus.png |
| 6.png | code.png |
| 7.png | conversations.png |
| 8.png | settings.png |

Check titles, model names, line wrapping, the bottom action bar and the absence of private
data. Update the [portfolio](https://github.com/klaibercore/portfolio) with the matching
captures, alt text and release links. The listing uses English screenshots because the app
interface is currently in English. German copy is in `fastlane/metadata/android/de-DE`.

## Regenerate icons and banners

The two paths and colors in [CirrusMark.kt](../../shared/src/main/kotlin/dev/klaiber/cirrus/ui/CirrusMark.kt)
are the source for Android, desktop and store icons. Keep the Android plate in
`values/colors.xml` in sync. The [banner](../artwork/banner.html) sets the mark and bundled
Nunito over the original blue-hour artwork. No remote font or image is loaded.

Run from the repository root with Node 24, sharp and Playwright installed outside the project.
Point `CHROMIUM_BIN` at a local Chromium executable or install the matching Playwright browser.

```bash
tools=$(mktemp -d)
npm install --prefix "$tools" sharp@0.35.5 playwright@1.62.1
export NODE_PATH="$tools/node_modules"
"$tools/node_modules/.bin/playwright" install chromium
node docs/artwork/icons.cjs
node docs/artwork/render.cjs
python3 scripts/check_metadata.py
```

Inspect the [README banner](../artwork/cirrus.jpg), the [social preview](../../.github/social-preview.jpg)
and the [feature graphic](../../fastlane/metadata/android/en-US/images/featureGraphic.png).
GitHub's repository social card is a separate setting. Committing the preview file alone
does not change that setting. The offline check verifies localized lengths, the current
version code, PNG integrity, native icon sizes and local documentation links.
