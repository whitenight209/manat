package dev.manat.focus;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.content.Intent;
import java.time.LocalDateTime;

public class Guard extends AccessibilityService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String active;
    private Rules rules;
    private final Runnable fallback = () -> {
        if (active != null && performGlobalAction(GLOBAL_ACTION_HOME)) active = null;
    };
    private final Runnable check = new Runnable() {
        public void run() {
            handler.removeCallbacks(this);
            if (active == null) return;
            LocalDateTime now = LocalDateTime.now();
            Rules.State state = rules.state(active, Rules.weekMinute(now));
            if (state == Rules.State.UNLINKED) return;
            if (state == Rules.State.BLOCKED) {
                startActivity(new Intent(Guard.this, FocusScreen.class)
                        .putExtra("package", active)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
                // Some launchers restrict background activities. Fall back to Home only
                // if the blocked app still owns the foreground after the launch.
                handler.postDelayed(fallback, 1200);
                return;
            }
            handler.postDelayed(this, (60 - now.getSecond()) * 1000L - now.getNano() / 1_000_000);
        }
    };
    @Override protected void onServiceConnected() { rules = new Rules(getSharedPreferences("rules",0)); }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getPackageName() == null || rules == null) return;
        handler.removeCallbacks(fallback);
        active = event.getPackageName().toString();
        check.run();
    }
    @Override public void onInterrupt() {}
    @Override public void onDestroy() { handler.removeCallbacksAndMessages(null); super.onDestroy(); }
}
