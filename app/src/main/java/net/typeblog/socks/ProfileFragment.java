package net.typeblog.socks;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.preference.CheckBoxPreference;
import android.preference.EditTextPreference;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.preference.ListPreference;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.ViewGroup;
import android.widget.Toolbar;
import android.view.View;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Toast;

import net.typeblog.socks.util.AppLanguage;
import net.typeblog.socks.util.Profile;
import net.typeblog.socks.util.ProfileManager;
import net.typeblog.socks.util.SettingsBackup;

import org.json.JSONException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

import static net.typeblog.socks.util.Constants.*;

public class ProfileFragment extends PreferenceFragment implements Preference.OnPreferenceClickListener, Preference.OnPreferenceChangeListener {
    private static final int REQUEST_EXPORT = 1;
    private static final int REQUEST_IMPORT = 2;
    private static final String BACKUP_MIME = "application/json";

    private ProfileManager mManager;
    private Profile mProfile;

    private ListPreference mPrefProfile, mPrefRoutes, mPrefLanguage, mPrefControls;
    private EditTextPreference mPrefServer, mPrefPort, mPrefUsername, mPrefPassword,
            mPrefDns, mPrefDnsPort, mPrefUDPGW;
    private Preference mPrefAppList;
    private CheckBoxPreference mPrefUserpw, mPrefPerApp, mPrefAppBypass, mPrefIPv6,
            mPrefUDP, mPrefAuto, mPrefWebRtc, mPrefKillSwitch, mPrefNotification;
    private AlertDialog mAppPickerDialog;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addPreferencesFromResource(R.xml.settings);
        mManager = new ProfileManager(getActivity().getApplicationContext());
        initPreferences();
        initTvActions();
        reload();
    }

    private boolean usesRemote() {
        return ((MainActivity) getActivity()).usesRemoteControls();
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return inflater.inflate(R.layout.profile_settings, container, false);
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Toolbar toolbar = view.findViewById(R.id.settings_toolbar);
        toolbar.setNavigationOnClickListener(button -> getFragmentManager().popBackStack());
        if (!usesRemote()) {
            toolbar.inflateMenu(R.menu.main);
            toolbar.setOnMenuItemClickListener(this::onOptionsItemSelected);
        }
        if (usesRemote()) {
            ListView list = view.findViewById(android.R.id.list);
            list.setSelector(R.drawable.tv_list_selector);
            list.setFocusable(true);
            list.requestFocus();
        }
    }

    private void initTvActions() {
        if (!usesRemote()) {
            getPreferenceScreen().removePreference(findPreference("tv_profile_actions"));
            return;
        }
        bindAction("tv_profile_add", this::addProfile);
        bindAction("tv_profile_delete", this::removeProfile);
        bindAction("tv_backup_export", this::confirmBackupExport);
        bindAction("tv_backup_import", () -> openBackupPicker(false));
    }

    private void bindAction(String key, Runnable action) {
        findPreference(key).setOnPreferenceClickListener(preference -> {
            action.run();
            return true;
        });
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.prof_add) {
            addProfile();
            return true;
        } else if (id == R.id.prof_del) {
            removeProfile();
            return true;
        } else if (id == R.id.backup_export) {
            confirmBackupExport();
            return true;
        } else if (id == R.id.backup_import) {
            openBackupPicker(false);
            return true;
        } else {
            return super.onOptionsItemSelected(item);
        }
    }

    private void confirmBackupExport() {
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.backup_export)
                .setMessage(R.string.backup_credentials)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> openBackupPicker(true))
                .show();
    }

    @Override
    public boolean onPreferenceClick(Preference p) {
        mAppPickerDialog = AppPicker.show(getActivity(), mProfile, this::updateAppSummary);
        return true;
    }

    @Override
    public void onDestroyView() {
        if (mAppPickerDialog != null) {
            mAppPickerDialog.dismiss();
            mAppPickerDialog = null;
        }
        super.onDestroyView();
    }

    @Override
    public boolean onPreferenceChange(Preference p, Object newValue) {
        if (p == mPrefLanguage) {
            AppLanguage.set(getActivity(), newValue.toString());
            getActivity().recreate();
            return true;
        } else if (p == mPrefControls) {
            TvMode.set(getActivity(), newValue.toString());
            getActivity().recreate();
            return true;
        } else if (p == mPrefNotification) {
            ((MainActivity) getActivity()).setPersistentNotification((Boolean) newValue);
            return true;
        } else if (p == mPrefProfile) {
            String name = newValue.toString();
            mProfile = mManager.getProfile(name);
            mManager.switchDefault(name);
            reload();
            return true;
        } else if (p == mPrefServer) {
            mProfile.setServer(newValue.toString());
            resetTextN(mPrefServer, newValue);
            return true;
        } else if (p == mPrefPort) {
            if (TextUtils.isEmpty(newValue.toString()))
                return false;

            mProfile.setPort(Integer.parseInt(newValue.toString()));
            resetTextN(mPrefPort, newValue);
            return true;
        } else if (p == mPrefUserpw) {
            mProfile.setIsUserpw(Boolean.parseBoolean(newValue.toString()));
            return true;
        } else if (p == mPrefUsername) {
            mProfile.setUsername(newValue.toString());
            resetTextN(mPrefUsername, newValue);
            return true;
        } else if (p == mPrefPassword) {
            mProfile.setPassword(newValue.toString());
            resetTextN(mPrefPassword, newValue);
            return true;
        } else if (p == mPrefRoutes) {
            mProfile.setRoute(newValue.toString());
            mPrefRoutes.setSummary(mPrefRoutes.getEntries()[mPrefRoutes.findIndexOfValue(newValue.toString())]);
            return true;
        } else if (p == mPrefDns) {
            mProfile.setDns(newValue.toString());
            resetTextN(mPrefDns, newValue);
            return true;
        } else if (p == mPrefDnsPort) {
            if (TextUtils.isEmpty(newValue.toString()))
                return false;

            mProfile.setDnsPort(Integer.parseInt(newValue.toString()));
            resetTextN(mPrefDnsPort, newValue);
            return true;
        } else if (p == mPrefPerApp) {
            mProfile.setIsPerApp(Boolean.parseBoolean(newValue.toString()));
            return true;
        } else if (p == mPrefWebRtc) {
            mProfile.setWebRtcProtection((Boolean) newValue);
            updateRoutingPreferences();
            return true;
        } else if (p == mPrefKillSwitch) {
            mProfile.setKillSwitch((Boolean) newValue);
            updateRoutingPreferences();
            return true;
        } else if (p == mPrefAppBypass) {
            mProfile.setIsBypassApp(Boolean.parseBoolean(newValue.toString()));
            return true;
        } else if (p == mPrefIPv6) {
            mProfile.setHasIPv6(Boolean.parseBoolean(newValue.toString()));
            return true;
        } else if (p == mPrefUDP) {
            mProfile.setHasUDP(Boolean.parseBoolean(newValue.toString()));
            return true;
        } else if (p == mPrefUDPGW) {
            mProfile.setUDPGW(newValue.toString());
            resetTextN(mPrefUDPGW, newValue);
            return true;
        } else if (p == mPrefAuto) {
            mProfile.setAutoConnect(Boolean.parseBoolean(newValue.toString()));
            return true;
        } else {
            return false;
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == Activity.RESULT_OK && data != null && data.getData() != null) {
            if (requestCode == REQUEST_EXPORT) {
                exportBackup(data.getData());
            } else if (requestCode == REQUEST_IMPORT) {
                importBackup(data.getData());
            }
        }
    }

    private void openBackupPicker(boolean export) {
        Intent picker = new Intent(export ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(export ? BACKUP_MIME : "*/*");
        if (export) {
            picker.putExtra(Intent.EXTRA_TITLE, "SocksDroid-backup.json");
        }
        try {
            startActivityForResult(picker, export ? REQUEST_EXPORT : REQUEST_IMPORT);
        } catch (android.content.ActivityNotFoundException e) {
            if (!export) {
                picker.setAction(Intent.ACTION_GET_CONTENT);
                try {
                    startActivityForResult(picker, REQUEST_IMPORT);
                    return;
                } catch (android.content.ActivityNotFoundException ignored) {
                    // Some TV firmwares do not include a file picker.
                }
            }
            showMessage(R.string.backup_picker_error);
        }
    }

    private void exportBackup(Uri uri) {
        Activity activity = getActivity();
        new Thread(() -> {
            try {
                byte[] backup = new SettingsBackup(activity).exportSettings();
                try (OutputStream output = activity.getContentResolver().openOutputStream(uri, "wt")) {
                    if (output == null) {
                        throw new IOException("Cannot open backup");
                    }
                    output.write(backup);
                }
                activity.runOnUiThread(() -> showMessage(R.string.backup_exported));
            } catch (IOException | JSONException | SecurityException e) {
                activity.runOnUiThread(() -> showMessage(R.string.backup_export_error));
            }
        }, "settings-export").start();
    }

    private void importBackup(Uri uri) {
        Activity activity = getActivity();
        new Thread(() -> {
            try (InputStream input = activity.getContentResolver().openInputStream(uri)) {
                if (input == null) {
                    throw new IOException("Cannot open backup");
                }
                SharedPreferences.Editor restore = new SettingsBackup(activity).readSettings(input);
                activity.runOnUiThread(() -> confirmRestore(restore));
            } catch (IOException | JSONException | SecurityException e) {
                activity.runOnUiThread(() -> showMessage(R.string.backup_import_error));
            }
        }, "settings-import").start();
    }

    private void confirmRestore(SharedPreferences.Editor restore) {
        if (!isAdded()) {
            return;
        }
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.backup_import)
                .setMessage(R.string.backup_replace)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    if (restore.commit()) {
                        mProfile = mManager.getDefault();
                        reload();
                        MainActivity activity = (MainActivity) getActivity();
                        activity.syncNotificationOptions();
                        showMessage(activity.isVpnRunning() ? R.string.backup_imported_running
                                : R.string.backup_imported);
                        if (!AppLanguage.get(activity).equals(activity.getResources().getConfiguration()
                                .locale.getLanguage())) {
                            activity.recreate();
                        }
                    } else {
                        showMessage(R.string.backup_save_error);
                    }
                })
                .show();
    }

    private void showMessage(int message) {
        if (isAdded()) {
            Toast.makeText(getActivity(), message, Toast.LENGTH_LONG).show();
        }
    }

    private void initPreferences() {
        findPreference("app_version").setSummary(BuildConfig.VERSION_NAME);
        mPrefLanguage = (ListPreference) findPreference(PREF_UI_LANGUAGE);
        mPrefLanguage.setOnPreferenceChangeListener(this);
        mPrefControls = (ListPreference) findPreference(TvMode.PREF_KEY);
        mPrefControls.setOnPreferenceChangeListener(this);
        mPrefNotification = (CheckBoxPreference) findPreference(PREF_PERSISTENT_NOTIFICATION);
        mPrefNotification.setOnPreferenceChangeListener(this);
        Preference vpnSettings = findPreference("android_vpn_settings");
        if (Build.VERSION.SDK_INT >= 24) {
            vpnSettings.setIntent(new Intent(Settings.ACTION_VPN_SETTINGS));
        } else {
            vpnSettings.setEnabled(false);
        }
        mPrefProfile = (ListPreference) findPreference(PREF_PROFILE);
        mPrefServer = (EditTextPreference) findPreference(PREF_SERVER_IP);
        mPrefPort = (EditTextPreference) findPreference(PREF_SERVER_PORT);
        mPrefUserpw = (CheckBoxPreference) findPreference(PREF_AUTH_USERPW);
        mPrefUsername = (EditTextPreference) findPreference(PREF_AUTH_USERNAME);
        mPrefPassword = (EditTextPreference) findPreference(PREF_AUTH_PASSWORD);
        mPrefRoutes = (ListPreference) findPreference(PREF_ADV_ROUTE);
        mPrefDns = (EditTextPreference) findPreference(PREF_ADV_DNS);
        mPrefDnsPort = (EditTextPreference) findPreference(PREF_ADV_DNS_PORT);
        mPrefPerApp = (CheckBoxPreference) findPreference(PREF_ADV_PER_APP);
        mPrefAppBypass = (CheckBoxPreference) findPreference(PREF_ADV_APP_BYPASS);
        mPrefAppList = findPreference(PREF_ADV_APP_LIST);
        mPrefIPv6 = (CheckBoxPreference) findPreference(PREF_IPV6_PROXY);
        mPrefUDP = (CheckBoxPreference) findPreference(PREF_UDP_PROXY);
        mPrefUDPGW = (EditTextPreference) findPreference(PREF_UDP_GW);
        mPrefAuto = (CheckBoxPreference) findPreference(PREF_ADV_AUTO_CONNECT);
        mPrefWebRtc = (CheckBoxPreference) findPreference(PREF_ADV_WEBRTC_PROTECTION);
        mPrefKillSwitch = (CheckBoxPreference) findPreference(PREF_ADV_KILL_SWITCH);

        mPrefProfile.setOnPreferenceChangeListener(this);
        mPrefServer.setOnPreferenceChangeListener(this);
        mPrefPort.setOnPreferenceChangeListener(this);
        mPrefUserpw.setOnPreferenceChangeListener(this);
        mPrefUsername.setOnPreferenceChangeListener(this);
        mPrefPassword.setOnPreferenceChangeListener(this);
        mPrefRoutes.setOnPreferenceChangeListener(this);
        mPrefDns.setOnPreferenceChangeListener(this);
        mPrefDnsPort.setOnPreferenceChangeListener(this);
        mPrefPerApp.setOnPreferenceChangeListener(this);
        mPrefAppBypass.setOnPreferenceChangeListener(this);
        mPrefAppList.setOnPreferenceClickListener(this);
        mPrefIPv6.setOnPreferenceChangeListener(this);
        mPrefUDP.setOnPreferenceChangeListener(this);
        mPrefUDPGW.setOnPreferenceChangeListener(this);
        mPrefAuto.setOnPreferenceChangeListener(this);
        mPrefWebRtc.setOnPreferenceChangeListener(this);
        mPrefKillSwitch.setOnPreferenceChangeListener(this);
    }

    private void reload() {
        if (mProfile == null) {
            mProfile = mManager.getDefault();
        }

        mPrefLanguage.setValue(AppLanguage.get(getActivity()));
        mPrefLanguage.setSummary(mPrefLanguage.getEntry());
        mPrefControls.setValue(TvMode.get(getActivity()));
        mPrefControls.setSummary(mPrefControls.getEntry());
        mPrefNotification.setChecked(VpnNotification.isPersistent(getActivity()));
        String[] profiles = mManager.getProfiles();
        String[] displayNames = profiles.clone();
        displayNames[0] = getString(R.string.prof_default);
        mPrefProfile.setEntries(displayNames);
        mPrefProfile.setEntryValues(profiles);
        mPrefProfile.setValue(mProfile.getName());
        mPrefRoutes.setValue(mProfile.getRoute());
        resetList(mPrefProfile, mPrefRoutes);

        mPrefUserpw.setChecked(mProfile.isUserPw());
        mPrefPerApp.setChecked(mProfile.isPerApp());
        mPrefAppBypass.setChecked(mProfile.isBypassApp());
        mPrefIPv6.setChecked(mProfile.hasIPv6());
        mPrefUDP.setChecked(mProfile.hasUDP());
        mPrefAuto.setChecked(mProfile.autoConnect());
        mPrefWebRtc.setChecked(mProfile.protectsWebRtc());
        mPrefKillSwitch.setChecked(mProfile.hasKillSwitch());
        updateRoutingPreferences();

        mPrefServer.setText(mProfile.getServer());
        mPrefPort.setText(String.valueOf(mProfile.getPort()));
        mPrefUsername.setText(mProfile.getUsername());
        mPrefPassword.setText(mProfile.getPassword());
        mPrefDns.setText(mProfile.getDns());
        mPrefDnsPort.setText(String.valueOf(mProfile.getDnsPort()));
        mPrefUDPGW.setText(mProfile.getUDPGW());
        resetText(mPrefServer, mPrefPort, mPrefUsername, mPrefPassword, mPrefDns, mPrefDnsPort, mPrefUDPGW);

        updateAppSummary();
    }

    private void updateAppSummary() {
        int count = AppPicker.selectedPackages(mProfile).size();
        mPrefAppList.setSummary(getResources().getQuantityString(R.plurals.apps_selected, count, count));
    }

    private void updateRoutingPreferences() {
        boolean fullTunnel = mProfile.protectsWebRtc() || mProfile.hasKillSwitch();
        mPrefRoutes.setEnabled(!fullTunnel);
        mPrefPerApp.setEnabled(!fullTunnel);
        mPrefUDP.setEnabled(!mProfile.protectsWebRtc());
    }
    private void resetList(ListPreference... pref) {
        for (ListPreference p : pref)
            p.setSummary(p.getEntry());
    }

    private void resetText(EditTextPreference... pref) {
        for (EditTextPreference p : pref) {
            if ((p.getEditText().getInputType() & InputType.TYPE_TEXT_VARIATION_PASSWORD) != InputType.TYPE_TEXT_VARIATION_PASSWORD) {
                p.setSummary(p.getText());
            } else {
                if (p.getText().length() > 0)
                    p.setSummary(String.format(Locale.US,
                            String.format(Locale.US, "%%0%dd", p.getText().length()), 0)
                            .replace("0", "*"));
                else
                    p.setSummary("");
            }
        }
    }

    private void resetTextN(EditTextPreference pref, Object newValue) {
        if ((pref.getEditText().getInputType() & InputType.TYPE_TEXT_VARIATION_PASSWORD) != InputType.TYPE_TEXT_VARIATION_PASSWORD) {
            pref.setSummary(newValue.toString());
        } else {
            String text = newValue.toString();
            if (text.length() > 0)
                pref.setSummary(String.format(Locale.US,
                        String.format(Locale.US, "%%0%dd", text.length()), 0)
                        .replace("0", "*"));
            else
                pref.setSummary("");
        }
    }

    private void addProfile() {
        final EditText e = new EditText(getActivity());
        e.setSingleLine(true);

        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.prof_add)
                .setView(e)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    String name = e.getText().toString().trim();

                    if (!TextUtils.isEmpty(name)) {
                        Profile p = mManager.addProfile(name);

                        if (p != null) {
                            mProfile = p;
                            reload();
                            return;
                        }
                    }

                    Toast.makeText(getActivity(),
                            String.format(getString(R.string.err_add_prof), name),
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, (d, which) -> {

                })
                .create().show();
    }

    private void removeProfile() {
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.prof_del)
                .setMessage(getString(R.string.prof_del_confirm, mPrefProfile.getEntry()))
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    if (!mManager.removeProfile(mProfile.getName())) {
                        Toast.makeText(getActivity(),
                                getString(R.string.err_del_prof, mPrefProfile.getEntry()),
                                Toast.LENGTH_SHORT).show();
                    } else {
                        mProfile = mManager.getDefault();
                        reload();
                    }
                })
                .setNegativeButton(android.R.string.cancel, (d, which) -> {

                })
                .create().show();
    }

}
