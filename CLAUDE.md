# Repository Guidelines

## Project Structure & Module Organization

HiPDA Next is an unofficial Android client for the HiPDA forum, built with Kotlin and Gradle.

- `hipda/`: application module. All app code is Kotlin, in `src/main/kotlin/com/lichader/hipdanext/` (tests under `src/test/kotlin/`), grouped into `ui`, `bean`, `db`, `okhttp`, `glide`, `job`, `async`, `cache`, `service`, and `utils` packages.
- `hipda/src/main/java/com/lichader/hipdanext/glide/MyGlideModule.java`: the one Java file. It stays Java because Glide's compiler runs through `annotationProcessor`, which only sees Java, and KSP support for Glide's add-on libraries is incomplete.
- `hipda/src/main/res/`: layouts, strings, themes, menus, and images, including the forum's smileys (`drawable-nodpi`, with the dark copies in `drawable-night-nodpi`); `src/main/assets/` contains release notes, licenses, and donor information.
- `forum/`: pure Kotlin/JVM library (no Android SDK) with the site adapter, the only code that builds forum URLs and reads its HTML. Sources are under `src/main/kotlin/com/lichader/hipdanext/forum/`; page fixtures for its tests are under `src/test/resources/fixtures/`.
- Root Gradle files define shared SDK versions and repositories; `gradle/wrapper/` pins Gradle 9.6.0 (AGP 9.5.3).

## Build, Test, and Development Commands

Use JDK 21 (pinned in `gradle/gradle-daemon-jvm.properties`; `.sdkmanrc` names the SDKMAN! build) and the Android SDK API 37.1 platform (compile SDK 37.1, target SDK 37). The minimum supported Android API is 24 (Android 7.0). `scripts/bootstrap.sh` installs both on Linux or macOS and writes `sdk.dir` to the untracked `local.properties`; see `docs/local-development-setup.md` for manual steps. Run commands from the repository root:

- `./gradlew :hipda:assembleDebug`: build a debug APK under `hipda/build/outputs/apk/debug/`.
- `./gradlew :hipda:installDebug`: install on a connected device or emulator; launch the app there.
- `./gradlew :hipda:lintDebug`: run Android Lint. There is no baseline: a new error fails the build, release builds included. Fix findings; don't suppress them without a reason.
- `./gradlew :hipda:testDebugUnitTest`: run the Robolectric unit tests (JVM, no device needed).
- `./gradlew :forum:test`: run the site adapter's tests against HTML fixtures and OkHttp `MockWebServer`.
- `./gradlew :forum:jacocoTestReport :hipda:createDebugUnitTestCoverageReport`: run both test suites and record coverage. HTML reports land in `forum/build/reports/jacoco/test/html/` and `hipda/build/reports/coverage/test/debug/`; `python3 scripts/coverage-summary.py` prints the totals.

## Coding Style & Naming Conventions

Follow the official Kotlin coding conventions with four-space indentation; follow surrounding XML formatting. Use `PascalCase` class names, `camelCase` functions, and `UPPER_SNAKE_CASE` constants. Name Android resources in `lower_snake_case`, such as `fragment_thread_detail.xml`. The one Java file, `MyGlideModule.java`, uses four-space indentation and same-line opening braces. Newer Java library APIs are not desugared, so check that any `java.*` API you call exists at the minimum API level (lint flags those that do not). No standalone formatter is configured.

## Kotlin

Kotlin is compiled by AGP's built-in Kotlin support, so no `kotlin-android` plugin is applied; the root `build.gradle` pins the Kotlin version (`kotlin_version`). Kotlin targets the same JVM 21 bytecode as Java. Write new code in Kotlin. Annotation processing for Hilt runs through KSP (`ksp`, `kspTest`); Glide's compiler uses `annotationProcessor`, which only sees Java, so Glide's `AppGlideModule` stays in Java.

## Testing Guidelines

`forum/src/test/` holds plain JUnit tests of the parsers, transport and feature APIs, and needs neither Robolectric nor the forum. Their fixtures should be real pages: capture them with the debug build's response recorder (`scripts/forum-captures.sh`) and scrub them as `docs/capturing-forum-pages.md` describes. `hipda/src/test/kotlin/` holds JUnit 4 + Robolectric tests, and plain ViewModel tests with fake repositories: `AppStartupTest` checks application start-up and the app-wide services, and `ActivityLaunchTest` opens every screen offline, then recreates it the way a configuration change does. Keep them passing and extend them when you add screens or services. No instrumentation runner or coverage threshold is configured; place device tests in `<module>/src/androidTest/kotlin/`, using names such as `HiParserTest.kt`. `git config blame.ignoreRevsFile .git-blame-ignore-revs` makes `git blame` skip the commits that converted the app from Java to Kotlin; GitHub's blame view uses the file automatically. Manually verify affected forum, login, posting, image, emoji, and theme flows on a device or emulator, since the tests cannot reach the forum.

## Architecture

The app is moving one feature at a time to layers: Fragment → ViewModel → repository → `:forum` site adapter. The plan, its rules and the migration status are in `docs/architecture-layering-plan.md`. Its "Next work" section is the project's to-do list: take work from it, update the status there, and add new findings to it. That section also sets the rules for testing with the owner's real forum account: never post, vote or message anyone else. In new code, don't call `OkHttpHelper`, Jsoup or `HiUtils.*Url` from UI classes. Add the request to a `:forum` API, put the app's policy in a repository under `data/`, and drive the screen from a `@HiltViewModel` that exposes `StateFlow` state. `:forum` has no DI of its own and is wired in `di/ForumModule.kt`. Because lint does not check its API levels, call only `java.*` APIs that exist on API 24.

## Dependency Injection

The app uses Hilt (`@HiltAndroidApp` on `HiApplication`). The core services are being moved from `getInstance()` singletons to Hilt bindings step by step; prefer injecting a service over calling `getInstance()` in new code.

## Screen Design

The maintainer keeps a design of every screen outside this repository, and it must always match the app. Any change to what a screen shows or how it works, however small, updates that design: draw the change there first, get the maintainer's approval, and only then write the code. After the change is merged, check the design against what shipped and correct it. Screens that are removed are removed from the design too. Don't link to the design or name its parts in commits, issues or pull requests; describe the change in plain words.

## Commit & Pull Request Guidelines

Never commit to `master` directly. Make every change on its own branch, created from an up-to-date `master`. Where possible, work in a separate git worktree (`git worktree add ../hipda-next-<topic> -b <branch> master`) so the main checkout stays on `master`. Merge into `master` only through a pull request.

Pull requests are squash-merged, and the PR title becomes the commit subject on `master`. Write titles and descriptions in Chinese. A title is a [Conventional Commits](https://www.conventionalcommits.org/) type, `: ` (an ASCII colon and a space) and a short description, such as `fix: 修复部分照片上传后方向错误的问题`; the `PR title` check enforces the format. The release notes are made from the `feat:` and `fix:` titles (`docs/versioning.md`), so use those two types only for changes a user notices and word them for users. Use `refactor:`, `perf:`, `test:`, `ci:`, `build:`, `docs:`, `style:`, `chore:` or `revert:` for everything else, such as `test: 修复不稳定的测试`. Keep commits focused. Descriptions should explain the behavior change, link related issues (`Closes #12`, which the release notes link too), state build and validation results, and include screenshots for UI changes.

## Security & Configuration

Keep credentials, signing keys, and machine-specific settings out of commits. `local.properties` and `fabric.properties` are ignored. The tracked `gradle.properties` holds only non-secret project settings required to build; put signing keys and passwords in `~/.gradle/gradle.properties`. CI builds debug and release APKs, runs the unit tests with coverage (shown in the job summary, not enforced), and lints on every push using `.github/workflows/build.yml`.
