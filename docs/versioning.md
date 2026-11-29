# Versioning

HiPDA Next uses [Semantic Versioning](https://semver.org): `MAJOR.MINOR.PATCH`, with the git commit added as build metadata. Decided by the owner on 2026-11-29. The rebranded app starts again at `0.1.0`; the old numbering (5.0.05 and before) is not continued.

## Where the version comes from

| What | Where | Example |
| --- | --- | --- |
| The version | `version.properties` at the repository root, the only place to edit | `version=0.1.0` |
| `versionName` | The version plus `+` and the short commit hash, added by `hipda/build.gradle` | `0.1.0+dbcf434` |
| `versionCode` | `MAJOR × 10000 + MINOR × 100 + PATCH`, computed by `hipda/build.gradle` | `100` |
| `BuildConfig.GIT_COMMIT`, `BuildConfig.COMMIT_DATE` | The commit and its date, from git | `dbcf434`, `2026-11-29` |

The commit is the one checked out when the app was built, so every APK says which commit it was cut from. It does not change the version's order: `0.1.0+aaaaaaa` and `0.1.0+bbbbbbb` are the same version, built from different commits. The date is the commit's, not the build time, so every build of a commit is identical. Building outside a git checkout gives `unknown` for both.

MINOR and PATCH run from 0 to 99, so `versionCode` always grows with the version. The build fails on anything that isn't `MAJOR.MINOR.PATCH` or on a number out of range.

## When to bump

Change `version.properties` in the pull request that should ship as a new version:

- **PATCH** for fixes only, for example `0.1.0` → `0.1.1`.
- **MINOR** for new features or visible changes, for example `0.1.1` → `0.2.0`.
- **MAJOR** for `1.0.0`, the first release the owner calls stable. While the major version is 0, anything may still change.

## Releases

Tag each release commit `vMAJOR.MINOR.PATCH`, matching `version.properties`. Building releases from tags with GitHub Actions is still to do (issue #6); the workflow should read the version from the same file.

## Where the version shows

- The About screen (关于HiPDA Next): the version and its code, then the commit, its date, and "debug" on debug builds.
- The settings entry for About, error reports and the forum user agent: the full `versionName`, commit included.
- `UpgradeMigration` compares the stored and current versions without the commit, to show the release notes after an upgrade. Its one-off move to the 4d4y domain applies only to installs from the old numbering before 5.0.03.

## Installing over the old numbering

Android refuses to install a lower `versionCode` over a higher one. Builds with the old numbering have `versionCode` 5005, above `0.1.0`'s 100. A device with an old build needs that app uninstalled before installing a 0.x build, which removes its login and settings. For debug builds over adb, `adb install -r -d` allows the downgrade instead.
