# TD-43: Build reproducibility and dependency review need explicit support

Category: Build, architecture, and product quality. Status: open, partly addressed.

**P2 · Maintenance.** Required project Gradle settings are ignored, JitPack and flatDir repositories remain broadly configured, the wrapper has no distribution checksum, and there is no dependency locking/verification configuration. Dependencies are old, but this review did not run a CVE or license audit and does not establish specific vulnerabilities from age alone.

Source: [.gitignore](../../.gitignore), [build.gradle:12](../../build.gradle#L12), [gradle-wrapper.properties](../../gradle/wrapper/gradle-wrapper.properties).

**Improve:** Track non-secret project settings, pin the JDK/toolchain, constrain repositories, add dependency/wrapper verification, and review dependency upgrades in compatible groups. **Verify:** Build from a clean checkout and fresh cache in CI; record the resolved dependency graph and audit results.

**Update 2026-12-02 (re-check against `28f2dac7`):** `gradle.properties` is tracked (non-secret settings only), the Gradle JDK is pinned in `gradle/gradle-daemon-jvm.properties`, the `flatDir` repository is gone, and the wrapper sets `validateDistributionUrl`. Still open: JitPack is still a project repository with no content filter, the wrapper has no `distributionSha256Sum`, and there is no dependency locking or verification metadata.

**Update 2026-12-02 (fix):**
- JitPack is limited to the one group that needs it, `com.github.MasayukiSuda` (BubbleLayout), so no other dependency can be served from it. Glide's `com.github.bumptech` artifacts come from Maven Central.
- The wrapper pins `distributionSha256Sum` to the checksum Gradle publishes for 9.6.0, so a different download is refused.

**Update 2026-12-11:** BubbleLayout is no longer used, so the JitPack repository is gone: every dependency comes from Maven Central or Google's repository.

Still open: dependency locking and verification metadata (`gradle/verification-metadata.xml`). Both make every dependency update regenerate a file, so they wait for the owner's decision. No CVE or licence audit was run.

[Review context, evidence definitions, and priorities](README.md).
