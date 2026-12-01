# TD-42: Lint and release shrinking hide useful feedback

Category: Build, architecture, and product quality. Status: open, partly addressed.

**P2 · Maintenance.** The app disables lint failure and release checks. ProGuard keeps the entire app package, broad AndroidX types, and stale Matisse/Picasso rules, reducing shrinking/optimization and making dependency problems harder to assess. The default non-optimizing ProGuard file also needs migration.

Source: [hipda/build.gradle:21](../../hipda/build.gradle#L21), [proguard-rules.txt](../../hipda/proguard-rules.txt).

**Improve:** Baseline existing lint findings, fail new serious issues, and replace broad keep rules with tested requirements from active libraries. **Verify:** Compare APK size and verify a minified release, including Gson models, EventBus subscribers, Glide, and account restore.

**Update 2026-12-02 (re-check against `28f2dac7`):** release builds use `proguard-android-optimize.txt`, and CI runs lint for both modules. Still open: `lint { abortOnError = false; checkReleaseBuilds = false }` means lint never fails a build, and `proguard-rules.txt` still keeps all of `com.lichader.hipdanext.**` and `androidx.**` and still has the Matisse and Picasso rules.

[Review context, evidence definitions, and priorities](README.md).
