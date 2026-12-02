# TD-07: EXIF normalization falls through switch cases

Category: Correctness and user-visible behavior. Status: fixed.

**P1 · Probe-confirmed.** `CursorUtils.getOrientationFromExif()` has no breaks between the 90°, 180°, and 270° cases. Probes returned 270 for both EXIF 6 and EXIF 3. Actual compressor rotation has not been tested.

The larger effect is on direct upload. The probe covered the switch; the consequence below follows from source and still needs device confirmation. When an image has no orientation tag, the method returns `ORIENTATION_NORMAL` (1). That covers normally oriented photos, most PNGs, and GIFs, which carry no EXIF; AndroidX `ExifInterface` logs unsupported formats rather than throwing, so GIFs reach that default. Since commit `827b6e3c` (2022-07-10), `isDirectUploadable()` passes an image through unchanged only when its orientation is 0 or less. Almost no image is therefore uploaded unchanged:

- The original-image (原图) option has no effect; every image is recompressed.
- A GIF under the size limit is recompressed by `Compressor` into a still JPEG, so animation is lost.
- Combined with [TD-16](td-16-compressed-uploads-retain-the-source-mime-type.md), that JPEG is sent with the GIF file extension and MIME type.

Raised from P2 to P1 because GIF and original-image uploads are user-visible features.

Source: [CursorUtils.java:38](../../hipda/src/main/java/com/lichader/hipdanext/utils/CursorUtils.java#L38), [CursorUtils.java:45](../../hipda/src/main/java/com/lichader/hipdanext/utils/CursorUtils.java#L45), [UploadImgHelper.java:256](../../hipda/src/main/java/com/lichader/hipdanext/async/UploadImgHelper.java#L256).

**Improve:** Define one orientation representation, return explicitly for each case, and handle mirrored EXIF orientations deliberately. Base pass-through on an explicit "no rotation needed" result, so normally oriented images, untagged images, and GIFs qualify. Fix together with TD-16. **Verify:** Use real normal/rotated/mirrored fixtures and verify uploaded pixels. Upload a GIF under the size limit and confirm it stays animated; upload with the original-image option and confirm the uploaded bytes match the source.

**Update 2026-12-02:** fixed, together with [TD-16](td-16-compressed-uploads-retain-the-source-mime-type.md). `CursorUtils.getOrientationFromExif()` returns the rotation the upload compressor applies: 90, 180 or 270 for EXIF 6, 3 and 8, else 0. Mirrored orientations are 0 too, because the compressor can't flip; only an unchanged upload, which keeps the tag, shows them the right way round. `UploadImgHelperTest` uploads real JPEG, PNG and GIF files through Robolectric's native graphics.

The tests also correct the impact described above. AndroidX `ExifInterface` reports a missing orientation tag as 0 (undefined), and the old code passed 0 through, so untagged images (most PNGs and every GIF) were never affected: GIFs under the size limit kept their animation. The bug hit images tagged as normally oriented (EXIF 1), which cameras write for photos that need no rotation: for those the original-image (原图) option was ignored and the photo recompressed. Five of the test's eight cases fail on the old code; the GIF and untagged-JPEG cases pass on both.

[Review context, evidence definitions, and priorities](README.md).
