package net.typeblog.socks;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.widget.Toast;

import net.typeblog.socks.util.Routes;
import net.typeblog.socks.util.AppLanguage;
import net.typeblog.socks.util.ExitCountry;
import net.typeblog.socks.util.Utility;
import net.typeblog.socks.util.ProfileManager;
import net.typeblog.socks.util.Socks5;
import net.typeblog.socks.util.SocksDnsRelay;

import java.io.File;
import java.io.IOException;
import java.net.DatagramSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static net.typeblog.socks.util.Constants.*;

public class SocksVpnService extends VpnService {
    class VpnBinder extends IVpnService.Stub {
        @Override
        public int getConnectionState() {
            return mState;
        }

        @Override
        public String getCountryCode() {
            return mCountryCode;
        }

        @Override
        public String getActiveProfile() {
            return mActiveProfile;
        }

        @Override
        public boolean isGuarded() {
            return mGuarded;
        }

        @Override
        public void setNotificationOptions(boolean persistent, String language) {
            mHandler.post(() -> {
                mPersistentNotification = persistent;
                mLanguage = language;
                if (mForeground || mPersistentNotification) {
                    updateNotification();
                } else {
                    VpnNotification.cancel(SocksVpnService.this);
                }
            });
        }

        @Override
        public void stop() {
            mHandler.post(() -> stopSession(VPN_IDLE));
        }

        @Override
        public void stopIfUnguarded() {
            mHandler.post(() -> {
                if (!mGuarded && mState == VPN_CONNECTED) {
                    stopSession(VPN_IDLE);
                }
            });
        }
    }

    private static final String TAG = SocksVpnService.class.getSimpleName();

    private static final long PROBE_INTERVAL_MS = 6000;
    private static final int PROBE_TIMEOUT_MS = 3000;
    private static final String TUN_ADDRESS = "10.233.249.1";
    private static final String TUN_PEER = "10.233.249.2";
    private static final int TUN_PREFIX = 30;
    private static final String TUN_NETMASK = "255.255.255.252";

    private ParcelFileDescriptor mInterface;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final ExecutorService mNetworkProbe = Executors.newCachedThreadPool(
            task -> new Thread(task, "socks-health-check"));
    private volatile int mState = VPN_IDLE;
    private volatile String mCountryCode, mActiveProfile;
    private volatile boolean mGuarded;
    private boolean mPersistentNotification, mForeground;
    private String mLanguage, mSocketPath;
    private int mCountryGeneration;
    private ConnectionConfig mConnectionConfig;
    private SocksDnsRelay mDnsRelay;
    private final IBinder mBinder = new VpnBinder();

    @Override
    public void onCreate() {
        super.onCreate();
        mPersistentNotification = VpnNotification.isPersistent(this);
        mLanguage = AppLanguage.get(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (mConnectionConfig != null) {
            return START_REDELIVER_INTENT;
        }
        if (intent == null || !intent.hasExtra(INTENT_NAME)) {
            if ((intent == null || !SERVICE_INTERFACE.equals(intent.getAction()))
                    && (Build.VERSION.SDK_INT < 29 || !isAlwaysOn())) {
                stopSelf(startId);
                return START_NOT_STICKY;
            }
            if (prepare(this) != null) {
                stopSelf(startId);
                return START_NOT_STICKY;
            }
            intent = Utility.vpnIntent(this, new ProfileManager(this).getDefault());
        }

        mConnectionConfig = new ConnectionConfig(intent);
        mLanguage = intent.getStringExtra(INTENT_LANGUAGE);
        mPersistentNotification = intent.getBooleanExtra(INTENT_PERSISTENT_NOTIFICATION, false);
        mGuarded = intent.getBooleanExtra(INTENT_KILL_SWITCH, false);
        mActiveProfile = intent.getStringExtra(INTENT_NAME);
        mCountryCode = null;
        mState = VPN_CONNECTING;
        startForeground(VpnNotification.ID, VpnNotification.build(this, mLanguage, mState, null));
        mForeground = true;

        Context localized = AppLanguage.localize(this, mLanguage);
        String name = DEFAULT_PROFILE.equals(mActiveProfile)
                ? localized.getString(R.string.prof_default) : mActiveProfile;
        boolean fullTunnel = mGuarded || intent.getBooleanExtra(INTENT_WEBRTC_PROTECTION, false);
        String route = fullTunnel ? ROUTE_ALL : intent.getStringExtra(INTENT_ROUTE);
        boolean perApp = !fullTunnel && intent.getBooleanExtra(INTENT_PER_APP, false);
        try {
            configure(localized, name, route, perApp, intent.getBooleanExtra(INTENT_APP_BYPASS, false),
                    intent.getStringArrayExtra(INTENT_APP_LIST), mConnectionConfig.ipv6);
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not establish the VPN interface", e);
        }
        if (mInterface == null) {
            stopSession(VPN_FAILED);
            return START_NOT_STICKY;
        }
        // The service retains its TUN descriptor even when neither forwarding process is running.
        stopForwarding();
        if (mGuarded) {
            probe(mConnectionConfig);
        } else if (startForwarding(mConnectionConfig, false)) {
            reportConnected(mConnectionConfig);
        } else {
            stopSession(VPN_FAILED);
            return START_NOT_STICKY;
        }
        return START_REDELIVER_INTENT;
    }

    private void probe(ConnectionConfig config) {
        mNetworkProbe.execute(() -> {
            boolean available = false;
            try (Socket ignored = Socks5.connect(config.server, config.port, config.user, config.password,
                    config.dns, config.dnsPort, PROBE_TIMEOUT_MS)) {
                available = true;
            } catch (IOException | IllegalArgumentException | SecurityException ignored) {
            }
            boolean result = available;
            mHandler.post(() -> onProbeResult(config, result));
        });
    }

    private void onProbeResult(ConnectionConfig config, boolean available) {
        if (mConnectionConfig != config || mInterface == null) {
            return;
        }
        boolean running = mState == VPN_CONNECTED
                && Utility.isPidRunning(new File(getFilesDir(), "tun2socks.pid"))
                && Utility.isPidRunning(new File(getFilesDir(), "pdnsd.pid"));
        if (available && (running || startForwarding(config, true))) {
            if (!running) {
                reportConnected(config);
            }
        } else if (mState != VPN_BLOCKED) {
            mCountryGeneration++;
            mCountryCode = null;
            mState = VPN_BLOCKED;
            stopForwarding();
            updateNotification();
        }
        mHandler.postDelayed(() -> {
            if (mConnectionConfig == config) {
                probe(config);
            }
        }, PROBE_INTERVAL_MS);
    }

    private void reportConnected(ConnectionConfig config) {
        mState = VPN_CONNECTED;
        mCountryCode = null;
        updateNotification();
        int generation = ++mCountryGeneration;
        mNetworkProbe.execute(() -> {
            String country = ExitCountry.lookup(config.server, config.port, config.user, config.password);
            mHandler.post(() -> {
                if (generation == mCountryGeneration && mState == VPN_CONNECTED) {
                    mCountryCode = country;
                    updateNotification();
                }
            });
        });
    }

    private void updateNotification() {
        if (mForeground || mPersistentNotification) {
            VpnNotification.show(this, mLanguage, mState, mCountryCode);
        }
    }

    @Override
    public void onRevoke() {
        mHandler.post(() -> stopSession(VPN_IDLE));
    }

    @Override
    public IBinder onBind(Intent intent) {
        return SERVICE_INTERFACE.equals(intent.getAction()) ? super.onBind(intent) : mBinder;
    }

    @Override
    public void onDestroy() {
        mHandler.removeCallbacksAndMessages(null);
        mNetworkProbe.shutdownNow();
        if (mConnectionConfig != null || mForeground) {
            releaseSession(VPN_IDLE);
        }
        super.onDestroy();
    }

    private void stopSession(int finalState) {
        releaseSession(finalState);
        stopSelf();
    }

    private void releaseSession(int finalState) {
        mState = VPN_DISCONNECTING;
        mConnectionConfig = null;
        mCountryGeneration++;
        mCountryCode = null;
        mActiveProfile = null;

        stopForwarding();
        if (mInterface != null) {
            try {
                mInterface.close();
            } catch (IOException e) {
                Log.w(TAG, "Could not close the VPN interface", e);
            } finally {
                mInterface = null;
            }
        }

        mGuarded = false;
        mState = finalState;
        if (mForeground) {
            stopForeground(!mPersistentNotification);
            mForeground = false;
        }
        if (mPersistentNotification) {
            updateNotification();
        } else {
            VpnNotification.cancel(this);
        }
    }

    private void stopForwarding() {
        if (mDnsRelay != null) {
            mDnsRelay.close();
            mDnsRelay = null;
        }
        Utility.killPidFile(getFilesDir() + "/tun2socks.pid");
        Utility.killPidFile(getFilesDir() + "/pdnsd.pid");
        if (mSocketPath != null) {
            new File(mSocketPath).delete();
            mSocketPath = null;
        }
    }

    private void configure(Context localized, String name, String route, boolean perApp, boolean bypass,
                           String[] apps, boolean ipv6) {
        Builder b = new Builder();
        b.setMtu(1500)
                .setSession(name)
                .addAddress(TUN_ADDRESS, TUN_PREFIX)
                .addDnsServer("8.8.8.8");

        if (ipv6) {
            // Route all IPv6 traffic
            b.addAddress("fdfe:dcba:9876::1", 126)
                    .addRoute("::", 0);
        }

        Routes.addRoutes(this, b, route);

        // Add the default DNS
        // Note that this DNS is just a stub.
        // Actual DNS requests will be redirected through pdnsd.
        b.addRoute("8.8.8.8", 32);

        boolean onlySelected = perApp && !bypass;
        if (!onlySelected) {
            try {
                b.addDisallowedApplication(getPackageName());
            } catch (PackageManager.NameNotFoundException e) {
                Log.w(TAG, "Could not exclude SocksDroid from the VPN", e);
            }
        }
        boolean hasAllowedApp = false;
        if (perApp && apps != null) {
            for (String item : apps) {
                String packageName = item.trim();
                if (TextUtils.isEmpty(packageName) || getPackageName().equals(packageName)) {
                    continue;
                }
                try {
                    if (onlySelected) {
                        b.addAllowedApplication(packageName);
                        hasAllowedApp = true;
                    } else {
                        b.addDisallowedApplication(packageName);
                    }
                } catch (PackageManager.NameNotFoundException ignored) {
                    // A saved app may not be installed on this device.
                }
            }
        }
        if (onlySelected && !hasAllowedApp) {
            Toast.makeText(this, localized.getString(R.string.app_selection_required), Toast.LENGTH_LONG).show();
            return;
        }

        mInterface = b.establish();
    }

    private boolean startForwarding(ConnectionConfig config, boolean guarded) {
        stopForwarding();
        try {
            int dnsPort = config.dnsPort;
            String dns = config.dns;
            if (guarded) {
                mDnsRelay = new SocksDnsRelay(config.server, config.port, config.user, config.password,
                        config.dns, config.dnsPort);
                dns = "127.0.0.1";
                dnsPort = mDnsRelay.getPort();
            }
            File dnsConfig = new File(getFilesDir(), guarded ? "pdnsd-guarded.conf" : "pdnsd.conf");
            int listenerPort;
            try (DatagramSocket portReservation = new DatagramSocket(0)) {
                listenerPort = portReservation.getLocalPort();
            }
            Utility.writePdnsdConfig(this, dnsConfig, guarded ? TUN_ADDRESS : "0.0.0.0",
                    listenerPort, dns, dnsPort);
            if (Utility.exec(getApplicationInfo().nativeLibraryDir + "/libpdnsd.so", "-c",
                    dnsConfig.toString()) != 0 && guarded) {
                stopForwarding();
                return false;
            }

            mSocketPath = getApplicationInfo().dataDir + "/tun-" + Long.toHexString(SystemClock.elapsedRealtime());
            int fd = mInterface.getFd();
            List<String> command = new ArrayList<>(Arrays.asList(
                    getApplicationInfo().nativeLibraryDir + "/libtun2socks.so",
                    "--netif-ipaddr", TUN_PEER,
                    "--netif-netmask", TUN_NETMASK,
                    "--socks-server-addr", config.server + ":" + config.port,
                    "--tunfd", Integer.toString(fd),
                    "--tunmtu", "1500",
                    "--loglevel", "3",
                    "--pid", getFilesDir() + "/tun2socks.pid",
                    "--sock", mSocketPath,
                    "--dnsgw", TUN_ADDRESS + ":" + listenerPort));
            if (config.user != null) {
                command.addAll(Arrays.asList("--username", config.user, "--password", config.password));
            }
            if (config.ipv6) {
                command.addAll(Arrays.asList("--netif-ip6addr", "fdfe:dcba:9876::2"));
            }
            if (config.udpGateway != null) {
                command.addAll(Arrays.asList("--udpgw-remote-server-addr", config.udpGateway));
            }
            if (Utility.exec(command.toArray(new String[0])) == 0) {
                long deadline = SystemClock.elapsedRealtime() + 5000;
                do {
                    if (System.sendfd(fd, mSocketPath) != -1) {
                        return true;
                    }
                    SystemClock.sleep(120);
                } while (SystemClock.elapsedRealtime() < deadline);
            }
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Could not start the forwarding processes", e);
        }
        stopForwarding();
        return false;
    }

    private static final class ConnectionConfig {
        final String server, user, password, dns, udpGateway;
        final int port, dnsPort;
        final boolean ipv6;

        ConnectionConfig(Intent intent) {
            server = intent.getStringExtra(INTENT_SERVER);
            port = intent.getIntExtra(INTENT_PORT, 1080);
            user = intent.getStringExtra(INTENT_USERNAME);
            password = intent.getStringExtra(INTENT_PASSWORD);
            dns = intent.getStringExtra(INTENT_DNS);
            dnsPort = intent.getIntExtra(INTENT_DNS_PORT, 53);
            ipv6 = intent.getBooleanExtra(INTENT_IPV6_PROXY, false);
            udpGateway = intent.getBooleanExtra(INTENT_WEBRTC_PROTECTION, false)
                    ? null : intent.getStringExtra(INTENT_UDP_GW);
        }
    }
}
