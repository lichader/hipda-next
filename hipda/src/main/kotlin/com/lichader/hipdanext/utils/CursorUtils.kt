package com.lichader.hipdanext.utils;

import android.graphics.BitmapFactory;
import android.text.TextUtils;

import androidx.exifinterface.media.ExifInterface;

import java.io.File;

/**
 * http://hmkcode.com/android-display-selected-image-and-its-real-path/
 */
public class CursorUtils {

    public static ImageFileInfo getImageFileInfo(File imageFile) {
        if (!imageFile.exists())
            return null;

        ImageFileInfo result = new ImageFileInfo();
        result.setFilePath(imageFile.getAbsolutePath());
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;

        BitmapFactory.decodeFile(imageFile.getAbsolutePath(), options);
        int width = options.outWidth;
        int height = options.outHeight;
        String mime = Utils.nullToText(options.outMimeType);

        if (TextUtils.isEmpty(mime) || width <= 0 || height <= 0)
            return null;

        result.setMime(mime);
        result.setFileSize(imageFile.length());
        result.setWidth(width);
        result.setHeight(height);

        if (result.getOrientation() == -1) {
            int orientation = getOrientationFromExif(result.getFilePath());
            result.setOrientation(orientation);
        }
        return result;
    }

    /**
     * The clockwise rotation, in degrees, that the image's EXIF orientation asks for and the upload
     * compressor applies: 90, 180 or 270, else 0. Images without the tag (most PNGs, every GIF) are 0.
     * Mirrored orientations are 0 as well: the compressor cannot flip, so only an unchanged upload,
     * which keeps the tag, can show them the right way round.
     */
    static int getOrientationFromExif(String path) {
        try {
            ExifInterface exif = new ExifInterface(path);
            switch (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    return 90;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    return 180;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    return 270;
                default:
                    return 0;
            }
        } catch (Exception e) {
            Logger.e(e);
            return 0;
        }
    }

}

