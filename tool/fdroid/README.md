# Delivering Roam

## Release

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`, add
   `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, and merge to `main`.
2. Tag the merge: `git tag -a vX.Y.Z -m 'Roam X.Y.Z' && git push origin vX.Y.Z`. The tag must equal `versionName`;
   CI refuses a mismatch.
3. `.github/workflows/android.yml` runs the unit tests and lint, builds the release APK, signs it with
   `ROAM_KEYSTORE_B64` / `ROAM_KEYSTORE_PASSWORD` (alias `roam`), checks the certificate
   (`e9d6c0ee…42fa`) and attaches `roam-X.Y.Z.apk` to the GitHub release.

The signing key is backed up outside GitHub in PetalNet's secrets store.
Never rotate it: F-Droid clients refuse updates signed by another key.

## PetalNet F-Droid repo (fdroid.petalcat.dev)

`import_roam.py` runs on the repo host as the repo's owner from a systemd timer every 15 minutes.
It lists PetalNet/roam's releases, verifies each new APK's signer, package and version against its
tag, hard-links it into `repo/` as `dev.petalnet.roam_<code>.apk` without overwriting, runs the
repo's own `fdroid update` and checks the index. It reads its paths from `ROAM_FDROID_STORE`,
`ROAM_BUILD_TOOLS`, `ROAM_JDK` and `ROAM_FDROID_LOCK`; the lock is the one every other importer for
that repo takes, so only one runs `fdroid update` at a time. `--check` verifies without publishing.
`dev.petalnet.roam.lab.yml` is that repo's `metadata/dev.petalnet.roam.yml`. The host-side install
(unit files and paths) is documented with the lab's infrastructure, not here.

## Official F-Droid

`dev.petalnet.roam.fdroiddata.yml` is the `metadata/dev.petalnet.roam.yml` for
[fdroiddata](https://gitlab.com/fdroid/fdroiddata). F-Droid builds the tag from source and, because
`Binaries` is set, publishes our signed APK only if its own unsigned build matches it byte for byte
(reproducible builds). Two clean builds at different paths with JDK 17 and JDK 21 produced identical
unsigned APKs. Store text and screenshots come from `fastlane/` at the tagged commit.
