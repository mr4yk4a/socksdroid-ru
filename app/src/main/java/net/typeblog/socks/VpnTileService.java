package net.typeblog.socks;

import android.annotation.TargetApi;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.drawable.Icon;
import android.net.VpnService;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.os.SystemClock;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import net.typeblog.socks.util.AppLanguage;
import net.typeblog.socks.util.ProfileManager;
import net.typeblog.socks.util.Utility;

import static net.typeblog.socks.util.Constants.*;

@TargetApi(24)
public final class VpnTileService extends TileService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private IVpnService vpn;
    private boolean listening, bound;
    private int pendingState = VPN_IDLE;
    private long pendingUntil;
    private int shownState = -1;
    private String shownSubtitle;
    private final Runnable update = new Runnable() {
        @Override
        public void run() {
            updateTile();
            if (listening) {
                handler.postDelayed(this, 400);
            }
        }
    };
    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            if (listening) {
                vpn = IVpnService.Stub.asInterface(binder);
                updateTile();
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            vpn = null;
            updateTile();
        }

        @Override
        public void onBindingDied(ComponentName name) {
            unbindVpn();
            if (listening) {
                bindVpn();
            }
        }
    };

    @Override
    public void onStartListening() {
        super.onStartListening();
        listening = true;
        shownState = -1;
        bindVpn();
        handler.removeCallbacks(update);
        update.run();
    }

    @Override
    public void onStopListening() {
        stopListening();
        super.onStopListening();
    }

    @Override
    public void onDestroy() {
        stopListening();
        super.onDestroy();
    }

    private void bindVpn() {
        if (!bound) {
            bound = bindService(new Intent(this, SocksVpnService.class), connection, BIND_AUTO_CREATE);
        }
    }

    private void unbindVpn() {
        if (bound) {
            unbindService(connection);
            bound = false;
        }
        vpn = null;
    }

    private void stopListening() {
        listening = false;
        handler.removeCallbacks(update);
        unbindVpn();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (isLocked()) {
            unlockAndRun(this::toggleVpn);
        } else {
            toggleVpn();
        }
    }

    private void toggleVpn() {
        if (vpn == null) {
            openApp(TileActionActivity.TOGGLE);
            return;
        }
        try {
            int state = currentState();
            switch (state) {
                case VPN_CONNECTED:
                case VPN_BLOCKED:
                    if (vpn.isGuarded()) {
                        openApp(TileActionActivity.DISCONNECT);
                    } else {
                        vpn.stopIfUnguarded();
                        showPending(VPN_DISCONNECTING);
                    }
                    break;
                case VPN_IDLE:
                case VPN_FAILED:
                    if (VpnService.prepare(this) != null) {
                        openApp(TileActionActivity.CONNECT);
                    } else {
                        Intent start = Utility.vpnIntent(this, new ProfileManager(this).getDefault());
                        if (Build.VERSION.SDK_INT >= 26) {
                            startForegroundService(start);
                        } else {
                            startService(start);
                        }
                        showPending(VPN_CONNECTING);
                    }
                    break;
                default:
                    // Wait for the existing transition.
            }
        } catch (RemoteException e) {
            openApp(TileActionActivity.TOGGLE);
        } catch (IllegalStateException | SecurityException e) {
            // The visible Activity can request VPN consent and start a service on restricted devices.
            openApp(TileActionActivity.CONNECT);
        }
    }

    private void openApp(int action) {
        Intent launch = new Intent(this, TileActionActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(TileActionActivity.EXTRA_ACTION, action);
        if (Build.VERSION.SDK_INT >= 34) {
            PendingIntent pending = PendingIntent.getActivity(this, action, launch,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            startActivityAndCollapse(pending);
        } else {
            startActivityAndCollapse(launch);
        }
    }

    private void showPending(int state) {
        pendingState = state;
        pendingUntil = SystemClock.elapsedRealtime() + 3500;
        updateTile();
    }

    private int currentState() throws RemoteException {
        int state = vpn.getConnectionState();
        boolean waitingToStart = pendingState == VPN_CONNECTING
                && (state == VPN_IDLE || state == VPN_FAILED);
        boolean waitingToStop = pendingState == VPN_DISCONNECTING
                && (state == VPN_CONNECTED || state == VPN_BLOCKED);
        if ((waitingToStart || waitingToStop) && SystemClock.elapsedRealtime() < pendingUntil) {
            return pendingState;
        }
        pendingState = VPN_IDLE;
        return state;
    }

    private void updateTile() {
        Tile tile = listening ? getQsTile() : null;
        if (tile == null) {
            return;
        }
        int state = VPN_IDLE;
        boolean ready = vpn != null;
        if (ready) {
            try {
                state = currentState();
            } catch (RemoteException e) {
                ready = false;
            }
        }
        int displayState;
        if (!ready || state == VPN_CONNECTING || state == VPN_DISCONNECTING) {
            displayState = Tile.STATE_UNAVAILABLE;
        } else if (state == VPN_CONNECTED || state == VPN_BLOCKED) {
            displayState = Tile.STATE_ACTIVE;
        } else {
            displayState = Tile.STATE_INACTIVE;
        }
        String subtitle = AppLanguage.localize(this, AppLanguage.get(this))
                .getString(VpnNotification.statusLabel(state));
        if (displayState == shownState && subtitle.equals(shownSubtitle)) {
            return;
        }
        tile.setState(displayState);
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_quick_sd));
        tile.setContentDescription(getString(R.string.app_name) + " · " + subtitle);
        if (Build.VERSION.SDK_INT >= 29) {
            tile.setSubtitle(subtitle);
        }
        tile.updateTile();
        shownState = displayState;
        shownSubtitle = subtitle;
    }
}
