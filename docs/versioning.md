# Versioning

HiPDA Next's releases are numbered with whole numbers, 1, 2, 3, as Chrome's are: each release is the previous one plus 1. Decided by the owner on 2026-12-02. It replaces the `MAJOR.MINOR` numbering decided on 2026-11-29, under which v0.1 was released; the release after v0.1 is 1. The old numbering (5.0.05 and before) is not continued.

## Where the version comes from

| What | Where | Example |
| --- | --- | --- |
| The version | `version.properties` at the repository root: the latest release, 0 before release 1. The Release workflow raises it | `version=1` |
| The build number | The number of commits on master (`git rev-list --count HEAD`), counted by `hipda/build.gradle` | `1350` |
| `versionCode` | The build number | `1350` |
| `versionName` | A release build: the version, `+` and the short commit. Any other build: the next version, its channel and the build number, then the commit | `1+dbcf434`, `2-alpha.1360+abc1234`, `2-dev.1361+def5678` |
| `BuildConfig.CHANNEL` | `release` from the Release workflow and `alpha` from master's alpha job (both pass `-PreleaseChannel`); `dev` for every other build | `alpha` |
| `BuildConfig.GIT_COMMIT`, `BuildConfig.COMMIT_DATE` | The commit and its date, from git | `dbcf434`, `2026-11-29` |

The commit is the one checked out when the app was built, so every APK says which commit it was cut from. The date is the commit's, not the build time, so every build of a commit is identical. Building outside a git checkout gives `unknown` for both, and build number 1.

Master's history is linear (pull requests are squash-merged, and rebase merging is off), so the build number grows with every commit, and each build's `versionCode` is higher than every earlier build's. Android refuses to install a lower `versionCode` over a higher one, so no build can replace a newer one, whichever channel it came from. A shallow git checkout counts only the commits it fetched, so CI fetches the whole history, and release and alpha builds fail on a shallow checkout.

The build also fails if `version.properties` isn't a whole number, on a release build of version 0, and on an unknown channel.

## Releases

The Release workflow, `.github/workflows/release.yml`, makes every release and raises the version; don't edit `version.properties` by hand.

1. **The release notes come from pull request titles.** Every pull request's title is a [Conventional Commits](https://www.conventionalcommits.org/) type and a Chinese description, and becomes its squash-merge commit subject (CLAUDE.md). The `feat:` and `fix:` ones, the changes a user notices, are the release notes:
   - `feat: 增加夜间模式 (#91)` becomes `+ 增加夜间模式` in the app's 更新记录, and `fix: …` becomes `X …`; features come first, then fixes, oldest first;
   - on the GitHub Release, each line links its pull request and the issues it closes (`Closes #12` in the description), with a link comparing the release to the previous one.

   Other types (`refactor:`, `test:`, `ci:`, `build:`, `docs:`, `chore:` and so on) stay out. To word the notes by hand, for example to drop a change that was reverted later, add a section for the new version at the top of `hipda/src/main/assets/release-notes.txt` in a pull request before releasing: a line `vN`, then `+` and `X` lines. That section is used as it is.
2. **Run the Release workflow** on master, from the Actions tab or with `gh workflow run release.yml`. It releases the next number, so there is nothing to choose: a big change shows in the notes, not in the number.

The workflow then:

- checks that the Build workflow passed on master's current commit;
- works out the version and the notes (`scripts/release-version.py`), and commits the new `version.properties` and the notes' section in `release-notes.txt` to master as `chore: 发布 vN`;
- builds the minified release APK with the release key (`-PreleaseChannel=release`), and checks its signature, `versionCode` (the commit count) and `versionName`;
- pushes that commit and a `vN` tag together, and publishes a GitHub Release `vN` marked Latest. The release holds `hipda-next-N.apk`, its SHA-256 checksum, the notes, `update.json`, the manifest the app's 正式版 channel reads ([update channels](update-channels.md)), and `hipda-next-N-mapping.txt`, R8's mapping for reading this build's crash reports ([feedback](feedback.md)).

Tick **Dry run** to do all of that except the commit, tag and release: the APK and the notes are kept as a workflow artifact for 14 days, and the run's summary shows the notes. A release with no `feat:` or `fix:` pull request and no hand-written section stops, as there is nothing user-visible to ship; a dry run only warns.

If master gains a commit while the workflow runs, the push is refused and nothing is published; run the workflow again. If only creating the release fails, after the tag was pushed, create it from the tag by hand with `gh release create`: running the workflow again would release the next version.

GitHub doesn't start workflows for a push made with a workflow's own token, so the `chore: 发布 vN` commit gets no Build run or alpha build. It changes only `version.properties` and `release-notes.txt`.

### Alpha builds

Every push to master publishes an alpha build once the build, tests and lint pass: the `alpha` job in `.github/workflows/build.yml`.

- **Where:**
  - the rolling `alpha` pre-release on the Releases page. There is only one: each build moves the `alpha` tag to its commit and replaces the release's `hipda-next-alpha.apk` and `update.json`, the manifest the app's 测试版 channel reads ([update channels](update-channels.md)). It is never marked Latest. Its page lists the commits since the latest release.
  - a workflow artifact named `alpha-<commit>` (for example `alpha-87a1ac4`), on that Build run's page under Actions, for an earlier build. GitHub serves artifacts as zip files, and only to signed-in users. `gh run download -n alpha-<commit>` fetches and unzips one.
- **What:** the release build, minified, as `hipda-next-alpha-<commit>.apk`. Inside the app its version is a build of the next release, for example `2-alpha.1360`, and the About screen says 测试版. Its `versionCode` is higher than any earlier build's, so it installs over earlier alpha builds and releases, and the next release installs over it.
- **How long:** the `alpha` release keeps only the newest build; the artifacts last 14 days, like the Build workflow's others. Each alpha build's R8 mapping is kept for 90 days as the artifact `mapping-<commit>`, for reading its crash reports ([feedback](feedback.md)).
- **Signing:** with the app's release key, so each alpha build installs over the last, and over a release, and keeps the login. A debug build or an old 5.0.x build has a different signature, so it has to be uninstalled before the first alpha build is installed.

The release key is a PKCS12 keystore with the alias `hipda-next`, which the same password protects. The alpha job and the Release workflow read it from two repository secrets:
- `RELEASE_KEYSTORE_BASE64`: the keystore, base64-encoded;
- `RELEASE_KEYSTORE_PASSWORD`: its password.

The owner keeps the keystore and its password backed up outside the repository. A lost key means users have to uninstall to move to a build signed with a new one.

To sign a release build locally, set `RELEASE_KEYSTORE` to the keystore's path and `RELEASE_KEYSTORE_PASSWORD` before `./gradlew :hipda:assembleRelease`. Without them, the release APK is unsigned.

## Where the version shows

- The About screen (关于HiPDA Next): the version and its code (the build number), then the commit, its date, 测试版 on alpha builds or 开发版 on dev builds, and "debug" on debug builds.
- The settings entry for About, error reports and the forum user agent: the full `versionName`, commit included.
- `UpgradeMigration` shows the release notes after an upgrade to a newer release: it compares the stored and current versions without the commit, and only versions made of numbers and dots count, so alpha and dev builds never show them. Its one-off move to the 4d4y domain applies only to installs from the old numbering before 5.0.03. On the first start after an install or upgrade it also deletes the old search screen's saved queries, the `saved_historty` preferences file, which nothing has read since that screen was removed, and the removed 头像显示 and 屏幕方向 settings (`PERF_AVATAR_LOAD_TYPE`, `PERF_SCREEN_ORIENTATION`).

## Installing over the old numbering

Android refuses to install a lower `versionCode` over a higher one. Builds with the old numbering have `versionCode` 5005, above v0.1's 1 and above today's build numbers (about 1,350 in December 2026). A device with an old build needs that app uninstalled first, which removes its login and settings. For debug builds over adb, `adb install -r -d` allows the downgrade instead.
