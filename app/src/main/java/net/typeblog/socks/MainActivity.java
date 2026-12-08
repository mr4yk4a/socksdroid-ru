package net.typeblog.socks;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Fragment;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ActivityInfo;
import android.net.VpnService;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.os.SystemClock;
import android.view.MenuItem;

import net.typeblog.socks.util.AppLanguage;
import net.typeblog.socks.util.ProfileManager;
import net.typeblog.socks.util.Utility;

import static net.typeblog.socks.util.Constants.*;

public class MainActivity extends Activity {
    private static final int REQUEST_VPN = 23;
    private static final String SETTINGS = "settings";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private IVpnService vpn;
    private boolean bound;
    private boolean requestingPermission;
    private boolean remoteControls;
    private int tileAction;
    private int state = VPN_IDLE;
    private int pendingState = VPN_IDLE;
    private long transitionUntil, transitionDeadline;
    private boolean startAcknowledged;
    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            refreshDashboard();
            handler.postDelayed(this, 300);
        }
    };
    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            vpn = IVpnService.Stub.asInterface(binder);
            syncNotificationOptions();
            refreshDashboard();
            runTileAction();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            vpn = null;
            refreshDashboard();
        }

        @Override
        public void onBindingDied(ComponentName name) {
            vpn = null;
            if (bound) {
                unbindService(connection);
                bindVpn();
            }
        }
    };

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(AppLanguage.localize(base, AppLanguage.get(base)));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        remoteControls = TvMode.useRemote(this);
        if (remoteControls) {
            setTheme(R.style.AppThemeTv);
        }
        super.onCreate(savedInstanceState);
        int orientation = remoteControls ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                : ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;
        if (getRequestedOrientation() != orientation) {
            setRequestedOrientation(orientation);
        }
        if (savedInstanceState == null) {
            tileAction = readTileAction(getIntent());
            getFragmentManager().beginTransaction()
                    .replace(android.R.id.content, new DashboardFragment()).commit();
        } else {
            requestingPermission = savedInstanceState.getBoolean("requestingPermission");
            tileAction = savedInstanceState.getInt("tileAction");
        }
        getFragmentManager().addOnBackStackChangedListener(this::updateToolbar);
        updateToolbar();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("requestingPermission", requestingPermission);
        state.putInt("tileAction", tileAction);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        tileAction = readTileAction(intent);
        refreshDashboard();
        runTileAction();
    }

    int readTileAction(Intent intent) {
        return TileActionActivity.NONE;
    }

    private void runTileAction() {
        if (vpn == null || tileAction == TileActionActivity.NONE) {
            return;
        }
        int action = tileAction;
        tileAction = TileActionActivity.NONE;
        boolean active = state == VPN_CONNECTED || state == VPN_BLOCKED;
        if (action == TileActionActivity.TOGGLE
                || (action == TileActionActivity.CONNECT && !active)
                || (action == TileActionActivity.DISCONNECT && active)) {
            toggleVpn();
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        bindVpn();
        handler.post(poll);
    }

    private void bindVpn() {
        bound = bindService(new Intent(this, SocksVpnService.class), connection, BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(poll);
        if (bound) {
            unbindService(connection);
            bound = false;
        }
        vpn = null;
        super.onStop();
    }

    void openSettings() {
        if (getFragmentManager().getBackStackEntryCount() == 0) {
            getFragmentManager().beginTransaction()
                    .replace(android.R.id.content, new ProfileFragment())
                    .addToBackStack(SETTINGS).commit();
        }
    }

    boolean usesRemoteControls() {
        return remoteControls;
    }

    private void updateToolbar() {
        if (getActionBar() == null) {
            return;
        }
        if (getFragmentManager().getBackStackEntryCount() > 0) {
            getActionBar().setTitle(R.string.dashboard_settings);
            getActionBar().setDisplayHomeAsUpEnabled(true);
            getActionBar().show();
        } else {
            getActionBar().hide();
            refreshDashboard();
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home && getFragmentManager().getBackStackEntryCount() > 0) {
            getFragmentManager().popBackStack();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    boolean isVpnRunning() {
        return state == VPN_CONNECTED || state == VPN_CONNECTING || state == VPN_BLOCKED;
    }

    void setPersistentNotification(boolean enabled) {
        getSharedPreferences(PREF, MODE_PRIVATE).edit()
                .putBoolean(PREF_PERSISTENT_NOTIFICATION, enabled).apply();
        syncNotificationOptions();
    }

    void syncNotificationOptions() {
        if (vpn != null) {
            try {
                vpn.setNotificationOptions(VpnNotification.isPersistent(this), AppLanguage.get(this));
                return;
            } catch (RemoteException e) {
                vpn = null;
            }
        }
        if (state == VPN_IDLE || state == VPN_FAILED) {
            if (VpnNotification.isPersistent(this)) {
                VpnNotification.show(this, AppLanguage.get(this), state, null);
            } else {
                VpnNotification.cancel(this);
            }
        }
    }

    void toggleVpn() {
        if (requestingPermission || state == VPN_CONNECTING || state == VPN_DISCONNECTING) {
            return;
        }
        if (state == VPN_CONNECTED || state == VPN_BLOCKED) {
            if (vpn == null) {
                return;
            }
            try {
                if (vpn.isGuarded()) {
                    new AlertDialog.Builder(this)
                            .setTitle(R.string.release_guard_title)
                            .setMessage(R.string.release_guard_confirm)
                            .setNegativeButton(android.R.string.cancel, null)
                            .setPositiveButton(R.string.release_guard_button, (dialog, which) -> disconnect())
                            .show();
                } else {
                    disconnect();
                }
            } catch (RemoteException e) {
                refreshDashboard();
            }
            return;
        }
        Intent permission = VpnService.prepare(this);
        if (permission == null) {
            connect();
        } else {
            requestingPermission = true;
            startActivityForResult(permission, REQUEST_VPN);
            refreshDashboard();
        }
    }

    private void disconnect() {
        if (vpn != null) {
            try {
                vpn.stop();
                showTransition(VPN_DISCONNECTING);
            } catch (RemoteException e) {
                refreshDashboard();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_VPN) {
            requestingPermission = false;
            if (resultCode == RESULT_OK) {
                connect();
            } else {
                refreshDashboard();
            }
        }
    }

    private void connect() {
        Utility.startVpn(this, new ProfileManager(this).getDefault());
        startAcknowledged = false;
        showTransition(VPN_CONNECTING);
    }

    private void showTransition(int transition) {
        pendingState = transition;
        long now = SystemClock.elapsedRealtime();
        transitionUntil = now + 480;
        transitionDeadline = now + 5000;
        refreshDashboard();
    }

    private void refreshDashboard() {
        int remoteState = VPN_IDLE;
        String country = null;
        String activeProfile = null;
        if (vpn != null) {
            try {
                remoteState = vpn.getConnectionState();
                if (remoteState == VPN_CONNECTED || remoteState == VPN_BLOCKED) {
                    activeProfile = vpn.getActiveProfile();
                    country = remoteState == VPN_CONNECTED ? vpn.getCountryCode() : null;
                }
            } catch (RemoteException e) {
                vpn = null;
            }
        }
        long now = SystemClock.elapsedRealtime();
        if (pendingState == VPN_CONNECTING) {
            startAcknowledged |= remoteState != VPN_IDLE;
        }
        if (pendingState != VPN_IDLE && now < transitionUntil) {
            state = pendingState;
        } else if (pendingState == VPN_CONNECTING && !startAcknowledged && now < transitionDeadline) {
            state = VPN_CONNECTING;
        } else if (pendingState == VPN_DISCONNECTING && (remoteState == VPN_CONNECTED
                || remoteState == VPN_BLOCKED) && now < transitionDeadline) {
            state = VPN_DISCONNECTING;
        } else {
            state = pendingState == VPN_CONNECTING && !startAcknowledged ? VPN_FAILED : remoteState;
            pendingState = VPN_IDLE;
        }
        Fragment visible = getFragmentManager().findFragmentById(android.R.id.content);
        if (visible instanceof DashboardFragment) {
            boolean canConnect = state == VPN_IDLE || state == VPN_FAILED;
            ((DashboardFragment) visible).render(state, (vpn != null || canConnect) && !requestingPermission,
                    country, activeProfile);
        }
    }
}
