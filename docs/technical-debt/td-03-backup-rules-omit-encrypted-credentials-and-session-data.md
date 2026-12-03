# TD-03: Backup rules omit encrypted credentials and session data

Category: Security and account data. Status: fixed; restore not tried on a device.

**P2 · Risk.** Auto Backup is enabled, but the rules exclude only obsolete Evernote job files. They do not exclude `encrypted_shared_prefs.xml` or define a session-cookie policy. Restoring encrypted preferences without their device key can break account recovery. Android explicitly advises excluding these preferences from backup. [EncryptedSharedPreferences guidance](https://developer.android.com/reference/androidx/security/crypto/EncryptedSharedPreferences).

Source: [backup_config.xml](../../hipda/src/main/res/xml/backup_config.xml), [AndroidManifest.xml:18](../../hipda/src/main/AndroidManifest.xml#L18).

**Improve:** Define backup rules for credentials, cookies, drafts, history, and temporary uploads; add the newer extraction rules during the target-SDK migration. **Verify:** Test restore onto another device and verify safe reauthentication while preserving intended user data.

**Update 2026-12-02:** fixed in configuration. The backup policy is:
- **Backed up:** settings, drafts, history and imported fonts.
- **Left out:** `encrypted_shared_prefs.xml`, which holds the credentials and, in security-crypto 1.0.0, the keysets that encrypt them. The keystore key they need never leaves the device, so a restored copy couldn't be read, and with TD-02's fix the app would keep starting without saved credentials. The user logs in again instead.
- **Also left out:** the session cookies (`encrypted_cookies.xml`; `cookie.xml` until 2026-12-04, see below) and the image uploads' working files (`files/upload/`).

`backup_config.xml` covers Android 11 and lower; the new `data_extraction_rules.xml`, referenced from the manifest, applies the same rules to cloud backup and device transfer on Android 12 and higher. The obsolete Evernote job exclusions are gone. `BackupRulesTest` checks that both files exclude the same three entries and that the names match the ones the code uses. A real backup and restore (`bmgr`) was not run: it would log the emulator's real account out.

**Update 2026-12-04:** the cookies moved from `cookie.xml` to `encrypted_cookies.xml` (`PersistentCookieStore`, #4), which is encrypted like the credentials, and the old file is deleted at start. The old store had never kept a cookie across a restart on Android (see `PersistentCookieStore`).

[Review context, evidence definitions, and priorities](README.md).
