package dev.manat.focus;

import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Matrix;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;

public class FocusScreen extends AppCompatActivity {
    private Rules rules;
    private String pkg;
    private BlockInfo info;
    private TextView remaining;
    private final Runnable tick = this::render;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        pkg = getIntent().getStringExtra("package");
        rules = new Rules(getSharedPreferences("rules", MODE_PRIVATE));
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.focus_screen);
        LinearLayout layout = findViewById(R.id.composition);
        ImageView portrait = findViewById(R.id.portrait);
        // Keep the forehead star and the eyes in view on wide, shallow panels.
        portrait.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int width = portrait.getDrawable().getIntrinsicWidth();
            int height = portrait.getDrawable().getIntrinsicHeight();
            float scale = Math.max(v.getWidth() / (float) width, v.getHeight() / (float) height);
            Matrix crop = new Matrix();
            crop.setScale(scale, scale);
            crop.postTranslate((v.getWidth() - width * scale) * 0.59f, (v.getHeight() - height * scale) * 0.24f);
            portrait.setImageMatrix(crop);
        });
        var config = getResources().getConfiguration();
        if (config.screenWidthDp >= 600 && config.screenWidthDp > config.screenHeightDp) {
            layout.setOrientation(LinearLayout.HORIZONTAL);
            portrait.setLayoutParams(new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
            layout.findViewById(R.id.caption).setLayoutParams(new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        }
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (view, insets) -> {
            var safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(safe.left, safe.top, safe.right, safe.bottom);
            return insets;
        });
        String name = pkg;
        PackageManager pm = getPackageManager();
        try {
            var app = pm.getApplicationInfo(pkg, 0);
            name = app.loadLabel(pm).toString();
            ((ImageView)findViewById(R.id.blocked_icon)).setImageDrawable(app.loadIcon(pm));
        } catch (PackageManager.NameNotFoundException e) {
            findViewById(R.id.blocked_icon).setVisibility(View.GONE);
        }
        ((TextView)findViewById(R.id.blocked_name)).setText(getString(R.string.focus_app, name));
        remaining = findViewById(R.id.remaining);
        findViewById(R.id.continue_focus).setOnClickListener(v -> home());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() { home(); }
        });
    }

    private void home() {
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finishAndRemoveTask();
    }

    @Override protected void onResume() {
        super.onResume();
        info = null;
        render();
    }

    @Override protected void onPause() {
        remaining.removeCallbacks(tick);
        super.onPause();
    }

    private void render() {
        long now = System.currentTimeMillis();
        if (info == null || now >= info.refreshAt() || now >= info.endsAt() || info.refreshAt() - now > 60000) {
            ZoneId zone = ZoneId.systemDefault();
            info = BlockInfo.resolve(rules.all(), pkg, now, zone);
            if (info == null) { finishAndRemoveTask(); return; }
            var lines = new ArrayList<String>();
            int minute = Rules.weekMinute(Instant.ofEpochMilli(now).atZone(zone).toLocalDateTime());
            for (var schedule : info.schedules()) lines.add(schedule.name() + "  ·  " + schedule.activeHours(minute));
            ((TextView)findViewById(R.id.blocked_profiles)).setText(String.join("\n", lines));
            boolean continuous = info.endsAt() == Long.MAX_VALUE;
            ((TextView)findViewById(R.id.remaining_label)).setText(continuous ?
                    R.string.focus_allday : R.string.focus_remaining);
            remaining.setTextSize(continuous ? 24 : 42);
        }
        if (info.endsAt() == Long.MAX_VALUE) {
            remaining.setText(R.string.focus_ongoing);
            remaining.postDelayed(tick, info.refreshAt() - now);
        } else {
            long seconds = (info.endsAt() - now + 999) / 1000;
            remaining.setText(getString(R.string.focus_timer, seconds / 3600, seconds / 60 % 60, seconds % 60));
            remaining.postDelayed(tick, Math.min(info.refreshAt() - now, (info.endsAt() - now - 1) % 1000 + 1));
        }
    }
}
