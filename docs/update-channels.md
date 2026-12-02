# In-app updates and release channels

Design for updating HiPDA Next from inside the app, with a stable channel and an alpha channel. Status: proposed, not built. The owner's decisions of 2026-12-02 are marked **Decided**; the rest is the proposed way to carry them out. It replaces the update check removed in #21 (D2 in the [layering plan](architecture-layering-plan.md)), which downloaded from the original author's coding.net address.

## Channels

| Channel | In the app | Source | Who gets it |
| --- | --- | --- | --- |
| Release | 正式版 | The latest GitHub Release `vX.Y`, made by the Release workflow ([versioning](versioning.md#releases)) | Everyone; the default |
| Alpha | 测试版 | One pre-release tagged `alpha`, replaced by every push to master | Users who opt in |

**Decided:** alpha builds are published as a single rolling pre-release. A public GitHub Release always has a tag (only drafts don't, and only people with write access can see drafts), so the alpha channel uses one tag, `alpha`, which each master build moves to its commit. Nothing accumulates: there is one `alpha` entry on the Releases page, never marked Latest. The `alpha-<commit>` workflow artifact stays as it is.

**Decided:** everything is hosted on GitHub for now, although GitHub is slow or blocked for many users in mainland China. The app keeps the channel addresses in one place, so a mirror can be added later.

## Identifying a build

Every alpha build after v0.1 has the same `versionCode` (1) as v0.1, so the version alone can't say which build is newer. Each build therefore gets a **build number**: the number of commits on master at that build (`git rev-list --count HEAD`).

- Master's history is linear (pull requests are squash-merged, and rebase merging is off), so the number only grows.
- `hipda/build.gradle` adds it as `BuildConfig.BUILD_NUMBER`. The About screen shows it next to the version, for example `0.2+abc1234 (build 240)`.
- CI checkouts that build an APK fetch the whole history (`fetch-depth: 0`); a shallow checkout would count 1.
- `versionCode` and `versionName` stay as they are. Android refuses only a *lower* `versionCode`, and an update to a higher build never has a lower one: an alpha build carries the latest release's version, and the release commit (`chore: 发布 vX.Y`) raises it.

## The update manifest

Each channel's release carries a small `update.json` next to its APK. The app reads it from a fixed address, which GitHub redirects to the right release, with no API call and no login:

- Release: `https://github.com/lichader/hipda-next/releases/latest/download/update.json`
- Alpha: `https://github.com/lichader/hipda-next/releases/download/alpha/update.json`

```json
{
  "channel": "alpha",
  "version": "0.2",
  "versionCode": 2,
  "build": 240,
  "commit": "abc1234",
  "date": "2026-12-10",
  "apk": "hipda-next-alpha.apk",
  "size": 4784870,
  "sha256": "8d6208ec…",
  "notes": [
    { "build": 240, "text": "X 修复图片错误" },
    { "build": 236, "text": "+ 增加夜间模式" }
  ]
}
```

- `apk` is a file in the same release; its address is the manifest's with the file name replaced.
- `notes` for the release channel are that version's 更新记录 lines. For the alpha channel they are the subjects of every commit since the latest release, newest first, so testers see internal changes too; the app shows only those newer than the installed build.

## Pipeline changes

- **Build workflow, alpha job** (each push to master): build as now, then
  - write `update.json` (channel `alpha`);
  - move the `alpha` tag to the commit, create the `alpha` pre-release the first time and edit it afterwards (title `Alpha 0.2 build 240`, notes listing the commits since the latest release), and replace its two files, `hipda-next-alpha.apk` and `update.json`;
  - the job needs `contents: write` again. The workflow's existing concurrency group already cancels an older master run when a newer push arrives, so two runs never move the tag at once.
- **Release workflow:** also attach `update.json` (channel `release`) to the new release. v0.1 gets one added by hand, so the release channel works before v0.2.

## The app

- **Settings:**
  - 更新渠道: 正式版 or 测试版;
  - 自动检查更新: on by default;
  - 检查更新: shows the installed version and build.
- **Checking** (**Decided:** daily and manual): a daily WorkManager job with a network constraint, which shows a notification when an update exists, and the manual 检查更新. An update exists when the channel's `build` is higher than `BuildConfig.BUILD_NUMBER`; the same rule works for both channels.
- **Installing** (**Decided:** inside the app):
  1. Show the version, size and notes, with a 下载并安装 button.
  2. Download the APK with a plain OkHttp client (no forum cookies) into the app's cache.
  3. Check its size and SHA-256 against the manifest, and that it is `com.lichader.hipdanext` signed with the app's own certificate. Android refuses an update signed with another key anyway; checking first gives a clear error.
  4. Install it through a `PackageInstaller` session. This needs the `REQUEST_INSTALL_PACKAGES` permission. If the user hasn't allowed HiPDA Next to install apps (`canRequestPackageInstalls()`), the app opens that system setting first. Android asks the user to confirm each install. From Android 12, an app that installed its own last update can ask to skip that confirmation; that can come later.
- **Switching channels:**
  - from release to alpha, the next check offers the newest alpha;
  - from alpha to release, the app waits for a release with a higher build number than the installed alpha, instead of offering an older build that could leave a database newer than its code understands.
- **Debug builds** skip all of this: they are signed with a different key, so no update can install over them.

## Phases

Each phase is its own pull request and can be checked on its own.

1. **Pipeline:** build number, the rolling `alpha` pre-release, and `update.json` for both channels (plus v0.1's). Check: the files download from the fixed addresses, and a build's number matches its commit count.
2. **Checking:** the settings, the daily job, the manual check and its notification, without installing. Check: on the emulator, a build with an older number is offered the newest alpha.
3. **Installing:** download, verification and `PackageInstaller`. Check: on the emulator, an older alpha updates itself to the newest and keeps its login.

## Open points

- A mirror reachable from mainland China, if users report that updates fail.
- Whether the alpha channel should also show the checksum and commit link for testers.
