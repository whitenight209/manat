package dev.manat.focus;

import android.content.SharedPreferences;
import java.util.Locale;

final class Rules {
    static final long DAY = 86_400_000L;
    final SharedPreferences prefs;
    Rules(SharedPreferences prefs) { this.prefs = prefs; }

    // Keep the old and requested windows during the delay. Their intersection
    // immediately enforces any tightening in a mixed schedule change.
    record Window(int start, int end) {
        boolean allows(int minute) {
            if (start == end) return true;
            if (start < end) return minute >= start && minute < end;
            return minute >= start || minute < end;
        }
        String label() {
            return start == end ? "차단 안 함" : time(end) + " – " + time(start);
        }
        static String time(int minute) {
            return String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60);
        }
    }
    record Rule(Window current, Window target, long due) {
        boolean scheduled() { return current.start != current.end || due != 0; }
        boolean allows(int minute) { return current.allows(minute) && target.allows(minute); }
    }
    Rule read(String pkg) {
        String[] fields = prefs.getString(pkg, "0,0,0,0,0").split(",");
        Window current = new Window(Integer.parseInt(fields[0]), Integer.parseInt(fields[1]));
        Window target = new Window(Integer.parseInt(fields[2]), Integer.parseInt(fields[3]));
        long due = Long.parseLong(fields[4]);
        return System.currentTimeMillis() >= due ? new Rule(target,target,0) : new Rule(current,target,due);
    }
    void save(String pkg, Window target) {
        Rule old = read(pkg);
        if (old.due != 0) return;
        boolean expands = false;
        for (int minute = 0; minute < 1440; minute++) {
            if (target.allows(minute) && !old.allows(minute)) { expands = true; break; }
        }
        Window current = expands ? old.current : target;
        prefs.edit().putString(pkg, current.start+","+current.end+","+target.start+","+target.end+","
                +(expands ? System.currentTimeMillis()+DAY : 0)).apply();
    }
    void cancel(String pkg) {
        Rule old = read(pkg);
        if (old.due != 0) {
            Window w = old.current;
            prefs.edit().putString(pkg,w.start+","+w.end+","+w.start+","+w.end+",0").apply();
        }
    }
}
