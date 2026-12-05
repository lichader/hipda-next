# TD-41: There is no automated regression suite or CI

Category: Build, architecture, and product quality. Status: fixed.

**P1 · Maintenance.** Neither module has test source sets, test dependencies, or an instrumentation runner, and the repository has no CI configuration. Parsing, account switching, byte copying, and posting state currently have no automated safety net.

Source: [hipda/build.gradle](../../hipda/build.gradle), `emoji/build.gradle` (the module is removed).

**Improve:** Add focused tests for the confirmed defects first, then parser fixtures, fake-server networking tests, database migrations, and a small device smoke suite. Add CI that runs them. **Verify:** Demonstrate that regression tests fail on the original defects, then pass after fixes; avoid treating NO-SOURCE test tasks as coverage.

**Update 2026-12-02 (re-check against `28f2dac7`):** fixed. `forum/src/test/` holds parser and API tests against real page fixtures and `MockWebServer`; `hipda/src/test/` holds Robolectric start-up and screen tests and ViewModel and repository tests. [build.yml](../../.github/workflows/build.yml) builds debug and release APKs, runs `:forum:check` and `:hipda:testDebugUnitTest`, and lints on every push. Not covered yet: the `emoji` module, device (instrumentation) tests, and regression tests for the findings here that are still open.

**Update 2026-12-02 (coverage):** CI now records unit-test coverage and shows it in each run's job summary; no threshold is enforced. The first measurement: `:forum` 98.9% of lines, `:hipda` 42.0% (about 39% without the code Hilt and Glide generate). The weakest parts of the app are the View-based screens and widgets, which are deferred to the v2 redesign. Measuring also exposed a flaky test: `DefaultSimpleListRepositoryTest.historyComesFromTheDevice` still waited on the main thread after TD-18 moved history saves to a background executor. It now waits for the save itself.

**Update 2026-12-05:** the `emoji` module is gone. What the app used of it is in the app, with tests: `SmileysTest`, `RecentSmileysTest`, `PostTextBoxTest` and `EmojiPanelTest`.

[Review context, evidence definitions, and priorities](README.md).
