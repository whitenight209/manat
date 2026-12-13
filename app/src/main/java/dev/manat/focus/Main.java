package dev.manat.focus;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.core.view.WindowCompat;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;

public class Main extends AppCompatActivity {
    private record App(String pkg, String label, ResolveInfo info) {}
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final AppAdapter adapter = new AppAdapter();
    private List<App> apps = Collections.emptyList();
    private Rules rules;
    private Updates updates;
    private EditText search;
    private TextView status, summary, empty;
    private MaterialButton filter;
    private boolean scheduledOnly, loaded;
    private int generation;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        rules = new Rules(getSharedPreferences("rules", MODE_PRIVATE));
        scheduledOnly = state != null && state.getBoolean("scheduled");
        LinearLayout root = new LinearLayout(this);
        int gap = getResources().getDimensionPixelSize(R.dimen.gutter);
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            var safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
            view.setPadding(safe.left + gap, safe.top, safe.right + gap, safe.bottom);
            return insets;
        });
        RecyclerView list = new RecyclerView(this);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setItemAnimator(null);
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setLayoutParams(new RecyclerView.LayoutParams(MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        adapter.header = header;
        View overview = getLayoutInflater().inflate(R.layout.overview, header, false);
        if (getResources().getInteger(R.integer.columns) == 2) {
            ScrollView sidebar = new ScrollView(this);
            sidebar.addView(overview);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, MATCH_PARENT, 1);
            params.setMarginEnd(gap);
            root.addView(sidebar, params);
            root.addView(list, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1.18f));
        } else {
            root.addView(list, MATCH_PARENT, MATCH_PARENT);
            header.addView(overview);
        }
        getLayoutInflater().inflate(R.layout.app_list_header, header);
        list.setAdapter(adapter);
        setContentView(root);
        WindowCompat.getInsetsController(getWindow(), root)
                .setAppearanceLightNavigationBars(getResources().getBoolean(R.bool.light_bars));
        View art = overview.findViewById(R.id.art);
        overview.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            float width = v.getWidth() / getResources().getDisplayMetrics().scaledDensity;
            art.setVisibility(width < 278 ? View.GONE : View.VISIBLE);
        });
        updates = new androidx.lifecycle.ViewModelProvider(this).get(Updates.class);
        MaterialButton updateButton = overview.findViewById(R.id.updates);
        updates.app.observe(this, result -> updateButton.setText(result.release() == null ? "업데이트" : "새 버전"));
        updateButton.setOnClickListener(v -> new UpdateDialog().show(getSupportFragmentManager(), "updates"));
        status = overview.findViewById(R.id.status);
        summary = overview.findViewById(R.id.summary);
        empty = header.findViewById(R.id.empty);
        filter = header.findViewById(R.id.filter);
        filter.setOnClickListener(v -> {
            scheduledOnly = !scheduledOnly;
            refresh();
        });
        overview.findViewById(R.id.access).setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle("앱 차단을 위한 접근성 권한").setMessage(R.string.disclosure)
                .setNegativeButton("취소", null)
                .setPositiveButton("설정 열기", (dialog, which) ->
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))).show());
        search = header.findViewById(R.id.search);
        if (state != null) search.setText(state.getString("query"));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) { refresh(); }
        });
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("scheduled", scheduledOnly);
        state.putString("query", search.getText().toString());
        super.onSaveInstanceState(state);
    }

    @Override protected void onResume() {
        super.onResume();
        updates.automatic();
        refresh();
        int request = ++generation;
        loader.execute(() -> {
            List<App> result = launchableApps();
            runOnUiThread(() -> {
                if (isDestroyed() || request != generation) return;
                apps = result;
                loaded = true;
                refresh();
            });
        });
    }

    @Override protected void onDestroy() {
        loader.shutdownNow();
        super.onDestroy();
    }

    private List<App> launchableApps() {
        PackageManager pm = getPackageManager();
        Intent launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        Set<String> excluded = new HashSet<>(Arrays.asList(getPackageName(), "com.android.settings"));
        for (ResolveInfo info : pm.queryIntentActivities(home, 0)) excluded.add(info.activityInfo.packageName);
        List<App> result = new ArrayList<>();
        for (ResolveInfo info : pm.queryIntentActivities(launch, 0)) {
            String pkg = info.activityInfo.packageName;
            if (excluded.add(pkg)) result.add(new App(pkg, info.loadLabel(pm).toString(), info));
        }
        result.sort(Comparator.comparing(App::label, java.text.Collator.getInstance()));
        return result;
    }

    void refresh() {
        boolean enabled = getSystemService(AccessibilityManager.class)
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).stream()
                .anyMatch(s -> Guard.class.getName().equals(s.getResolveInfo().serviceInfo.name));
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        int count = 0;
        int previous = adapter.rows.size();
        adapter.rows.clear();
        for (App app : apps) {
            boolean scheduled = rules.read(app.pkg()).scheduled();
            if (scheduled) count++;
            if ((!scheduledOnly || scheduled) && app.label().toLowerCase(Locale.ROOT).contains(query))
                adapter.rows.add(app);
        }
        status.setText(enabled ? "앱 차단 켜짐" : "앱 차단 꺼짐");
        summary.setText(!enabled ? "접근성 서비스를 켜세요." :
                count == 0 ? "차단할 앱을 선택하세요." : "매일 앱 " + count + "개의 사용을 제한해요.");
        filter.setText(scheduledOnly ? "전체 보기" : "설정한 앱 " + count);
        filter.setIconResource(scheduledOnly ? R.drawable.ic_check : R.drawable.ic_schedule);
        empty.setVisibility(adapter.rows.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(!loaded ? "앱을 불러오는 중…" : !query.isEmpty() ? "검색 결과가 없습니다." :
                scheduledOnly ? "차단 시간을 설정한 앱이 없습니다." : "선택할 앱이 없습니다.");
        adapter.notifyItemRangeRemoved(1, previous);
        adapter.notifyItemRangeInserted(1, adapter.rows.size());
    }

    private static class Holder extends RecyclerView.ViewHolder {
        Holder(View view) { super(view); }
    }

    private class AppAdapter extends RecyclerView.Adapter<Holder> {
        View header;
        final List<App> rows = new ArrayList<>();
        final android.util.LruCache<String, Drawable> icons = new android.util.LruCache<>(48);
        @Override public int getItemCount() { return rows.size() + 1; }
        @Override public int getItemViewType(int position) { return position == 0 ? 0 : 1; }
        @Override public Holder onCreateViewHolder(ViewGroup parent, int type) {
            return new Holder(type == 0 ? header : getLayoutInflater().inflate(R.layout.app_row, parent, false));
        }
        @Override public void onBindViewHolder(Holder holder, int position) {
            if (position == 0) return;
            View view = holder.itemView;
            App app = rows.get(position - 1);
            view.setOnClickListener(v -> ScheduleDialog.open(Main.this, app.pkg(), app.label()));
            Drawable icon = icons.get(app.pkg());
            if (icon == null) {
                icon = app.info().loadIcon(getPackageManager());
                icons.put(app.pkg(), icon);
            }
            ((ImageView)view.findViewById(R.id.icon)).setImageDrawable(icon);
            ((TextView)view.findViewById(R.id.title)).setText(app.label());
            TextView hours = view.findViewById(R.id.hours);
            Rules.Rule rule = rules.read(app.pkg());
            hours.setText(rule.current().label() + (rule.due() == 0 ? "" : " · 변경 예약됨"));
            hours.setTextColor(MaterialColors.getColor(view, rule.scheduled() ?
                    com.google.android.material.R.attr.colorPrimary : com.google.android.material.R.attr.colorOnSurfaceVariant));

        }
    }
}
