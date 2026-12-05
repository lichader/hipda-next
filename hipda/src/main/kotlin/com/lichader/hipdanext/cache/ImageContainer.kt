package com.lichader.hipdanext.cache;

/**
 * downloaded image cache
 */
public class ImageContainer {

    private static LRUCache<String, ImageInfo> IMAGES = new LRUCache<>(1024);

    // Synchronized: the image loader's threads and the main thread look up the same addresses, and a
    // lookup that creates an entry must not race another one (TD-31).
    public static synchronized void markImageReady(String url, ImageInfo imageInfo) {
        IMAGES.put(url, imageInfo);
    }

    public static synchronized void markImageIdle(String url) {
        if (IMAGES.containsKey(url)) {
            IMAGES.get(url).setStatus(ImageInfo.IDLE);
        }
    }

    public static synchronized ImageInfo getImageInfo(String url) {
        ImageInfo imageInfo = IMAGES.get(url);
        if (imageInfo == null) {
            imageInfo = new ImageInfo(url);
            IMAGES.put(url, imageInfo);
        }
        return imageInfo;
    }

    /** Forgets every image, for when their files are deleted with the disk cache. */
    public static synchronized void clear() {
        IMAGES.clear();
    }

}
