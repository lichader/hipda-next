# TD-46: Crash handling, obsolete code, and setup documentation need cleanup

Category: Build, architecture, and product quality. Status: partly addressed; settings restart still exits the process.

**P3 · Maintenance.** The global exception handler starts a Looper thread without shutdown and blocks for two seconds before delegating. `Utils.restartActivity()` calls System.exit(0). There are unused source candidates such as ThreadImageDecoder, SerializableCookie, and SwipeBackActivity; the README references an absent Fabric example and removed camera permission.

The version comparison has a concrete trigger and should be fixed before the rest of this item. `UpgradeMigration.isNewer()` (formerly `UpdateHelper.newer()`, moved unchanged when the dead update check was removed) removes the dots and compares the remaining integers, which works only while every version uses the `#.#.##` format. A release numbered `5.1.0` would compare as 510, lower than 5003 for 5.0.03 and 5005 for 5.0.05:

- Upgrading from 5.0.05 to 5.1.0 would not count as an update, so the release-notes dialog would not appear.
- On the next upgrade after 5.1.0, `UpgradeMigration.migrate()` would re-run the 5.0.03 migration and silently reset the forum server and image host settings.

Fix this before any release changes the version format; the [Android 17 migration plan](../android-17-migration.md) release gate tracks this.

**Update 2026-11-28 (S5 in the layering plan, #34):** fixed. `isNewer()` now compares the dot-separated numbers in order; a missing number counts as 0, and anything that isn't numbers and dots is not newer. Tests cover `5.1.0` against `5.0.05` and an upgrade from 5.1.0 keeping the server settings. The rest of this item is still open.

**Update 2026-12-02 (re-check against `28f2dac7`):** `SwipeBackActivity` was removed with the custom swipe-back (#50). Still open: `SimpleExceptionHandler` still starts a Looper thread and sleeps two seconds, `Utils.restartActivity()` still calls `System.exit(0)`, `ThreadImageDecoder` and `SerializableCookie` are still unused, and the README still has the `fabric.properties.example` note and lists the camera permission. `AndroidBug5497Workaround` is now unused too (see [TD-48](td-48-navigation-and-keyboard-layout-depend-on-legacy-window-behavior.md)).

Source: [SimpleExceptionHandler.java:20](../../hipda/src/main/java/com/lichader/hipdanext/utils/SimpleExceptionHandler.java#L20), [Utils.java:286](../../hipda/src/main/java/com/lichader/hipdanext/utils/Utils.java#L286), [README.md](../../README.md), [UpgradeMigration.kt](../../hipda/src/main/kotlin/com/lichader/hipdanext/data/UpgradeMigration.kt).

**Improve:** Compare versions by version code or by numeric segments. Use minimal crash logging with reliable delegation, recreate affected activities without process exit, verify unused code/resources before removal, and update build/release documentation. **Verify:** Test version comparisons including `5.0.05`, `5.1.0`, and `5.10.0`; force a controlled crash, test settings-triggered recreation, and follow setup instructions on a fresh machine.

**Update 2026-12-02 (fix):**
- `SimpleExceptionHandler` saves the crash log and hands the crash to the default handler at once. It no longer starts a Looper thread for a toast or waits two seconds. `CrashHandlerTest` checks both; the old handler fails it.
- Removed after checking that nothing refers to them, ProGuard rules included: `ThreadImageDecoder`, `SerializableCookie`, `AndroidBug5497Workaround` (unused since #50), and `PostActivity`'s permission handler, whose request code nothing used after the Android 17 migration (see TD-37).
- The README no longer has the Fabric note or the camera permission; its permission list matches the manifest, and it points developers to the setup guide. `CLAUDE.md` lost its sentence about the Fabric note.

**Update 2026-12-05:** a font change no longer restarts the app. Each screen takes the font when it is made, the Compose screens through `HiPdaTheme`'s type and the View text through ViewPump (`AppFont`), and is made again when it shows after a change, as for 字体大小.

**Update 2026-12-11:** ViewPump is gone. The few Views left, the snackbars and the message and download-manager dialogs, take the font through `AppFont.applyTo` once they are made.

Still open: after a cache clear, the main screen ends the process with `exitProcess(0)` on the way back from the settings.

[Review context, evidence definitions, and priorities](README.md).
