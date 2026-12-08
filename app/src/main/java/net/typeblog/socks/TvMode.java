package net.typeblog.socks;

import android.app.UiModeManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;

final class TvMode {
    static final String PREF_KEY = "interface_controls";
    private static final String PREF_FILE = "device_interface";
    private TvMode() {}

    static String get(Context context) {
        return context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE)
                .getString(PREF_KEY, "auto");
    }

    static void set(Context context, String mode) {
        context.getSharedPreferences(PREF_FILE, Context.MODE_PRIVATE).edit()
                .putString(PREF_KEY, mode).apply();
    }

    static boolean useRemote(Context context) {
        String mode = get(context);
        if ("remote".equals(mode)) {
            return true;
        }
        if ("touch".equals(mode)) {
            return false;
        }
        UiModeManager uiMode = (UiModeManager) context.getSystemService(Context.UI_MODE_SERVICE);
        return (uiMode != null && uiMode.getCurrentModeType() == Configuration.UI_MODE_TYPE_TELEVISION)
                || context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK);
    }
}
