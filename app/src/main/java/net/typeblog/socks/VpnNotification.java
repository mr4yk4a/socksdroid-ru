package net.typeblog.socks;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import net.typeblog.socks.util.AppLanguage;

import java.util.Locale;

import static net.typeblog.socks.util.Constants.*;

final class VpnNotification {
    static final int ID = 1;
    private static final String CHANNEL = "socks_vpn_status";

    private VpnNotification() {}

    static boolean isPersistent(Context context) {
        return context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                .getBoolean(PREF_PERSISTENT_NOTIFICATION, false);
    }

    static Notification build(Context context, String language, int state, String country) {
        Context localized = AppLanguage.localize(context, language);
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL,
                    localized.getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW);
            manager(context).createNotificationChannel(channel);
            builder = new Notification.Builder(context, CHANNEL);
        } else {
            builder = new Notification.Builder(context);
        }
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) {
            flags |= PendingIntent.FLAG_IMMUTABLE;
        }
        PendingIntent contentIntent = PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class), flags);
        String location;
        if (state == VPN_CONNECTED && country != null && !country.isEmpty()) {
            Locale locale = localized.getResources().getConfiguration().locale;
            location = DashboardFragment.flagEmoji(country) + " " + new Locale("", country).getDisplayCountry(locale);
        } else if (state == VPN_CONNECTED && country == null) {
            location = localized.getString(R.string.country_detecting);
        } else {
            location = localized.getString(R.string.notification_country_unavailable);
        }
        return builder
                .setContentTitle(localized.getString(R.string.notification_title,
                        localized.getString(statusLabel(state))))
                .setContentText(location)
                .setSmallIcon(R.drawable.ic_vpn)
                .setContentIntent(contentIntent)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setPriority(Notification.PRIORITY_LOW)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
    }

    static int statusLabel(int state) {
        switch (state) {
            case VPN_CONNECTING: return R.string.status_connecting;
            case VPN_CONNECTED: return R.string.status_connected;
            case VPN_DISCONNECTING: return R.string.status_disconnecting;
            case VPN_FAILED: return R.string.status_failed;
            case VPN_BLOCKED: return R.string.status_blocked;
            default: return R.string.status_idle;
        }
    }

    static void show(Context context, String language, int state, String country) {
        manager(context).notify(ID, build(context, language, state, country));
    }

    static void cancel(Context context) {
        manager(context).cancel(ID);
    }

    private static NotificationManager manager(Context context) {
        return (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
    }
}
