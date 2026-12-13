package dev.manat.focus;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ProfileEditor extends ProfileScreen {
    private record App(String pkg, String label, ResolveInfo info) {}
    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final AppAdapter adapter = new AppAdapter();
    private final Set<String> selected = new LinkedHashSet<>();
    private List<App> apps = Collections.emptyList();
    private Rules rules;
    private String id;
    private int start, end;
    private EditText search, name;
    private TextInputLayout field;
    private TextView empty, help;
    private MaterialButton filter, from, until;
    private boolean selectedOnly, loaded;
    private RecyclerView list;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        rules = new Rules(getSharedPreferences("rules", MODE_PRIVATE));
        id = getIntent().getStringExtra("id");
        var profile = rules.get(id);
        if (id != null && (profile == null || profile.pending())) { finish(); return; }
        var content = new UpdateSource(this).content();
        var initial = profile == null ? null : profile.current();
        start = initial == null ? content.start() : initial.start();
        end = initial == null ? content.end() : initial.end();
        if (state != null) {
            start = state.getInt("start");
            end = state.getInt("end");
            selectedOnly = state.getBoolean("filter");
            selected.addAll(state.getStringArrayList("selected"));
        } else if (initial != null) selected.addAll(initial.apps());

        View root = getLayoutInflater().inflate(R.layout.editor, findViewById(android.R.id.content), false);
        list = new RecyclerView(this);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setItemAnimator(null);
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setLayoutParams(new RecyclerView.LayoutParams(-1, -2));
        adapter.header = header;
        View form = getLayoutInflater().inflate(R.layout.profile_form, header, false);
        if (!wide()) header.addView(form);
        getLayoutInflater().inflate(R.layout.app_list_header, header);
        list.setAdapter(adapter);
        arrange(root.findViewById(R.id.columns), form, list);
        showScreen(root);
        ((TextView)findViewById(R.id.heading)).setText(id == null ? "새 프로파일" : "프로파일 편집");
        findViewById(R.id.cancel).setOnClickListener(v -> finish());
        findViewById(R.id.save).setOnClickListener(v -> save());
        field = form.findViewById(R.id.name_field);
        name = form.findViewById(R.id.name);
        name.setText(state != null ? state.getString("name") : initial == null ? "" : initial.name());
        TextView tip = form.findViewById(R.id.tip);
        tip.setText(content.tip());
        tip.setVisibility(initial == null ? View.VISIBLE : View.GONE);
        from = form.findViewById(R.id.start);
        until = form.findViewById(R.id.end);
        help = form.findViewById(R.id.help);
        bindTime(from, true);
        bindTime(until, false);
        updateTime();
        View remove = form.findViewById(R.id.remove);
        remove.setVisibility(initial == null ? View.GONE : View.VISIBLE);
        remove.setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle("프로파일 삭제")
                .setMessage(initial.apps().isEmpty() ? "이 프로파일을 삭제할까요?" :
                        "24시간 뒤에 삭제됩니다. 그전까지 차단은 유지되며 삭제 예약을 취소할 수 있습니다.")
                .setNegativeButton("취소", null)
                .setPositiveButton("삭제", (d,w) -> { rules.delete(id); finish(); }).show());

        empty = header.findViewById(R.id.empty);
        filter = header.findViewById(R.id.filter);
        filter.setOnClickListener(v -> { selectedOnly = !selectedOnly; refresh(); });
        search = header.findViewById(R.id.search);
        if (state != null) search.setText(state.getString("query"));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) { refresh(); }
        });
        refresh();
        Set<String> linked = new HashSet<>(selected);
        loader.execute(() -> {
            List<App> result = launchableApps(linked);
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                apps = result;
                loaded = true;
                refresh();
            });
        });
    }

    private void save() {
        String title = name.getText().toString().trim();
        field.setError(title.isEmpty() ? "프로파일 이름을 입력하세요." : null);
        if (title.isEmpty() || start == end) {
            list.scrollToPosition(0);
            if (title.isEmpty()) name.requestFocus();
            return;
        }
        Rules.Schedule target = new Rules.Schedule(title, start, end, selected);
        if (id != null) {
            var previous = rules.get(id);
            if (previous == null || previous.pending()) {
                Toast.makeText(this, "변경된 프로파일을 다시 열어주세요.", Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
        }
        var saved = rules.save(id, target);
        if (saved.pending()) Toast.makeText(this, "차단 완화는 24시간 후 적용됩니다.", Toast.LENGTH_LONG).show();
        finish();
    }

    private void bindTime(MaterialButton button, boolean first) {
        String tag = first ? "start" : "end";
        if (getSupportFragmentManager().findFragmentByTag(tag) instanceof MaterialTimePicker restored)
            listen(restored, first);
        button.setOnClickListener(v -> {
            int minute = first ? start : end;
            MaterialTimePicker picker = new MaterialTimePicker.Builder().setTimeFormat(TimeFormat.CLOCK_24H)
                    .setHour(minute / 60).setMinute(minute % 60).setTitleText(first ? "차단 시작" : "차단 종료").build();
            listen(picker, first);
            picker.show(getSupportFragmentManager(), tag);
        });
    }

    private void listen(MaterialTimePicker picker, boolean first) {
        picker.addOnPositiveButtonClickListener(v -> {
            int value = picker.getHour() * 60 + picker.getMinute();
            if (first) start = value;
            else end = value;
            updateTime();
        });
    }

    private void updateTime() {
        from.setText("시작\n" + Rules.time(start));
        until.setText((end < start ? "다음 날 종료\n" : "종료\n") + Rules.time(end));
        help.setText(start == end ? "시작과 종료 시각을 다르게 선택하세요." : getString(R.string.delay));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("start", start);
        state.putInt("end", end);
        state.putString("name", name.getText().toString());
        state.putBoolean("filter", selectedOnly);
        state.putStringArrayList("selected", new ArrayList<>(selected));
        state.putString("query", search.getText().toString());
    }

    @Override protected void onDestroy() {
        loader.shutdownNow();
        super.onDestroy();
    }
    private List<App> launchableApps(Set<String> linked) {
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
        for (String pkg : linked) {
            if (excluded.add(pkg)) result.add(new App(pkg, "설치되지 않은 앱", null));
        }
        result.sort(Comparator.comparing(App::label, java.text.Collator.getInstance()));
        result.sort(Comparator.comparing(app -> !linked.contains(app.pkg())));
        return result;
    }

    private void refresh() {
        String query = search.getText().toString().trim().toLowerCase(Locale.ROOT);
        int previous = adapter.rows.size();
        adapter.rows.clear();
        for (App app : apps) {
            if (selectedOnly && !selected.contains(app.pkg())) continue;
            if (app.label().toLowerCase(Locale.ROOT).contains(query) || app.pkg().contains(query))
                adapter.rows.add(app);
        }
        filter.setText((selectedOnly ? "전체 보기 · " : "선택됨 ") + selected.size());
        filter.setIconResource(R.drawable.ic_check);
        empty.setVisibility(adapter.rows.isEmpty() ? View.VISIBLE : View.GONE);
        empty.setText(!loaded ? "앱을 불러오는 중…" : !query.isEmpty() ? "검색 결과가 없습니다." :
                selectedOnly ? "선택한 앱이 없습니다." : "선택할 앱이 없습니다.");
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
            Drawable icon = icons.get(app.pkg());
            if (icon == null) {
                icon = app.info() == null ? getPackageManager().getDefaultActivityIcon() :
                        app.info().loadIcon(getPackageManager());
                icons.put(app.pkg(), icon);
            }
            ((ImageView)view.findViewById(R.id.icon)).setImageDrawable(icon);
            ((TextView)view.findViewById(R.id.title)).setText(app.label());
            ((TextView)view.findViewById(R.id.package_name)).setText(app.pkg());
            CheckBox check = view.findViewById(R.id.linked);
            check.setChecked(selected.contains(app.pkg()));
            view.setSelected(check.isChecked());
            view.setOnClickListener(v -> {
                if (!selected.remove(app.pkg())) selected.add(app.pkg());
                if (selectedOnly) refresh();
                else {
                    check.setChecked(selected.contains(app.pkg()));
                    view.setSelected(check.isChecked());
                    filter.setText("선택됨 " + selected.size());
                }
            });
        }
    }
}
