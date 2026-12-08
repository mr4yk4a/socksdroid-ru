package net.typeblog.socks.util;

import android.content.Context;
import android.content.Intent;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.os.SystemClock;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.io.OutputStream;
import java.io.FileOutputStream;
import java.util.List;

import net.typeblog.socks.R;
import net.typeblog.socks.SocksVpnService;
import static net.typeblog.socks.util.Constants.*;

public class Utility {
    private static final String TAG = Utility.class.getSimpleName();

    public static int exec(String... cmd) {
        try {
            Process p = Runtime.getRuntime().exec(cmd);

            return p.waitFor();
        } catch (Exception e) {
            return -1;
        }
    }

    public static void killPidFile(String path) {
        File pidFile = new File(path);
        try {
            int pid = readPid(pidFile);
            if (pid <= 0 || pid == android.os.Process.myPid()) {
                return;
            }
            Os.kill(pid, OsConstants.SIGTERM);
            long deadline = SystemClock.elapsedRealtime() + 350;
            while (isPidRunning(pid) && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(25);
            }
            if (isPidRunning(pid)) {
                Os.kill(pid, OsConstants.SIGKILL);
            }
        } catch (IOException | NumberFormatException | ErrnoException ignored) {
        } finally {
            if (pidFile.exists() && !pidFile.delete()) {
                Log.w(TAG, "Could not remove a forwarding PID file");
            }
        }
    }

    public static String join(List<String> list, String separator) {
        if (list.isEmpty()) return "";

        StringBuilder ret = new StringBuilder();

        for (String s : list) {
            ret.append(s).append(separator);
        }

        return ret.substring(0, ret.length() - separator.length());
    }

    public static void writePdnsdConfig(Context context, File config, String listeningAddress,
                                        int listeningPort, String dns, int port) throws IOException {
        String conf = context.getString(R.string.pdnsd_conf)
                .replace("{DIR}", context.getFilesDir().toString())
                .replace("{LISTEN}", listeningAddress)
                .replace("{LISTEN_PORT}", Integer.toString(listeningPort))
                .replace("{IP}", dns)
                .replace("{PORT}", Integer.toString(port));
        try (OutputStream out = new FileOutputStream(config)) {
            out.write(conf.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        new File(context.getFilesDir(), "pdnsd.cache").createNewFile();
    }

    public static boolean isPidRunning(File pidFile) {
        try {
            return isPidRunning(readPid(pidFile));
        } catch (IOException | NumberFormatException ignored) {
            return false;
        }
    }

    private static boolean isPidRunning(int pid) {
        if (pid <= 0) {
            return false;
        }
        try {
            Os.kill(pid, 0);
            return true;
        } catch (ErrnoException e) {
            return false;
        }
    }

    private static int readPid(File pidFile) throws IOException {
        try (BufferedReader reader = new BufferedReader(new FileReader(pidFile))) {
            String firstLine = reader.readLine();
            return firstLine == null ? 0 : Integer.parseInt(firstLine.trim());
        }
    }

    public static void startVpn(Context context, Profile profile) {
        context.startService(vpnIntent(context, profile));
    }

    public static Intent vpnIntent(Context context, Profile profile) {
        Intent i = new Intent(context, SocksVpnService.class)
                .putExtra(INTENT_NAME, profile.getName())
                .putExtra(INTENT_LANGUAGE, AppLanguage.get(context))
                .putExtra(INTENT_PERSISTENT_NOTIFICATION, context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                        .getBoolean(PREF_PERSISTENT_NOTIFICATION, false))
                .putExtra(INTENT_SERVER, profile.getServer())
                .putExtra(INTENT_PORT, profile.getPort())
                .putExtra(INTENT_ROUTE, profile.getRoute())
                .putExtra(INTENT_DNS, profile.getDns())
                .putExtra(INTENT_DNS_PORT, profile.getDnsPort())
                .putExtra(INTENT_PER_APP, profile.isPerApp())
                .putExtra(INTENT_WEBRTC_PROTECTION, profile.protectsWebRtc())
                .putExtra(INTENT_KILL_SWITCH, profile.hasKillSwitch())
                .putExtra(INTENT_IPV6_PROXY, profile.hasIPv6());

        if (profile.isUserPw()) {
            i.putExtra(INTENT_USERNAME, profile.getUsername())
                    .putExtra(INTENT_PASSWORD, profile.getPassword());
        }

        if (profile.isPerApp()) {
            i.putExtra(INTENT_APP_BYPASS, profile.isBypassApp())
                    .putExtra(INTENT_APP_LIST, profile.getAppList().split("\n"));
        }

        if (profile.hasUDP()) {
            i.putExtra(INTENT_UDP_GW, profile.getUDPGW());
        }

        return i;
    }
}
