# TD-35: Emoji rendering rescans the full draft on each edit

Category: Images, memory, and caching. Status: deferred to v2.

**P3 · Maintenance.** `EmojiEditText.onTextChanged()` invokes `addEmojis()` for the whole text; that method removes all existing emoji spans and scans the entire draft, including per-character matching work. The attachment matcher also relies on a fixed 32-character lookahead.

Source: [EmojiEditText.java](../../emoji/src/main/java/com/vanniktech/emoji/EmojiEditText.java), [EmojiHandler.java:55](../../emoji/src/main/java/com/vanniktech/emoji/EmojiHandler.java#L55).

**Improve:** Update only affected text ranges with bounded token parsing and preserve spans outside the edit. **Verify:** Measure typing and pasting long emoji-heavy drafts, deletion across token boundaries, and long attachment IDs.

**Decision 2026-12-02:** deferred to v2. The owner decided not to fix findings in the View-based screens that the Compose redesign (decision D1 in the [layering plan](../architecture-layering-plan.md)) replaces. Check the redesigned screen against this finding instead, so that it does not come back.

[Review context, evidence definitions, and priorities](README.md).
