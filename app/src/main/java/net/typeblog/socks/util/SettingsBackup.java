package net.typeblog.socks.util;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static net.typeblog.socks.util.Constants.*;

public final class SettingsBackup {
    private static final String FORMAT = "SocksDroid settings";
    private static final int VERSION = 1;
    private static final int MAX_BYTES = 1024 * 1024;

    private final SharedPreferences preferences;

    public SettingsBackup(Context context) {
        this(context.getSharedPreferences(PREF, Context.MODE_PRIVATE));
    }

    SettingsBackup(SharedPreferences preferences) {
        this.preferences = preferences;
    }

    public byte[] exportSettings() throws IOException, JSONException {
        Map<String, ?> snapshot = preferences.getAll();
        List<String> names = new ArrayList<>();
        names.add(DEFAULT_PROFILE);
        String savedNames = (String) snapshot.get(PREF_PROFILE);
        if (savedNames != null && !savedNames.isEmpty()) {
            for (String name : savedNames.split("\n")) {
                names.add(name);
            }
        }
        JSONArray profiles = new JSONArray();
        for (String name : names) {
            Profile profile = new Profile(preferences, name);
            JSONObject settings = new JSONObject();
            for (String[] fields : new String[][]{Profile.TEXT_FIELDS, Profile.NUMBER_FIELDS, Profile.FLAG_FIELDS}) {
                for (String field : fields) {
                    settings.put(field, snapshot.get(profile.key(field)));
                }
            }
            profiles.put(new JSONObject().put("name", name).put("settings", settings));
        }
        Object active = snapshot.get(PREF_LAST_PROFILE);
        JSONObject backup = new JSONObject().put("format", FORMAT).put("version", VERSION)
                .put("active", names.contains(active) ? active : DEFAULT_PROFILE)
                .put("profiles", profiles).put("language", snapshot.get(PREF_UI_LANGUAGE))
                .put("persistent_notification", snapshot.get(PREF_PERSISTENT_NOTIFICATION));
        byte[] data = backup.toString(2).getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_BYTES) {
            throw new IOException("Backup is too large");
        }
        return data;
    }

    public SharedPreferences.Editor readSettings(InputStream input) throws IOException, JSONException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        for (int count; (count = input.read(buffer)) != -1; ) {
            if (data.size() + count > MAX_BYTES) {
                throw new IOException("Backup is too large");
            }
            data.write(buffer, 0, count);
        }
        JSONTokener parser = new JSONTokener(data.toString("UTF-8"));
        Object value = parser.nextValue();
        if (!(value instanceof JSONObject) || parser.nextClean() != 0) {
            throw new JSONException("Invalid backup");
        }
        JSONObject backup = (JSONObject) value;
        if (!FORMAT.equals(backup.get("format")) || !Integer.valueOf(VERSION).equals(backup.get("version"))) {
            throw new JSONException("Unsupported backup format");
        }
        String active = readString(backup, "active");
        JSONArray profiles = backup.getJSONArray("profiles");
        Set<String> uniqueNames = new HashSet<>();
        List<String> customNames = new ArrayList<>();
        SharedPreferences.Editor editor = preferences.edit().clear();
        for (int i = 0; i < profiles.length(); i++) {
            JSONObject entry = profiles.getJSONObject(i);
            String name = readString(entry, "name");
            if (name.isEmpty() || !name.equals(name.trim()) || name.indexOf('\n') >= 0
                    || !uniqueNames.add(name)) {
                throw new JSONException("Invalid profile name");
            }
            if (!DEFAULT_PROFILE.equals(name)) {
                customNames.add(name);
            }
            readProfile(new Profile(preferences, name), entry.getJSONObject("settings"), editor);
        }
        if (!uniqueNames.contains(DEFAULT_PROFILE) || !uniqueNames.contains(active)) {
            throw new JSONException("Missing default or active profile");
        }
        String language = backup.has("language") ? readString(backup, "language")
                : preferences.getString(PREF_UI_LANGUAGE, null);
        if (language != null) {
            if (!AppLanguage.isSupported(language)) {
                throw new JSONException("Unsupported interface language");
            }
            editor.putString(PREF_UI_LANGUAGE, language);
        }
        Object persistent = backup.has("persistent_notification")
                ? backup.get("persistent_notification") : preferences.getAll().get(PREF_PERSISTENT_NOTIFICATION);
        if (persistent != null) {
            if (!(persistent instanceof Boolean)) {
                throw new JSONException("Invalid notification setting");
            }
            editor.putBoolean(PREF_PERSISTENT_NOTIFICATION, (Boolean) persistent);
        }
        return editor.putString(PREF_PROFILE, Utility.join(customNames, "\n"))
                .putString(PREF_LAST_PROFILE, active);
    }

    private static void readProfile(Profile profile, JSONObject settings,
                                    SharedPreferences.Editor editor) throws JSONException {
        int fieldCount = 0;
        for (String field : Profile.TEXT_FIELDS) {
            if (settings.has(field)) {
                String value = readString(settings, field);
                if (field.equals("route") && !ROUTE_ALL.equals(value) && !ROUTE_CHN.equals(value)) {
                    throw new JSONException("Invalid route");
                }
                if (field.equals("dns") && !value.matches("[a-zA-Z0-9.:_%+-]*")) {
                    throw new JSONException("Invalid DNS address");
                }
                editor.putString(profile.key(field), value);
                fieldCount++;
            }
        }
        for (String field : Profile.NUMBER_FIELDS) {
            if (settings.has(field)) {
                Object value = settings.get(field);
                if (!(value instanceof Integer)) {
                    throw new JSONException("Invalid number");
                }
                editor.putInt(profile.key(field), (Integer) value);
                fieldCount++;
            }
        }
        for (String field : Profile.FLAG_FIELDS) {
            if (settings.has(field)) {
                Object value = settings.get(field);
                if (!(value instanceof Boolean)) {
                    throw new JSONException("Invalid flag");
                }
                editor.putBoolean(profile.key(field), (Boolean) value);
                fieldCount++;
            }
        }
        if (fieldCount != settings.length()) {
            throw new JSONException("Unknown profile setting");
        }
    }

    private static String readString(JSONObject object, String key) throws JSONException {
        Object value = object.get(key);
        if (!(value instanceof String)) {
            throw new JSONException("Invalid text");
        }
        return (String) value;
    }
}
