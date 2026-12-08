package dev.manat.focus;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Toast;
import java.time.LocalTime;

public class Guard extends AccessibilityService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String active;
    private Rules rules;
    private final Runnable check = new Runnable() {
        public void run() {
            handler.removeCallbacks(this);
            if (active == null || !rules.prefs.contains(active)) return;
            LocalTime now = LocalTime.now();
            if (!rules.read(active).allows(now.getHour()*60 + now.getMinute())) {
                if (performGlobalAction(GLOBAL_ACTION_HOME)) {
                    active = null;
                    Toast.makeText(Guard.this,"지금은 허용 시간이 아니에요.",Toast.LENGTH_SHORT).show();
                    return;
                }
            }
            handler.postDelayed(this, 1000);
        }
    };
    @Override protected void onServiceConnected() { rules = new Rules(getSharedPreferences("rules",0)); }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getPackageName() == null || rules == null) return;
        active = event.getPackageName().toString();
        check.run();
    }
    @Override public void onInterrupt() {}
    @Override public void onDestroy() { handler.removeCallbacks(check); super.onDestroy(); }
}
