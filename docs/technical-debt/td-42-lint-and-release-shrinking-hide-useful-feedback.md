# TD-42: Lint and release shrinking hide useful feedback

Category: Build, architecture, and product quality. Status: fixed.

**P2 · Maintenance.** The app disables lint failure and release checks. ProGuard keeps the entire app package, broad AndroidX types, and stale Matisse/Picasso rules, reducing shrinking/optimization and making dependency problems harder to assess. The default non-optimizing ProGuard file also needs migration.

Source: [hipda/build.gradle:21](../../hipda/build.gradle#L21), [proguard-rules.txt](../../hipda/proguard-rules.txt).

**Improve:** Baseline existing lint findings, fail new serious issues, and replace broad keep rules with tested requirements from active libraries. **Verify:** Compare APK size and verify a minified release, including Gson models, EventBus subscribers, Glide, and account restore.

**Update 2026-12-02 (re-check against `28f2dac7`):** release builds use `proguard-android-optimize.txt`, and CI runs lint for both modules. Still open: `lint { abortOnError = false; checkReleaseBuilds = false }` means lint never fails a build, and `proguard-rules.txt` still keeps all of `com.lichader.hipdanext.**` and `androidx.**` and still has the Matisse and Picasso rules.

**Update 2026-12-02 (fix):**
- Lint now fails the build on new errors in both modules (`abortOnError = true`), and `checkReleaseBuilds` is on, so release builds run the fatal checks too.
- The findings that existed are recorded in `hipda/lint-baseline.xml` (377) and `emoji/lint-baseline.xml` (133), so they don't fail the build; they are the list to work through, not to grow. `CLAUDE.md` says so.
- The stale Matisse and Picasso rules are gone from `proguard-rules.txt`; the minified release still builds without them.

Still open: the broad keep rules for `com.lichader.hipdanext.**` and `androidx.**`. Narrowing them changes what R8 may remove, and the release has crashed at start from that before (#53), so it needs the minified release exercised on a device.

**Update 2026-12-05:** the `emoji` module is gone, and with it `emoji/lint-baseline.xml`; CI lints `:hipda` only.

**Update 2026-12-06:** `hipda/lint-baseline.xml` is deleted too: it had no entries left, and the `baseline` setting is gone from `hipda/build.gradle`. Any new lint error now fails the build.

**Update 2026-12-11 (fix):** the broad keep rules are gone. The app's own classes keep only their names (`-keepnames class com.lichader.hipdanext.** { *; }`), so R8 removes what nothing uses while crash reports, which pick out the app's frames by `at com.lichader.hipdanext.`, still read; `Profile`, which Gson saves by its field names, keeps its fields. `androidx.**` and jsoup no longer need rules of their own: the libraries ship theirs, and jsoup 1.24 keeps its entities in a class instead of resource files read by package name. `shrinkResources` is on. The release APK went from 6.8 MB to 4.7 MB. A minified build signed with the debug key was installed over the debug app on the emulator: the login, the lists, a thread with pictures and the viewer, the smiley panel, history, a draft written by the earlier build, the saved accounts, settings, the settings export and a run of `NotiWorker` all worked.

[Review context, evidence definitions, and priorities](README.md).
