# Releasing Cirrus

Tagging `vX.Y.Z` builds a signed APK and a desktop package for each platform, verifies the APK's
signature, and publishes everything to GitHub Releases with a `.sha256` alongside each file.
Everything below is the one-time setup that makes that work, plus the per-release checklist.

The workflow is four jobs: `version` checks the tag against both modules before anything compiles,
`android` and `desktop` build in parallel, and `publish` collects their artifacts into one release.
A failure in any build job means nothing is published — there is no half-release where the APK
shipped and the DMG did not.

## Native packages

The signing key belongs to the Android distribution. Desktop packages are unsigned and the
macOS DMG is not notarized. macOS and Windows can show trust warnings. Keep this explicit in
release notes. The workflow publishes a SHA-256 checksum for every download. A checksum on
the same release verifies file integrity but cannot independently establish publisher identity.

`jpackage` builds one OS and architecture at a time. GitHub Actions uses an Apple Silicon runner
for the DMG, Windows x64 for the MSI and Linux x64 for the DEB. The DMG includes an arm64 JVM.
Intel Mac users need a local build on their own architecture.

## The signing key

Android identifies an app by its signing certificate. Users can only upgrade in place if every
release is signed with the same key, so **losing this keystore means every installed copy is
orphaned** — they would have to uninstall and reinstall, losing their conversations. Back it up
somewhere you would still have it if this machine died.

**For a new distribution only**, generate a key once. Keep the existing Cirrus release key for upgrades.

```bash
mkdir -p keystore
keytool -genkeypair -v \
  -keystore keystore/release.jks \
  -alias cirrus \
  -keyalg RSA -keysize 4096 \
  -validity 10000 \
  -dname "CN=Cirrus, O=klaibercore, C=DE"
```

`keystore/` and `keystore.properties` are both gitignored. Do not move them out of the ignore
list, and do not paste the passwords into an issue, a commit message or a model prompt.

### Building a signed release locally

Create `keystore.properties` in the repository root:

```properties
storeFile=keystore/release.jks
storePassword=…
keyAlias=cirrus
keyPassword=…
```

Then:

```bash
./gradlew :app:assembleRelease
```

Without that file — or without the equivalent environment variables — the release build still
runs, it just comes out unsigned. That is deliberate: cloning the repo and building release
should not require secrets you do not have.

## GitHub Actions secrets

Set these four under **Settings → Secrets and variables → Actions**:

| Secret | Value |
|---|---|
| `KEYSTORE_BASE64` | `base64 -i keystore/release.jks` (one line, no wrapping) |
| `KEYSTORE_PASSWORD` | the `-storepass` value |
| `KEY_ALIAS` | `cirrus` |
| `KEY_PASSWORD` | the key password |

On macOS, `base64 -i file` emits a single line. On Linux use `base64 -w0`. A wrapped value
decodes to a corrupt keystore; the workflow runs `keytool -list` immediately after decoding to
catch that early rather than 20 minutes later in the signing task.

```bash
gh secret set KEYSTORE_BASE64 < <(base64 -i keystore/release.jks)
gh secret set KEYSTORE_PASSWORD
gh secret set KEY_ALIAS
gh secret set KEY_PASSWORD
```

## Cutting a release

1. Increase `versionCode` and update `versionName` in `app/build.gradle.kts`. Set the same
   version string in `desktop/build.gradle.kts`. The tag must match both modules.
2. Add the version and date to [CHANGELOG.md](../CHANGELOG.md). The release workflow takes
   the public notes from this section. Keep links at the bottom in sync.
3. Add `changelogs/<versionCode>.txt` to both locales in [Fastlane](../fastlane/metadata/android).
   Capture and review the [gallery](screenshots/README.md). Run `python3 scripts/check_metadata.py`.
4. Run both test suites, Android lint, the debug and test APK builds and the GitHub emulator
   journeys. Review the macOS gallery, merge through CI, then tag the tested merge commit.

```bash
git switch main
git pull --ff-only
git tag -a v2.5.1 -m "Cirrus 2.5.1"
git push origin refs/tags/v2.5.1
```

Check the [release workflow](https://github.com/klaibercore/cirrus/actions/workflows/release.yml).
It builds and tests on each platform and publishes after every package and checksum is present.
The standard Android app is `dev.klaiber.cirrus`. Merge stable fixes into
`release/android-fieldnote` separately. Keep its distinct ID, styling and Android-only workflow.
A tag such as `fieldnote-v2.5.1` on that branch creates a prerelease with its own APK.

## Verifying a published release

Use the GitHub CLI to download the assets into a fresh directory. On Linux, run these checks
with `apksigner` from the Android SDK build tools on the path.

```bash
gh release download v2.5.1 --repo klaibercore/cirrus
sha256sum -c ./*.sha256
apksigner verify --print-certs cirrus-2.5.1-release.apk
```

On macOS, use `shasum -a 256 -c ./*.sha256`. On Windows, compare
`Get-FileHash .\cirrus-2.5.1-windows-x64.msi -Algorithm SHA256` with the matching checksum.
Confirm the APK package ID and version, and compare its signer to an earlier trusted APK.
Verify the release is marked latest after publishing any Fieldnote prerelease.

## F-Droid and portfolio

Pin the [Android recipe](https://github.com/klaibercore/fdroid-cirrus-metadata) to the commit
behind the stable tag. Follow that repository's lint, scan and unsigned build instructions.
Publishing the recipe and Fastlane data does not submit an application to F-Droid. Keep
the F-Droid badge out of the README until a listing exists.

Update the [portfolio project](https://klaibercore.github.io/portfolio/projects/cirrus/) with
the release, screenshots and accurate test coverage. Verify the live gallery and download links.
