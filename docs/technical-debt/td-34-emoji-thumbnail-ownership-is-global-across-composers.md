# TD-34: Emoji thumbnail ownership is global across composers

Category: Images, memory, and caching. Status: deferred to v2.

**P2 · Risk.** `EmojiHandler.IMAGE_MAP` stores upload bitmaps globally. Cleaning up any `EmojiPopup` calls global cleanup and recycles all those bitmaps, even if another composer or span still references them. State and cleanup ownership are not tied to an individual composing session.

Source: `EmojiHandler.IMAGE_MAP` and `EmojiPopup.cleanup()` in the `emoji` module (removed); now [SmileySpans.kt](../../hipda/src/main/kotlin/com/lichader/hipdanext/ui/smiley/SmileySpans.kt).

**Improve:** Scope attachment thumbnails to their owner or use shared reference-counted/image-loader resources instead of manually recycling global bitmaps. **Verify:** Keep multiple composing surfaces alive, close one, and verify the other still renders uploaded-image spans.

**Decision 2026-12-02:** deferred to v2. The owner decided not to fix findings in the View-based screens that the Compose redesign (decision D1 in the [layering plan](../architecture-layering-plan.md)) replaces. Check the redesigned screen against this finding instead, so that it does not come back. The Compose editor should own its attachment thumbnails, or load them through Glide, instead of a global bitmap map.

**Update 2026-12-05:** the `emoji` module is gone; the thumbnails moved with the rest of the smiley code into the app (`ui/smiley`). They are still one map for every editor: `PostViewModel` adds them to `SmileySpans`, and `PostActivity` and `EditorPane` free them all when an editor closes for good. The popup is gone. The finding still holds for the Compose editor.

[Review context, evidence definitions, and priorities](README.md).
