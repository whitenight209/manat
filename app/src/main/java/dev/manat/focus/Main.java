package dev.manat.focus;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.*;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.text.DateFormat;
import java.util.*;

public class Main extends ProfileScreen {
    private Rules rules;
    private Updates updates;
    private LinearLayout cards;
    private TextView status, summary;
    private View access, granted;
    private AccessibilityManager accessibility;
    private final AccessibilityManager.AccessibilityStateChangeListener listener = enabled -> refreshAccess();
    private final Runnable refreshDue = this::refresh;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        rules = new Rules(getSharedPreferences("rules", MODE_PRIVATE));
        accessibility = getSystemService(AccessibilityManager.class);
        LinearLayout root = new LinearLayout(this);
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        View overview = getLayoutInflater().inflate(R.layout.overview, body, false);
        if (!wide()) body.addView(overview);
        getLayoutInflater().inflate(R.layout.profile_list, body);
        arrange(root, overview, scroll);
        showScreen(root);
        View art = overview.findViewById(R.id.art);
        overview.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            float width = v.getWidth() / getResources().getDisplayMetrics().scaledDensity;
            art.setVisibility(width < 278 ? View.GONE : View.VISIBLE);
        });
        updates = new ViewModelProvider(this).get(Updates.class);
        MaterialButton updateButton = findViewById(R.id.updates);
        updates.app.observe(this, result -> updateButton.setText(result.release() == null ? "업데이트" : "새 버전"));
        updateButton.setOnClickListener(v -> new UpdateDialog().show(getSupportFragmentManager(), "updates"));
        status = findViewById(R.id.status);
        summary = findViewById(R.id.summary);
        cards = findViewById(R.id.profiles);
        access = findViewById(R.id.access);
        granted = findViewById(R.id.granted);
        access.setOnClickListener(v -> new MaterialAlertDialogBuilder(this)
                .setTitle("앱 차단을 위한 접근성 권한").setMessage(R.string.disclosure)
                .setNegativeButton("취소", null)
                .setPositiveButton("설정 열기", (dialog, which) ->
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))).show());
        findViewById(R.id.add).setOnClickListener(v -> edit(null));
    }

    @Override protected void onResume() {
        super.onResume();
        updates.automatic();
        accessibility.addAccessibilityStateChangeListener(listener);
        refresh();
    }

    @Override protected void onPause() {
        accessibility.removeAccessibilityStateChangeListener(listener);
        cards.removeCallbacks(refreshDue);
        super.onPause();
    }

    private void refreshAccess() {
        boolean enabled = accessibility.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .stream().anyMatch(s -> Guard.class.getName().equals(s.getResolveInfo().serviceInfo.name)
                        && getPackageName().equals(s.getResolveInfo().serviceInfo.packageName));
        access.setVisibility(enabled ? View.GONE : View.VISIBLE);
        granted.setVisibility(enabled ? View.VISIBLE : View.GONE);
        status.setText(enabled ? "앱 차단 켜짐" : "앱 차단 꺼짐");
        summary.setText(enabled ? "프로파일 시간에 맞춰 차단합니다." : "접근성 권한이 필요합니다.");
    }

    private void refresh() {
        refreshAccess();
        cards.removeCallbacks(refreshDue);
        cards.removeAllViews();
        List<Rules.Profile> profiles = rules.all();
        long next = Long.MAX_VALUE;
        if (profiles.isEmpty()) {
            View card = card("첫 프로파일 만들기", "매일 반복할 차단 시간 설정",
                    "공부나 업무처럼 집중할 시간을 정하고 차단할 앱을 연결하세요.");
            card.setOnClickListener(v -> edit(null));
        }
        for (var profile : profiles) {
            var schedule = profile.current();
            String label = linkedApps(schedule, 3);
            if (profile.pending()) {
                label += "\n" + (profile.target() == null ? "삭제 예약됨" : "변경 예약됨") + " · " + date(profile.due());
                next = Math.min(next, profile.due());
            }
            card(schedule.name(), schedule.hours(), label).setOnClickListener(v -> edit(profile.id()));
        }
        if (next != Long.MAX_VALUE) cards.postDelayed(refreshDue, Math.max(1, next - System.currentTimeMillis()));
    }

    private View card(String title, String hours, String apps) {
        View view = getLayoutInflater().inflate(R.layout.profile_card, cards, false);
        ((TextView)view.findViewById(R.id.title)).setText(title);
        ((TextView)view.findViewById(R.id.hours)).setText(hours);
        ((TextView)view.findViewById(R.id.apps)).setText(apps);
        cards.addView(view);
        return view;
    }

    private String linkedApps(Rules.Schedule schedule, int limit) {
        if (schedule.apps().isEmpty()) return "연결된 앱 없음 · 탭하여 연결";
        List<String> names = new ArrayList<>();
        PackageManager pm = getPackageManager();
        for (String pkg : schedule.apps()) {
            if (names.size() == limit) break;
            try { names.add(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()); }
            catch (PackageManager.NameNotFoundException e) { names.add(pkg); }
        }
        return "앱 " + schedule.apps().size() + "개 · " + String.join(", ", names)
                + (schedule.apps().size() > limit ? " 외" : "");
    }

    private String date(long millis) {
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(millis));
    }

    private void edit(String id) {
        var profile = rules.get(id);
        if (id != null && profile == null) { refresh(); return; }
        if (profile == null || !profile.pending()) {
            startActivity(new Intent(this, ProfileEditor.class).putExtra("id", id));
            return;
        }
        var old = profile.current();
        var target = profile.target();
        String message = old.hours() + "\n" + linkedApps(old, Integer.MAX_VALUE) + "\n\n" + date(profile.due());
        if (target == null) message += "에 삭제됩니다.";
        else message += "까지 두 일정이 모두 적용됩니다.\n\n변경 후 · " + target.name() + "\n"
                + target.hours() + "\n" + linkedApps(target, Integer.MAX_VALUE);
        new MaterialAlertDialogBuilder(this).setTitle(old.name()).setMessage(message)
                .setPositiveButton("예약 취소", (d,w) -> { rules.cancel(id); refresh(); })
                .setNegativeButton("닫기", null).show();
    }
}
