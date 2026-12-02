# Screenshot tests

Screenshot tests draw a screen with fixed content and compare it pixel by pixel with an approved image committed to the repository. They catch what the other tests cannot see: a changed spacing or colour, a broken dark mode, text cut off, a layout that falls apart at another width.

They use [Roborazzi](https://github.com/takahirom/roborazzi) on top of the Robolectric tests the app already has, so they run on the JVM, in CI, without a device. Robolectric's native graphics mode (`@GraphicsMode(NATIVE)`) draws with Android's real rendering code.

They check how a screen looks, not what it does (that is the ViewModel and Robolectric tests' job) and not how fast it is (that needs Macrobenchmark).

## Commands

Run from the repository root:

| Command | When | What it does |
| --- | --- | --- |
| `./gradlew :hipda:verifyRoborazziDebug` | Before pushing; CI does the same | Draws every screen again and fails if one differs from its approved image |
| `./gradlew :hipda:compareRoborazziDebug` | While working on a screen | Writes the comparison images without failing |
| `./gradlew :hipda:recordRoborazziDebug` | After changing a screen on purpose | Replaces the approved images |

Add `--tests <class>` to run one test class, for example `--tests 'com.lichader.hipdanext.SettingsScreenshotTest'`. A plain `./gradlew :hipda:testDebugUnitTest` runs the screenshot tests' other checks but takes no screenshots.

Approved images are in `hipda/src/test/screenshots/`. Comparison images land in `hipda/build/outputs/roborazzi/`: each `*_compare.png` shows the approved image, the differing pixels in red and the new image side by side.

## When CI fails

CI runs the unit tests with `-Proborazzi.test.verify=true`. If a screen changed, the job fails and uploads the comparison images as the `screenshot-diffs-<run>` artifact.

- The change was not intended: fix the code.
- The change was intended: run `recordRoborazziDebug` for the affected test class, **look at every new image**, and commit them with the change. A pull request that changes a screen should show its new images. A recorded image nobody looked at only approves whatever changed.

## Writing a test

See `SettingsScreenshotTest` in `hipda/src/test/kotlin/com/lichader/hipdanext/`. A test:

1. runs with `@GraphicsMode(GraphicsMode.Mode.NATIVE)`;
2. sets the screen size with a qualifier, such as `@Config(qualifiers = "w411dp-h915dp-xhdpi")`, and adds `+night` for dark mode;
3. shows the screen with fixed content: no network, no clock, no build number;
4. captures it with `captureRoboImage("src/test/screenshots/<name>.png")`.

Guidelines:

- **Fixed content only.** Anything that changes between runs (the version, dates like 3分钟前, random order, a loading animation) makes the test fail at random. Replace it in the test, as `SettingsScreenshotTest` does with the version.
- **Few images per screen.** Light and dark at phone width, and a foldable or tablet width only where the layout differs. Every image adds to the repository and has to be reviewed when it changes.
- **Name images** `<screen>_<variant>.png`, such as `settings_main_dark.png`.
- **Record on Linux,** in CI's environment or a Linux container. Fonts and anti-aliasing differ slightly on macOS and would fail CI.

## Notes

- Roborazzi captures views through Espresso. The app's tests pin Espresso 3.7.0, because the 3.5.1 that Robolectric brings calls `InputManager.getInstance()`, which Android 37 no longer has.
- Robolectric's native graphics runtime (`nativeruntime-dist-compat`, about 165 MB) is downloaded on the first run and cached in CI with the other Robolectric jars.
- The settings screens are a proof of concept. The plan is to start the real coverage with the v2 Compose screens (decision D1 in [the layering plan](architecture-layering-plan.md)), which Roborazzi captures the same way.
