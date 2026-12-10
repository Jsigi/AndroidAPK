package app.randomphotoshare;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;

final class GalleryAccess {
    private GalleryAccess() {}

    private static String fullPermission() {
        return Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_IMAGES
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    static boolean allowed(Context context) {
        return context.checkSelfPermission(fullPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    static String[] permissions() {
        return Build.VERSION.SDK_INT >= 34
                ? new String[]{fullPermission(), Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED}
                : new String[]{fullPermission()};
    }
}
