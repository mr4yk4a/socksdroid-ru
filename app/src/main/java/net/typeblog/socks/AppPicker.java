package net.typeblog.socks;

import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextWatcher;
import android.text.Editable;
import android.text.style.RelativeSizeSpan;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;

import net.typeblog.socks.util.Profile;
import net.typeblog.socks.util.Utility;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class AppPicker {
    static Set<String> selectedPackages(Profile profile) {
        Set<String> packages = new LinkedHashSet<>();
        for (String line : profile.getAppList().split("\n")) {
            String name = line.trim();
            if (!name.isEmpty()) {
                packages.add(name);
            }
        }
        return packages;
    }

    static AlertDialog show(Context context, Profile profile, Runnable onSaved) {
        boolean remote = TvMode.useRemote(context);
        Set<String> selected = selectedPackages(profile);
        Handler ui = new Handler(Looper.getMainLooper());
        ExecutorService loader = Executors.newFixedThreadPool(2, task -> new Thread(task, "app-picker"));
        LayoutInflater inflater = LayoutInflater.from(context);
        View content = inflater.inflate(R.layout.app_picker, null);
        EditText search = content.findViewById(R.id.app_search);
        ListView list = content.findViewById(R.id.app_picker_list);
        if (remote) {
            list.setSelector(R.drawable.tv_list_selector);
            list.setFocusable(true);
            list.setNextFocusUpId(R.id.app_search);
            list.setNextFocusRightId(android.R.id.button1);
            search.setNextFocusDownId(R.id.app_picker_list);
            search.setNextFocusRightId(android.R.id.button1);
            search.setOnEditorActionListener((field, action, event) -> {
                if (action != EditorInfo.IME_ACTION_DONE) {
                    return false;
                }
                InputMethodManager keyboard = (InputMethodManager)
                        context.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (keyboard != null) {
                    keyboard.hideSoftInputFromWindow(field.getWindowToken(), 0);
                }
                list.requestFocus();
                return true;
            });
        }
        TextView empty = content.findViewById(R.id.app_picker_empty);
        View loading = content.findViewById(R.id.app_picker_loading);
        View panel = content.findViewById(R.id.app_picker_content);
        int viewport = context.getResources().getDisplayMetrics().heightPixels;
        panel.getLayoutParams().height = Math.min(panel.getLayoutParams().height, (int) (viewport * .52f));
        Set<String> initialSelection = new LinkedHashSet<>(selected);
        AppAdapter adapter = new AppAdapter(inflater, list, selected, ui, loader);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, row, index, id) -> {
            String name = adapter.getItem(index).packageName;
            if (!selected.remove(name)) {
                selected.add(name);
            }
            ((CheckedTextView) row).setChecked(selected.contains(name));
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                adapter.filter(value.toString());
                empty.setVisibility(adapter.getCount() == 0 ? View.VISIBLE : View.GONE);
            }
            @Override public void afterTextChanged(Editable value) {}
        });

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(profile.isBypassApp() ? R.string.app_picker_bypass : R.string.app_picker_proxy)
                .setView(content)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (ignored, which) -> {
                    profile.setAppList(Utility.join(new ArrayList<>(selected), "\n"));
                    onSaved.run();
                })
                .create();
        dialog.setOnDismissListener(ignored -> loader.shutdownNow());
        dialog.show();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
        if (remote) {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setNextFocusUpId(R.id.app_picker_list);
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setNextFocusUpId(R.id.app_picker_list);
        }

        loader.execute(() -> {
            List<AppEntry> entries;
            try {
                entries = loadEntries(context.getApplicationContext(), initialSelection);
            } catch (RuntimeException e) {
                entries = null;
            }
            List<AppEntry> result = entries;
            ui.post(() -> {
                if (!dialog.isShowing()) {
                    return;
                }
                loading.setVisibility(View.GONE);
                if (result == null) {
                    empty.setText(R.string.app_picker_error);
                    empty.setVisibility(View.VISIBLE);
                    return;
                }
                adapter.setEntries(result);
                search.setVisibility(View.VISIBLE);
                list.setVisibility(View.VISIBLE);
                empty.setVisibility(result.isEmpty() ? View.VISIBLE : View.GONE);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                if (remote && !result.isEmpty()) {
                    list.requestFocus();
                    list.setSelection(0);
                }
            });
        });
        return dialog;
    }

    private static List<AppEntry> loadEntries(Context context, Set<String> previouslySelected) {
        PackageManager packages = context.getPackageManager();
        List<AppEntry> entries = new ArrayList<>();
        Set<String> installed = new HashSet<>();
        for (ApplicationInfo app : packages.getInstalledApplications(0)) {
            if (Thread.currentThread().isInterrupted()) {
                return entries;
            }
            if (!app.packageName.equals(context.getPackageName())) {
                installed.add(app.packageName);
                entries.add(new AppEntry(app.packageName, app.loadLabel(packages).toString(), app));
            }
        }
        Collator collator = Collator.getInstance();
        Collections.sort(entries, (first, second) -> {
            int compare = collator.compare(first.label, second.label);
            return compare != 0 ? compare : first.packageName.compareTo(second.packageName);
        });
        for (String name : previouslySelected) {
            if (!installed.contains(name)) {
                entries.add(new AppEntry(name, name, null));
            }
        }
        return entries;
    }

    private static final class AppEntry {
        final String packageName, label, searchText;
        final ApplicationInfo app;

        AppEntry(String packageName, String label, ApplicationInfo app) {
            this.packageName = packageName;
            this.label = label;
            this.app = app;
            searchText = (label + " " + packageName).toLowerCase(Locale.ROOT);
        }
    }

    private static final class AppAdapter extends BaseAdapter {
        private final LayoutInflater inflater;
        private final ListView list;
        private final Set<String> selected;
        private final Handler ui;
        private final ExecutorService loader;
        private final PackageManager manager;
        private final int iconSize;
        private final Set<String> pendingIcons = new HashSet<>();
        private final LruCache<String, Drawable.ConstantState> icons = new LruCache<>(72);
        private List<AppEntry> entries = new ArrayList<>();
        private final List<AppEntry> visible = new ArrayList<>();

        AppAdapter(LayoutInflater inflater, ListView list, Set<String> selected, Handler ui,
                   ExecutorService loader) {
            this.inflater = inflater;
            this.list = list;
            this.selected = selected;
            this.ui = ui;
            this.loader = loader;
            manager = inflater.getContext().getPackageManager();
            iconSize = Math.round(34 * inflater.getContext().getResources().getDisplayMetrics().density);
        }

        void setEntries(List<AppEntry> entries) {
            this.entries = entries;
            filter("");
        }

        void filter(String text) {
            String query = text.trim().toLowerCase(Locale.ROOT);
            visible.clear();
            for (AppEntry entry : entries) {
                if (entry.searchText.contains(query)) {
                    visible.add(entry);
                }
            }
            notifyDataSetChanged();
            list.setSelection(0);
        }

        @Override public int getCount() { return visible.size(); }
        @Override public AppEntry getItem(int position) { return visible.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            CheckedTextView row = convertView instanceof CheckedTextView ? (CheckedTextView) convertView
                    : (CheckedTextView) inflater.inflate(R.layout.app_picker_row, parent, false);
            AppEntry entry = getItem(position);
            String title = entry.app == null
                    ? inflater.getContext().getString(R.string.app_not_installed, entry.packageName)
                    : entry.label + "\n" + entry.packageName;
            SpannableString label = new SpannableString(title);
            int detail = title.indexOf('\n');
            if (detail >= 0) {
                label.setSpan(new RelativeSizeSpan(.8f), detail + 1, title.length(),
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            row.setText(label);
            row.setTag(entry.packageName);
            row.setChecked(selected.contains(entry.packageName));
            Drawable.ConstantState cached = icons.get(entry.packageName);
            setIcon(row, cached == null ? manager.getDefaultActivityIcon() : cached.newDrawable());
            if (cached == null && entry.app != null && !loader.isShutdown()
                    && pendingIcons.add(entry.packageName)) {
                loader.execute(() -> loadIcon(entry));
            }
            return row;
        }

        private void loadIcon(AppEntry entry) {
            Drawable icon;
            try {
                icon = entry.app.loadIcon(manager);
            } catch (RuntimeException e) {
                icon = manager.getDefaultActivityIcon();
            }
            Drawable result = icon;
            ui.post(() -> {
                pendingIcons.remove(entry.packageName);
                if (loader.isShutdown()) {
                    return;
                }
                Drawable.ConstantState state = result.getConstantState();
                if (state != null) {
                    icons.put(entry.packageName, state);
                }
                CheckedTextView row = list.findViewWithTag(entry.packageName);
                if (row != null) {
                    setIcon(row, state == null ? result : state.newDrawable());
                }
            });
        }

        private void setIcon(CheckedTextView row, Drawable icon) {
            icon.setBounds(0, 0, iconSize, iconSize);
            row.setCompoundDrawablesRelative(icon, null, null, null);
        }
    }
}
