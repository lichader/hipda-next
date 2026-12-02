# TD-20: Settings mutate collections returned by SharedPreferences

Category: Persistence and input validation. Status: fixed.

**P2 · Confirmed.** `setSortByPostTime()` modifies a set obtained directly from `getStringSet()`, and frequency-menu collections are also exposed as mutable objects. Android explicitly requires treating returned sets as immutable. Separate remove/apply and put/apply calls also make individual setting updates unnecessarily non-atomic. [SharedPreferences contract](https://developer.android.com/reference/android/content/SharedPreferences#getStringSet(java.lang.String,%20java.util.Set)).

Source: [HiSettingsHelper.java:504](../../hipda/src/main/java/com/lichader/hipdanext/bean/HiSettingsHelper.java#L504), [HiSettingsHelper.java:692](../../hipda/src/main/java/com/lichader/hipdanext/bean/HiSettingsHelper.java#L692).

**Improve:** Copy returned collections, publish immutable snapshots, and use one editor transaction per logical update. **Verify:** Toggle settings repeatedly and concurrently, then restart the process and verify persistence.

**Update 2026-12-02:** fixed. `HiSettingsHelper` copies the sets it reads from SharedPreferences, changes its own copy in `setSortByPostTime()`, and saves the sort-by-post-time forums, the forum list and the frequent menus with one `putStringSet`/`putString` each, instead of a `remove` followed by a `put` in two separate `apply()` calls. `getForums()` and `getFreqMenus()` return unmodifiable views. `SettingsSetsTest` checks that the set SharedPreferences handed out stays unchanged, that each change is one notification and survives a new settings instance, and that the returned collections can't be changed.

[Review context, evidence definitions, and priorities](README.md).
