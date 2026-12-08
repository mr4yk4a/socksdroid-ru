package net.typeblog.socks;

import android.app.Fragment;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import net.typeblog.socks.util.ProfileManager;

import java.util.Locale;

import static net.typeblog.socks.util.Constants.*;

public final class DashboardFragment extends Fragment {
    private ConnectionOrb orb;
    private TextView status, hint, countryName, flag, profileName;
    private String selectedProfile;
    private boolean remoteControls;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        MainActivity activity = (MainActivity) getActivity();
        remoteControls = activity.usesRemoteControls();
        View view = inflater.inflate(remoteControls ? R.layout.dashboard_tv : R.layout.dashboard, container, false);
        orb = view.findViewById(R.id.connection_orb);
        status = view.findViewById(R.id.connection_status);
        hint = view.findViewById(R.id.connection_hint);
        countryName = view.findViewById(R.id.country_name);
        flag = view.findViewById(R.id.country_flag);
        profileName = view.findViewById(R.id.dashboard_profile_name);
        orb.setOnClickListener(button -> activity.toggleVpn());
        view.findViewById(R.id.open_settings).setOnClickListener(button -> activity.openSettings());
        view.findViewById(R.id.open_profile).setOnClickListener(button -> activity.openSettings());
        render(VPN_IDLE, false, null, null);
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        selectedProfile = new ProfileManager(getActivity()).getDefault().getName();
        if (remoteControls && orb != null) {
            orb.requestFocus();
        }
    }

    @Override
    public void onDestroyView() {
        orb = null;
        status = hint = countryName = flag = profileName = null;
        super.onDestroyView();
    }

    void render(int state, boolean ready, String country, String activeProfile) {
        if (orb == null) {
            return;
        }
        boolean connected = state == VPN_CONNECTED;
        boolean changing = state == VPN_CONNECTING || state == VPN_DISCONNECTING;
        int hintText;
        switch (state) {
            case VPN_CONNECTING:
                hintText = R.string.hint_connecting;
                break;
            case VPN_CONNECTED:
                hintText = R.string.action_disconnect;
                break;
            case VPN_DISCONNECTING:
                hintText = R.string.hint_disconnecting;
                break;
            case VPN_FAILED:
                hintText = R.string.action_retry;
                break;
            case VPN_BLOCKED:
                hintText = R.string.hint_blocked;
                break;
            default:
                hintText = R.string.action_connect;
        }
        orb.setConnectionState(state);
        orb.setEnabled(remoteControls || (ready && !changing));
        if (remoteControls && getView() != null && getView().findFocus() == null) {
            orb.requestFocus();
        }
        String action = getString(hintText);
        if (!action.equals(hint.getText())) {
            hint.setText(action);
            orb.setContentDescription(state == VPN_BLOCKED ? getString(R.string.action_disconnect) : action);
        }
        setText(status, getString(VpnNotification.statusLabel(state)));

        String profile = activeProfile == null ? selectedProfile : activeProfile;
        setText(profileName, profile == null || DEFAULT_PROFILE.equals(profile)
                ? getString(R.string.prof_default) : profile);
        if (!connected || country == null || country.isEmpty()) {
            setText(flag, "\uD83C\uDF10");
            int text = !connected ? R.string.country_idle
                    : country == null ? R.string.country_detecting : R.string.country_unknown;
            setText(countryName, getString(text));
            return;
        }
        Locale language = getResources().getConfiguration().locale;
        setText(flag, flagEmoji(country));
        setText(countryName, new Locale("", country).getDisplayCountry(language));
    }

    static String flagEmoji(String country) {
        return new String(new int[]{0x1F1E6 + country.charAt(0) - 'A',
                0x1F1E6 + country.charAt(1) - 'A'}, 0, 2);
    }

    private static void setText(TextView view, String text) {
        if (!text.contentEquals(view.getText())) {
            view.setText(text);
        }
    }
}
