# TD-46: Crash handling, obsolete code, and setup documentation need cleanup

Category: Build, architecture, and product quality. Status: open, partly addressed.

**P3 · Maintenance.** The global exception handler starts a Looper thread without shutdown and blocks for two seconds before delegating. `Utils.restartActivity()` calls System.exit(0). There are unused source candidates such as ThreadImageDecoder, SerializableCookie, and SwipeBackActivity; the README references an absent Fabric example and removed camera permission.

The version comparison has a concrete trigger and should be fixed before the rest of this item. `UpgradeMigration.isNewer()` (formerly `UpdateHelper.newer()`, moved unchanged when the dead update check was removed) removes the dots and compares the remaining integers, which works only while every version uses the `#.#.##` format. A release numbered `5.1.0` would compare as 510, lower than 5003 for 5.0.03 and 5005 for 5.0.05:

- Upgrading from 5.0.05 to 5.1.0 would not count as an update, so the release-notes dialog would not appear.
- On the next upgrade after 5.1.0, `UpgradeMigration.migrate()` would re-run the 5.0.03 migration and silently reset the forum server and image host settings.

Fix this before any release changes the version format; the [Android 17 migration plan](../android-17-migration.md) release gate tracks this.

**Update 2026-11-28 (S5 in the layering plan, #34):** fixed. `isNewer()` now compares the dot-separated numbers in order; a missing number counts as 0, and anything that isn't numbers and dots is not newer. Tests cover `5.1.0` against `5.0.05` and an upgrade from 5.1.0 keeping the server settings. The rest of this item is still open.

**Update 2026-12-02 (re-check against `28f2dac7`):** `SwipeBackActivity` was removed with the custom swipe-back (#50). Still open: `SimpleExceptionHandler` still starts a Looper thread and sleeps two seconds, `Utils.restartActivity()` still calls `System.exit(0)`, `ThreadImageDecoder` and `SerializableCookie` are still unused, and the README still has the `fabric.properties.example` note and lists the camera permission. `AndroidBug5497Workaround` is now unused too (see [TD-48](td-48-navigation-and-keyboard-layout-depend-on-legacy-window-behavior.md)).

Source: [SimpleExceptionHandler.java:20](../../hipda/src/main/java/com/lichader/hipdanext/utils/SimpleExceptionHandler.java#L20), [Utils.java:286](../../hipda/src/main/java/com/lichader/hipdanext/utils/Utils.java#L286), [README.md](../../README.md), [UpgradeMigration.kt](../../hipda/src/main/kotlin/com/lichader/hipdanext/data/UpgradeMigration.kt).

**Improve:** Compare versions by version code or by numeric segments. Use minimal crash logging with reliable delegation, recreate affected activities without process exit, verify unused code/resources before removal, and update build/release documentation. **Verify:** Test version comparisons including `5.0.05`, `5.1.0`, and `5.10.0`; force a controlled crash, test settings-triggered recreation, and follow setup instructions on a fresh machine.

[Review context, evidence definitions, and priorities](README.md).
