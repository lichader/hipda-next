# TD-48: Navigation and keyboard layout depend on legacy window behavior

Category: Build, architecture, and product quality. Status: partly addressed; the rest deferred to v2.

**P2 · Risk.** Activity Back handling uses legacy overrides, swipe-back reparents the decor and invokes hidden translucency methods while swallowing failures, and emoji/keyboard layout relies on display-height heuristics and manual content resizing. These mechanisms need explicit lifecycle and window-inset ownership on modern Android and resizable devices. The reported swipe-completion flash remains a hypothesis requiring device evidence.

**Update 2026-11-29 (#50):** the navigation part is done. Back is Android's predictive back, and screens register a callback only while they catch Back. The custom swipe-back, its hidden translucency calls and the translucent app theme are removed, which fixed the [flash](../swipe-back-flash.md). The keyboard and emoji layout part remains open.

**Update 2026-12-02 (re-check against `28f2dac7`):** `BaseActivity` now pads the content from the IME insets (`UIUtils.applySystemBarInsets()`), and nothing calls `AndroidBug5497Workaround.assistActivity()` any more, so that class is unused. Still open: `EmojiPopup` still works out the keyboard height from `getWindowVisibleDisplayFrame()`, the usable screen height and the status-bar height resource.

Source: [BaseActivity.java:130](../../hipda/src/main/java/com/lichader/hipdanext/ui/BaseActivity.java#L130), `SwipeUtils.java` (removed in #50), `EmojiPopup` (removed with the `emoji` module), [AndroidBug5497Workaround.java](../../hipda/src/main/java/com/lichader/hipdanext/ui/widget/swipeback/AndroidBug5497Workaround.java).

**Improve:** Centralize navigation callbacks, use supported transition/translucency APIs, and size the composer/emoji popup from current window and IME insets. Follow the separate [flash investigation](../swipe-back-flash.md) before selecting a flash-specific patch. **Verify:** Completed/canceled swipes, system/toolbar Back, draft confirmation, IME restoration, rotation, split screen, and folded/unfolded displays.

**Decision 2026-12-02:** the rest is deferred to v2. What is left is `EmojiPopup`'s keyboard-height guessing, in the composer that the Compose redesign (decision D1) replaces; the owner decided not to fix it there. The Compose composer should size itself from the IME insets.

**Update 2026-12-05:** `BaseActivity` and its inset padding are deleted; no screen extended it after the old screens went.

**Update 2026-12-05:** the `emoji` module is gone with `EmojiPopup`. The Compose editor and conversation open their smiley panel as high as the keyboard was, from the IME insets.

[Review context, evidence definitions, and priorities](README.md).
