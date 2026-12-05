# TD-21: Numeric and imported input validation is incomplete

Category: Persistence and input validation. Status: fixed.

**P2 · Confirmed.** `FragmentUtils` parses digit-only page strings with `Integer.parseInt()` without overflow handling. Glide cache settings can overflow integer MB arithmetic or fail parsing; recent-emoji timestamps and profile JSON also assume usable values. Imported font names are used as filesystem names after only an extension check.

Source: [FragmentUtils.java:106](../../hipda/src/main/java/com/lichader/hipdanext/ui/FragmentUtils.java#L106), [MyGlideModule.java:51](../../hipda/src/main/java/com/lichader/hipdanext/glide/MyGlideModule.java#L51), [SettingNestedFragment.java:512](../../hipda/src/main/java/com/lichader/hipdanext/ui/setting/SettingNestedFragment.java#L512).

**Improve:** Use bounded parsing and long size arithmetic; validate nullable JSON, font basenames/canonical destinations, and import limits. Use locale-independent account keys. **Verify:** Test page `2147483648`, malformed preferences/JSON, oversized cache settings, unusual font names, and Turkish locale account lookup.

**Update 2026-12-02:** fixed.
- `FragmentUtils.parseUrl()` reads a link's page number with `Utils.parseInt()`, so `page=2147483648` is ignored instead of throwing `NumberFormatException` while a post is rendered. Forum IDs were already safe: `isValidId()` parses the same way.
- `MyGlideModule.diskCacheBytes()` falls back to the default for any setting that isn't a usable number, and counts the bytes in a long, so a large setting no longer overflows into a negative size.
- `RecentEmojiManager` skips a stored entry whose timestamp isn't a number, instead of failing the whole list. The `emoji` module has no tests, so this change has none.
- `HiSettingsHelper.getProfiles()` returns an empty map for saved-account JSON that is `null` or broken, drops entries without a username, and keys accounts with `toUpperCase(Locale.ROOT)`, also for keys saved before, so a Turkish "i" no longer splits one account into two keys.
- An imported font keeps only its last path segment, must stay inside the fonts directory after canonicalisation, and may be at most 64 MB when its size is known.

`InputValidationTest`, `DiskCacheSizeTest` and `FontImportTest` cover these; the three cases in `InputValidationTest` fail on the old code.

**Update 2026-12-05:** the `emoji` module is gone; the recent smileys are `RecentSmileys` in the app, which reads the same stored list and skips such an entry too. `RecentSmileysTest` covers it.

[Review context, evidence definitions, and priorities](README.md).
