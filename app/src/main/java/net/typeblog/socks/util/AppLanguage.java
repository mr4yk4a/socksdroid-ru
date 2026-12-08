package net.typeblog.socks.util;

import android.content.Context;
import android.content.res.Configuration;

import java.util.Locale;

import static net.typeblog.socks.util.Constants.PREF;
import static net.typeblog.socks.util.Constants.PREF_UI_LANGUAGE;

public final class AppLanguage {
    private AppLanguage() {}

    public static String get(Context context) {
        String systemLanguage = context.getResources().getConfiguration().locale.getLanguage();
        return context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getString(PREF_UI_LANGUAGE, "ru".equals(systemLanguage) ? "ru" : "en");
    }

    public static void set(Context context, String language) {
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .edit().putString(PREF_UI_LANGUAGE, language).apply();
    }

    public static Context localize(Context context, String language) {
        if (!isSupported(language)) {
            return context;
        }
        Configuration configuration = new Configuration(context.getResources().getConfiguration());
        configuration.setLocale(Locale.forLanguageTag(language));
        return context.createConfigurationContext(configuration);
    }

    static boolean isSupported(String language) {
        return "ru".equals(language) || "en".equals(language);
    }
}
