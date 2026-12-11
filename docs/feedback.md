# In-app feedback and crash reports

Design for reporting crashes and feedback from inside the app as GitHub issues. Status: all three phases are built: the issue forms, labels and mapping files; reporting from the app; and the triage workflow. The owner's decisions of 2026-12-02 are marked **Decided**; the rest is the proposed way to carry them out.

## Decisions

- **Decided:** crash reports and 意见反馈 become issues on this repository. The app opens GitHub's new-issue page in the browser with the report filled in, and the user submits it there. There is no server and no token in the app; a token built into the APK could be extracted and used to spam the repository. The cost is that a reporter needs a GitHub account and must be able to reach github.com.
- **Decided:** the app asks every time. Nothing leaves the device unless the user taps 报告 and then submits the form on GitHub.
- **Decided:** the first version covers crashes and a 意见反馈 entry. Crashes means uncaught Java and Kotlin exceptions; ANRs, native crashes and errors the app catches are out of scope.

## What exists

- `SimpleExceptionHandler` saves every crash to `files/logs/crash-<time>.log`, with the device, Android version, app version, build number, channel and stack trace (`Utils.saveCrashLog`), then hands the crash on. Settings has a screen, 错误日志, that lists and shows these logs. Nothing leaves the device unless the user reports it.
- Release and alpha builds are minified by R8. Class and method names are renamed, while file names and line numbers are kept (`-keepattributes SourceFile,LineNumberTable`), so a stack trace from those builds can only be read with that build's `mapping.txt`, which CI keeps (below).

## Issue forms

Two [issue forms](https://docs.github.com/en/communities/using-templates-to-encourage-useful-issues-and-pull-requests/syntax-for-issue-forms) in `.github/ISSUE_TEMPLATE/`:

| Form | Label | Fields |
| --- | --- | --- |
| `crash.yml` | `crash` | Version (`versionName`), build (`versionCode`), channel, Android version, device, stack trace, and an optional 崩溃前你在做什么 |
| `feedback.yml` | `feedback` | 类型 (问题 or 建议), description, and the same version and device fields |

GitHub fills issue-form fields from query parameters named after their ids, and applies the form's labels. The app opens, for example:

```
https://github.com/lichader/hipda-next/issues/new?template=crash.yml&title=…&version=2-alpha.1360%2Babc1234&build=1360&channel=alpha&android=17&device=Pixel%2011%20Pro%20Fold&stacktrace=…
```

A user who isn't signed in is asked to sign in first, then GitHub returns to the filled form.

## The app

### After a crash

1. The crash handler works as it does now, with the channel and `versionCode` added to the log. It does nothing more: the process is dying, so it can't open dialogs or use the network.
2. On the next launch, if there is a crash log from the last seven days newer than the last one handled, the app asks: 「HiPDA Next 上次意外退出，报告这个问题可以帮助修复它。」 It offers three buttons:
   - 报告, which opens the browser at the filled crash form;
   - 复制报告, which copies the same text;
   - 不用了.

   Any answer marks the crash as handled; so does dismissing the question, which is asked once. The log stays in 错误日志. Older crashes are not offered, so an upgrade doesn't bring up a crash from long ago.
3. In the browser, the user sees the whole report in the form, can edit it, and submits it or not.
4. The 错误日志 screen gets a 报告 button on each log, for a crash the dialog didn't catch. That includes a crash at every start, which the next-launch dialog can't show; it does need the app to get as far as settings.

### 意见反馈

A settings entry opens `feedback.yml` with the version, build, channel, Android version and device filled in; the user writes the rest on GitHub. If there is a crash log from the last seven days, the app first offers to attach the newest one.

### What a report holds

Issues on this repository are public, so a report holds only:

- the version name, `versionCode`, channel and commit;
- the Android version and device model;
- the exception chain and its stack frames.

The report never holds the forum username, uid, cookies, post text or settings. Exception messages are kept, because they often name the problem. Any URL in them is cut to its host and path, and runs of five or more digits (uids, tids) become `#`. The user sees everything before submitting.

### Length

GitHub refuses a URL that is too long ("414 URI Too Long"). The app keeps the report's URL under about 6,000 characters:

- every `Caused by` header stays;
- each cause keeps its first 15 frames, frames in `com.lichader.hipdanext` first;
- the trace is then cut to fit, with a line saying how many frames were left out.

The full log can still be copied from 错误日志.

### Where GitHub can't be reached

Many users in mainland China can't reach github.com reliably. 复制报告 copies the report, so it can be posted elsewhere, for example in the forum.

## On GitHub

- **Labels:** `crash` and `feedback`, created once. The triage workflow adds `alpha` or `release`.
- **Mapping files:**
  - the Release workflow attaches each release's `mapping.txt` to the release as `hipda-next-N-mapping.txt`, kept for good;
  - the alpha job uploads it as a workflow artifact, `mapping-<commit>`, kept 90 days (the most a public repository allows).

  The file is about 25 MB. Publishing it reveals nothing the open source code doesn't.
- **Crash triage workflow** (`.github/workflows/crash-triage.yml`), when a `crash` issue is opened or edited:
  1. Read the build from the form's 版本: `N+commit` for a release, `N-alpha.B+commit` for an alpha build. Dev builds aren't released and are skipped.
  2. Fetch that build's mapping: the release's asset for a release, or the `mapping-<commit>` artifact for an alpha build.
  3. Run `retrace` on the stack trace, and comment with the readable trace. It comes from the R8 version that wrote the mapping (its `compiler_version`), fetched from Google's Maven repository: the runner's Android SDK has an older one, which can miss what newer R8 records. If the mapping has expired or can't be found, the comment says so.
  4. Work out a signature from the innermost exception's type and the first three app frames, counting from the innermost exception outwards. Line numbers are left out, so the same crash in another build has the same signature. A trace without an app frame gets none. If an older open `crash` issue has the same signature, the comment says 「与 #N 是同一个崩溃」 and the issue gets the `duplicate` label; the owner closes duplicates.
  5. Add the `alpha` or `release` label.

  The comment's first line holds the signature, which later issues are compared with. Editing the issue runs the workflow again, and it edits its comment rather than adding another. The app's own classes keep their names in R8 builds (`proguard-rules.txt`), so a trace that can't be read back still gets a signature.

  The workflow treats the issue's text as untrusted data. It reads the text only from the event file, never puts it into shell commands, quotes it in its comment only inside code blocks, and checks out no code from the issue. It reads signatures only from the first line of `github-actions[bot]`'s own comments, so text in an issue or another comment can't pose as one. Its token can write issues and read contents and artifacts, nothing more.

## Phases

Each phase is its own pull request.

1. **GitHub:** the two issue forms, the labels, and keeping the mapping files. Check: a hand-made URL opens a filled form, and a release dry run and an alpha build each keep their mapping. Built: `.github/ISSUE_TEMPLATE/crash.yml` and `feedback.yml`; the labels `crash` and `feedback`; `hipda-next-N-mapping.txt` on each release from 2 on (v1's mapping wasn't kept) and the `mapping-<commit>` artifact for each alpha build.
2. **App:**
   - building the report, trimmed and scrubbed;
   - the next-launch dialog;
   - 报告 in 错误日志;
   - the 意见反馈 entry.

   Check: on the emulator, crash a debug build on purpose, then follow 报告 to the filled form, without submitting it. Built in `data/feedback/` (`CrashReport`, which reads, scrubs and trims a log and builds both forms' addresses, and `CrashLogs`), `ui/feedback/` (`FeedbackViewModel` and its Compose dialogs, `FeedbackDialogs.kt`), and the 意见反馈 entry under 关于HiPDA Next.
3. **Triage workflow.** Check: a test issue holding a crash from an alpha build gets the readable trace, and a second one is marked as a duplicate. Built in `.github/workflows/crash-triage.yml` and `scripts/crash-triage.py`. Checked without opening issues: a crash in the published 2-alpha.1358, run through the script with a stand-in `gh` that read the real mapping and recorded, rather than made, the comments and labels. Then checked on GitHub with one test issue, #105, which got the readable trace and the `alpha` label and was closed.

## Open points

- If few reports arrive because users have no GitHub account or can't reach GitHub, a small relay service can be added later. The forms and the triage workflow would stay the same.
- ANRs and errors the app catches.
