# TD-04: FileProvider permits an unnecessarily broad external path

Category: Security and account data. Status: fixed.

**P2 · Risk.** `provider_paths.xml` includes `<external-path path="."/>`. The provider is not exported and uses URI grants, so this is not evidence that arbitrary files are already publicly readable. It does increase the impact of an incorrect URI grant. Android recommends narrow shared paths. [FileProvider guidance](https://developer.android.com/privacy-and-security/risks/file-providers).

Source: [provider_paths.xml](../../hipda/src/main/res/xml/provider_paths.xml).

**Improve:** Use dedicated shared-image/cache directories and grant only the required access to individual files. **Verify:** Verify legitimate image sharing and reject URIs outside the intended directories.

**Update 2026-12-02:** fixed. `provider_paths.xml` now shares two directories instead of the whole external storage root:
- `share/` in the external cache, where `shareImage()` now puts its copies (`Utils.getShareDir()`);
- `Pictures/HiPDA/`, where images are saved on API 24–28, before scoped storage.

The `my_images` entry for the app's external `Pictures` files directory is removed: nothing writes there any more. `FileProviderPathsTest` checks that a shared copy and a saved image get addresses, and that a file in `Download`, elsewhere in `Pictures`, in Glide's cache, or a path climbing out of `share/` does not; on the old configuration all three tests fail. Sharing to a real app was not tried on a device.

[Review context, evidence definitions, and priorities](README.md).
