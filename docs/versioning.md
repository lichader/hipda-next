# Versioning

HiPDA Next's version is two numbers, `MAJOR.MINOR`, with the git commit added after `+`. Decided by the owner on 2026-11-29. The rebranded app starts again at `0.1`; the old numbering (5.0.05 and before) is not continued.

## Where the version comes from

| What | Where | Example |
| --- | --- | --- |
| The version | `version.properties` at the repository root, changed by the Release workflow | `version=0.1` |
| `versionName` | The version plus `+` and the short commit hash, added by `hipda/build.gradle` | `0.1+dbcf434` |
| `versionCode` | `MAJOR × 1000 + MINOR`, computed by `hipda/build.gradle` | `1` |
| `BuildConfig.GIT_COMMIT`, `BuildConfig.COMMIT_DATE` | The commit and its date, from git | `dbcf434`, `2026-11-29` |

The commit is the one checked out when the app was built, so every APK says which commit it was cut from. It does not change the version's order: `0.1+aaaaaaa` and `0.1+bbbbbbb` are the same version, built from different commits. The date is the commit's, not the build time, so every build of a commit is identical. Building outside a git checkout gives `unknown` for both.

MINOR runs from 0 to 999, so `versionCode` always grows with the version. The build fails on anything that isn't `MAJOR.MINOR`, on a MINOR above 999, or on `0.0`.

## Releases

The Release workflow, `.github/workflows/release.yml`, makes every release and raises the version; don't edit `version.properties` by hand.

1. **The release notes come from pull request titles.** Every pull request's title is a [Conventional Commits](https://www.conventionalcommits.org/) type and a Chinese description, and becomes its squash-merge commit subject (AGENTS.md). The `feat:` and `fix:` ones, the changes a user notices, are the release notes:
   - `feat: 增加夜间模式 (#91)` becomes `+ 增加夜间模式` in the app's 更新记录, and `fix: …` becomes `X …`; features come first, then fixes, oldest first;
   - on the GitHub Release, each line links its pull request and the issues it closes (`Closes #12` in the description), with a link comparing the release to the previous one.

   Other types (`refactor:`, `test:`, `ci:`, `build:`, `docs:`, `chore:` and so on) stay out. To word the notes by hand, for example to drop a change that was reverted later, add a section for the new version at the top of `hipda/src/main/assets/release-notes.txt` in a pull request before releasing: a line `vMAJOR.MINOR`, then `+` and `X` lines. That section is used as it is.
2. **Run the Release workflow** on master, from the Actions tab or with `gh workflow run release.yml -f bump=minor`. Choose:
   - **minor** for a normal release, fixes or features: `0.1` → `0.2`;
   - **major** for a big step: `0.4` → `1.0`, for example the first release the owner calls stable.

   While `version.properties` holds a version that has never been released, the choice doesn't apply and that version is released as it is. That is how the first release, `0.1`, goes out.

The workflow then:

- checks that the Build workflow passed on master's current commit;
- works out the version and the notes (`scripts/release-version.py`), and commits the new `version.properties` and the notes' section in `release-notes.txt` to master as `chore: 发布 vX.Y`;
- builds the minified release APK with the release key, and checks its signature, `versionCode` and `versionName`;
- pushes that commit and a `vX.Y` tag together, and publishes a GitHub Release `vX.Y` marked Latest. The release holds `hipda-next-X.Y.apk`, its SHA-256 checksum and the notes.

Tick **Dry run** to do all of that except the commit, tag and release: the APK and the notes are kept as a workflow artifact for 14 days, and the run's summary shows the notes. A release with no `feat:` or `fix:` pull request and no hand-written section stops, as there is nothing user-visible to ship; a dry run only warns.

If master gains a commit while the workflow runs, the push is refused and nothing is published; run the workflow again. If only creating the release fails, after the tag was pushed, create it from the tag by hand with `gh release create`: running the workflow again would release the next version.

GitHub doesn't start workflows for a push made with a workflow's own token, so the `chore: 发布 vX.Y` commit gets no Build run or alpha build. It changes only `version.properties` and `release-notes.txt`.

### Alpha builds

Every push to master uploads an alpha build once the build, tests and lint pass: the `alpha` job in `.github/workflows/build.yml`. An alpha build isn't a release: nothing is tagged, and nothing appears on the Releases page.

- **Where:** a workflow artifact named `alpha-<commit>` (for example `alpha-87a1ac4`), on that Build run's page under Actions. GitHub serves artifacts as zip files, and only to signed-in users. `gh run download -n alpha-<commit>` fetches and unzips one.
- **What:** the release build, minified, as `hipda-next-alpha-<commit>.apk`. Inside the app its version is the usual `0.1+<commit>`. After a release, alpha builds carry that release's version and `versionCode`, so they install over it, and the next release installs over them.
- **How long:** 14 days, like the Build workflow's other artifacts.
- **Signing:** with the app's release key, so each alpha build installs over the last, and over a release, and keeps the login. A debug build or an old 5.0.x build has a different signature, so it has to be uninstalled before the first alpha build is installed.

The release key is a PKCS12 keystore with the alias `hipda-next`, which the same password protects. The alpha job and the Release workflow read it from two repository secrets:
- `RELEASE_KEYSTORE_BASE64`: the keystore, base64-encoded;
- `RELEASE_KEYSTORE_PASSWORD`: its password.

The owner keeps the keystore and its password backed up outside the repository. A lost key means users have to uninstall to move to a build signed with a new one.

To sign a release build locally, set `RELEASE_KEYSTORE` to the keystore's path and `RELEASE_KEYSTORE_PASSWORD` before `./gradlew :hipda:assembleRelease`. Without them, the release APK is unsigned.

## Where the version shows

- The About screen (关于HiPDA Next): the version and its code, then the commit, its date, and "debug" on debug builds.
- The settings entry for About, error reports and the forum user agent: the full `versionName`, commit included.
- `UpgradeMigration` compares the stored and current versions without the commit, to show the release notes after an upgrade. Its one-off move to the 4d4y domain applies only to installs from the old numbering before 5.0.03.

## Installing over the old numbering

Android refuses to install a lower `versionCode` over a higher one. Builds with the old numbering have `versionCode` 5005, above `0.1`'s 1. A device with an old build needs that app uninstalled before installing a 0.x build, which removes its login and settings. For debug builds over adb, `adb install -r -d` allows the downgrade instead.
