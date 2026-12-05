# TD-35: Emoji rendering rescans the full draft on each edit

Category: Images, memory, and caching. Status: deferred to v2.

**P3 · Maintenance.** `EmojiEditText.onTextChanged()` invokes `addEmojis()` for the whole text; that method removes all existing emoji spans and scans the entire draft, including per-character matching work. The attachment matcher also relies on a fixed 32-character lookahead.

Source: `EmojiEditText` and `EmojiHandler.addEmojis()` in the `emoji` module (removed); now [PostTextBox.kt](../../hipda/src/main/kotlin/com/lichader/hipdanext/ui/post/PostTextBox.kt) and [SmileySpans.kt](../../hipda/src/main/kotlin/com/lichader/hipdanext/ui/smiley/SmileySpans.kt).

**Improve:** Update only affected text ranges with bounded token parsing and preserve spans outside the edit. **Verify:** Measure typing and pasting long emoji-heavy drafts, deletion across token boundaries, and long attachment IDs.

**Decision 2026-12-02:** deferred to v2. The owner decided not to fix findings in the View-based screens that the Compose redesign (decision D1 in the [layering plan](../architecture-layering-plan.md)) replaces. Check the redesigned screen against this finding instead, so that it does not come back.

**Update 2026-12-05:** the `emoji` module is gone. `PostTextBox.onTextChanged()` calls `SmileySpans.update()`, which still rescans the whole draft on each edit. The image code has no fixed lookahead any more: its id runs to the next `[/attachimg]`.

[Review context, evidence definitions, and priorities](README.md).
