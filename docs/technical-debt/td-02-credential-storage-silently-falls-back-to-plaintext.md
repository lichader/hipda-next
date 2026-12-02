# TD-02: Credential storage silently falls back to plaintext

Category: Security and account data. Status: fixed.

**P1 · Confirmed.** `HiSettingsHelper` assigns ordinary preferences to `mEncrytedSharedPref` on API 21–22 and after encryption initialization errors on newer versions. Passwords, security answers, and saved profiles subsequently use that reference. A keystore failure therefore changes the storage protection without user involvement.

Source: [HiSettingsHelper.java:220](../../hipda/src/main/java/com/lichader/hipdanext/bean/HiSettingsHelper.java#L220).

**Improve:** Separate credential storage from ordinary preferences. Define an explicit policy for older devices and key failures; preserve recoverable data and request login again instead of silently storing secrets in plaintext. **Verify:** Inject encryption/key initialization failures and verify that no secret is written to ordinary preferences.

**Update 2026-12-02:** fixed, in two steps. The app's minimum is now API 24 (#58), which removes the API 21–22 branch. `HiSettingsHelper.openCredentialStore()` opens the encrypted preferences and returns null when it can't, for example when the keystore has no usable key; it never falls back to the ordinary preferences. Without the store, credentials and saved accounts are kept in memory for that run only, `isCredentialStorageAvailable()` says so, and the login dialog tells the user they will need to log in again after a restart. The encrypted file is left alone, so a later run whose key works still finds it, and credentials that older versions saved unencrypted are moved into the store only when it is available. `CredentialStorageTest` runs under Robolectric, which has no Android keystore, so the store fails to open there as on a device with an unusable key: no credential reaches the ordinary preferences, a settings reload keeps them for the run, and a new run starts logged out.

[Review context, evidence definitions, and priorities](README.md).
