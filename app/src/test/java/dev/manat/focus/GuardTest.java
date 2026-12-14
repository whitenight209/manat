package dev.manat.focus;

import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.util.Collections;
import java.util.List;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class GuardTest {
    private Guard guard;

    @Before public void setUp() {
        guard = Robolectric.buildService(Guard.class).create().get();
        var rules = new Rules(guard.getSharedPreferences("rules", 0));
        for (String pkg : List.of("app.one", "app.two")) {
            rules.save(null, new Rules.Schedule(pkg, 0, 720, Collections.singleton(pkg)));
            rules.save(null, new Rules.Schedule(pkg, 720, 0, Collections.singleton(pkg)));
        }
        guard.onServiceConnected();
    }

    private void window(String pkg) {
        var event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
        event.setPackageName(pkg);
        guard.onAccessibilityEvent(event);
    }

    private Intent launch() {
        return shadowOf(guard.getApplication()).getNextStartedActivity();
    }

    @Test public void repeatedWindowsStartOnlyOneScreen() {
        window("app.one");
        window("app.one");
        Intent first = launch();
        assertEquals("app.one", first.getStringExtra("package"));
        assertNull(launch());
        assertEquals(0, first.getFlags() & Intent.FLAG_ACTIVITY_CLEAR_TASK);
        assertNotEquals(0, first.getFlags() & Intent.FLAG_ACTIVITY_SINGLE_TOP);
        assertNotEquals(0, first.getFlags() & Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    @Test public void switchingOrReopeningIsStillBlocked() {
        window("app.one");
        assertEquals("app.one", launch().getStringExtra("package"));
        window("app.two");
        assertEquals("app.two", launch().getStringExtra("package"));
        window(guard.getPackageName());
        window("launcher");
        assertNull(launch());
        window("app.two");
        assertEquals("app.two", launch().getStringExtra("package"));
    }
}
