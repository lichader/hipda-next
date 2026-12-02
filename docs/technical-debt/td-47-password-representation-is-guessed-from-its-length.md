# TD-47: Password representation is guessed from its length

Category: Build, architecture, and product quality. Status: fixed.

**P2 · Confirmed.** `LoginDialog` stores the entered password directly, but `LoginHelper.processedPassword()` treats every 32-character value as an existing digest and skips hashing. A normal 32-character password therefore follows a different protocol path from other plain passwords.

Source: [LoginDialog.java:79](../../hipda/src/main/java/com/lichader/hipdanext/ui/widget/LoginDialog.java#L79), [LoginHelper.java:170](../../hipda/src/main/java/com/lichader/hipdanext/async/LoginHelper.java#L170).

**Improve:** Represent plain passwords versus stored protocol digests explicitly and apply the forum's required transformation consistently; do not infer representation from length. **Verify:** Verify protocol request bodies for 31-, 32-, and 33-character dummy passwords and supported legacy stored credentials.

**Update 2026-12-02 (re-check against `28f2dac7`):** still open; the rule moved to the site adapter. `forumPassword()` in [LoginParser.kt](../../forum/src/main/kotlin/com/lichader/hipdanext/forum/auth/LoginParser.kt) sends any stored value of exactly 32 characters as is and hashes the rest.

**Update 2026-12-02:** fixed. `forumPassword()` in the `:forum` login code now hashes every stored password, whatever its length, as the forum's own login page does (`hex_md5(addslashes(...))`). There were no legacy digests to keep: the git history shows every version of the app storing the password as typed. It sent it unhashed until July 2017 (`10a7a936`) and hashed after; the 32-character exception arrived in October 2017 (`44933d97`, "fix bug") with no stored digest behind it. `LoginParserTest` checks 31-, 32- and 33-character passwords; the 32-character case fails on the old code.

[Review context, evidence definitions, and priorities](README.md).
