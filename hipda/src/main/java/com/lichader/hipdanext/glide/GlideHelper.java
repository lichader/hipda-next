package com.lichader.hipdanext.glide;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.widget.ImageView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.load.resource.bitmap.CenterCrop;
import com.bumptech.glide.load.resource.bitmap.RoundedCorners;
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.mikepenz.google_material_typeface_library.GoogleMaterial;
import com.mikepenz.iconics.IconicsDrawable;

import com.lichader.hipdanext.async.BackgroundTasks;
import com.lichader.hipdanext.bean.HiSettingsHelper;
import com.lichader.hipdanext.ui.BaseFragment;
import com.lichader.hipdanext.ui.HiApplication;
import com.lichader.hipdanext.utils.HiUtils;
import com.lichader.hipdanext.utils.Logger;
import com.lichader.hipdanext.utils.UIUtils;
import com.lichader.hipdanext.utils.Utils;

import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.FileOutputStream;
import java.util.HashMap;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.fragment.app.Fragment;

public class GlideHelper {

    private static File AVATAR_CACHE_DIR;

    private static Drawable DEFAULT_USER_ICON;
    private static Drawable CURRENT_USER_ICON;
    public static File SYSTEM_AVATAR_FILE;
    public static File DEFAULT_AVATAR_FILE;

    final static long AVATAR_CACHE_MILLS = 3 * 24 * 60 * 60 * 1000;
    final static long AVATAR_404_CACHE_MILLS = 24 * 60 * 60 * 1000;

    public static void loadAvatar(BaseFragment fragment, ImageView view, String avatarUrl,
                                  HiSettingsHelper settings) {
        if (isOkToLoad(fragment)) {
            loadAvatar(Glide.with(fragment.getActivity()), view, avatarUrl, settings);
        }
    }

    public static void loadAvatar(RequestManager glide, ImageView view, String avatarUrl,
                                  HiSettingsHelper settings) {
        avatarUrl = Utils.nullToText(avatarUrl);
        if (settings.isCircleAvatar()) {
            glide.load(new AvatarModel(avatarUrl))
                    .diskCacheStrategy(DiskCacheStrategy.NONE)
                    .circleCrop()
                    .error(DEFAULT_USER_ICON)
                    .transition(DrawableTransitionOptions.withCrossFade())
                    .into(view);
        } else {
            glide.load(new AvatarModel(avatarUrl))
                    .diskCacheStrategy(DiskCacheStrategy.NONE)
                    .transform(new CenterCrop(), new RoundedCorners(Utils.dpToPx(4)))
                    .error(DEFAULT_USER_ICON)
                    .transition(DrawableTransitionOptions.withCrossFade())
                    .into(view);
        }
    }

    public static File getAvatarFile(Context ctx, String avatarUrl) {
        File f = null;
        try {
            f = Glide.with(ctx)
                    .download(avatarUrl)
                    .submit()
                    .get();
        } catch (Exception e) {
            Logger.e(e);
        }
        return f;
    }

    public static File getAvatarFile(String url) {
        if (url.contains(HiUtils.AvatarPath)) {
            int pathIndex = url.indexOf(HiUtils.AvatarPath);
            int markIndex = url.indexOf("?", pathIndex);
            String fn;
            if (markIndex > pathIndex) {
                fn = url.substring(pathIndex + HiUtils.AvatarPath.length(), markIndex);
            } else {
                fn = url.substring(pathIndex + HiUtils.AvatarPath.length());
            }
            return new File(AVATAR_CACHE_DIR, fn.replace("/", "_"));
        }
        return null;
    }

    public static void clearAvatarCache(String url) {
        File f = getAvatarFile(url);
        if (f != null && f.exists()) {
            f.delete();
        }
        AvatarModel.markClearCache(url);
    }

    public static void clearAvatarFiles() throws Exception {
        AVATAR_CACHE_DIR.delete();
    }

    public static boolean isOkToLoad(Context context) {
        Activity activity = UIUtils.findActivity(context);
        if (activity != null) {
            return !Utils.isDestroyed(activity);
        }
        return true;
    }

    public static boolean isOkToLoad(Fragment fragment) {
        return fragment != null && fragment.getActivity() != null && !fragment.isDetached();
    }

    /**
     * Sets the default avatars for the circle-avatar setting. Their files are written in the background if missing:
     * compressing the images on the main thread would hold up the screen.
     */
    public static void initDefaultFiles(HiSettingsHelper settings) {
        AVATAR_CACHE_DIR = Glide.getPhotoCacheDir(HiApplication.getAppContext(), "avatar");
        File dir = AVATAR_CACHE_DIR;
        BackgroundTasks.EXECUTOR.execute(() -> writeDefaultFiles(dir));

        HashMap<String, Drawable> avatars = defaultAvatars();
        if (settings.isCircleAvatar()) {
            DEFAULT_USER_ICON = avatars.get("circle");
            DEFAULT_AVATAR_FILE = new File(AVATAR_CACHE_DIR, "circle.png");
        } else {
            DEFAULT_USER_ICON = avatars.get("default");
            DEFAULT_AVATAR_FILE = new File(AVATAR_CACHE_DIR, "default.png");
        }
        SYSTEM_AVATAR_FILE = new File(AVATAR_CACHE_DIR, "system.png");
    }

    private static HashMap<String, Drawable> defaultAvatars() {
        HashMap<String, Drawable> avatars = new HashMap<>();
        avatars.put("circle", new IconicsDrawable(HiApplication.getAppContext(), GoogleMaterial.Icon.gmd_account_circle).color(Color.LTGRAY).sizeDp(64));
        avatars.put("default", new IconicsDrawable(HiApplication.getAppContext(), GoogleMaterial.Icon.gmd_account_box).color(Color.LTGRAY).sizeDp(64));
        avatars.put("system", new IconicsDrawable(HiApplication.getAppContext(), GoogleMaterial.Icon.gmd_info_outline).color(Color.LTGRAY).sizeDp(64));
        return avatars;
    }

    // Draws its own copies of the avatars: drawing changes a drawable's bounds, and the screen may be drawing
    // DEFAULT_USER_ICON. Each file is renamed into place once whole, so a reader never gets part of one.
    @WorkerThread
    private static synchronized void writeDefaultFiles(File dir) {
        HashMap<String, Drawable> avatars = defaultAvatars();
        for (String key : avatars.keySet()) {
            File file = new File(dir, key + ".png");
            if (file.exists())
                continue;
            File part = new File(dir, key + ".png.part");
            try (FileOutputStream out = new FileOutputStream(part)) {
                Bitmap b = drawableToBitmap(avatars.get(key));
                b.compress(Bitmap.CompressFormat.PNG, 100, out);
                b.recycle();
            } catch (Exception e) {
                Logger.e(e);
                continue;
            }
            if (!part.renameTo(file))
                part.delete();
        }
    }

    private static Bitmap drawableToBitmap(Drawable drawable) {
        if (drawable instanceof BitmapDrawable) {
            return ((BitmapDrawable) drawable).getBitmap();
        }

        Bitmap bitmap = Bitmap.createBitmap(drawable.getIntrinsicWidth(), drawable.getIntrinsicHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        drawable.setBounds(0, 0, canvas.getWidth(), canvas.getHeight());
        drawable.draw(canvas);

        return bitmap;
    }

    public static Drawable getCurrentUserIcon(HiSettingsHelper settings) {
        if (CURRENT_USER_ICON == null)
            refreshUserIcon(HiApplication.getAppContext(), settings);
        return CURRENT_USER_ICON;
    }

    public static void refreshUserIcon(Context context, HiSettingsHelper settings) {
        CURRENT_USER_ICON = null;
        String avatarUrl = HiUtils.getAvatarUrlByUid(settings.getUid());
        if (TextUtils.isEmpty(avatarUrl))
            return;
        Glide.with(context)
                .asDrawable()
                .load(new AvatarModel(avatarUrl))
                .diskCacheStrategy(DiskCacheStrategy.NONE)
                .circleCrop()
                .error(DEFAULT_USER_ICON)
                .into(new CustomTarget<Drawable>() {
                    @Override
                    public void onResourceReady(@NotNull Drawable resource, Transition<? super Drawable> transition) {
                        CURRENT_USER_ICON = resource;
                    }

                    @Override
                    public void onLoadCleared(@Nullable Drawable placeholder) {
                    }
                });
    }

}
