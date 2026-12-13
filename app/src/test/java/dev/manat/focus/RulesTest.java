package dev.manat.focus;

import android.content.SharedPreferences;
import java.util.Arrays;
import java.util.LinkedHashSet;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static dev.manat.focus.Rules.State.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RulesTest {
    private SharedPreferences prefs;
    private long now = 1000000;

    @Before public void setup() {
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("rules", 0);
        prefs.edit().clear().apply();
    }

    private Rules open() { return new Rules(prefs, () -> now); }

    private Rules.Schedule schedule(int start, int end, String... apps) {
        return new Rules.Schedule("집중", start, end, new LinkedHashSet<>(Arrays.asList(apps)));
    }

    @Test public void migrationGroupsIdenticalWindowsAndSkipsDisabledApps() {
        prefs.edit().putString("a","1080,540,1080,540,0").putString("b","1080,540,1080,540,0")
                .putString("c","0,0,0,0,0").putString("d","360,1320,360,1320,0").apply();
        var rules = open();
        assertEquals(2, rules.all().size());
        assertEquals(2, rules.all().get(0).current().apps().size());
        assertEquals("09:00 – 18:00", rules.all().get(0).current().hours());
        assertEquals(ALLOWED, rules.state("a",539));
        assertEquals(BLOCKED, rules.state("b",540));
        assertEquals(ALLOWED, rules.state("a",1080));
        assertEquals(UNLINKED, rules.state("c",600));
        assertEquals(BLOCKED, rules.state("d",0));
        assertEquals(rules.all(), open().all());
    }

    @Test public void migrationKeepsOutstandingDeadlinesAndAppliesExpiredChanges() {
        prefs.edit().putString("a","1080,540,1140,600,1000010")
                .putString("b","1080,540,0,0,1000010")
                .putString("c","1080,540,0,0,1").apply();
        var rules = open();
        assertEquals(2, rules.all().size());
        assertEquals(BLOCKED, rules.state("a",540));
        assertEquals(BLOCKED, rules.state("a",1100));
        assertEquals(BLOCKED, rules.state("b",540));
        now += 10;
        assertEquals(ALLOWED, rules.state("a",540));
        assertEquals(UNLINKED, rules.state("b",540));
        assertEquals(1, open().all().size());
    }

    @Test public void profilesCanShareAppsAcrossOvernightAndDaytimeWindows() {
        var rules = open();
        rules.save(null, schedule(1320,360,"a","b"));
        rules.save(null, schedule(300,600,"a","c"));
        assertEquals(BLOCKED, rules.state("a",1320));
        assertEquals(BLOCKED, rules.state("b",0));
        assertEquals(ALLOWED, rules.state("c",0));
        assertEquals(BLOCKED, rules.state("a",360));
        assertEquals(ALLOWED, rules.state("b",360));
        assertEquals(ALLOWED, rules.state("a",600));
        assertEquals(UNLINKED, rules.state("other",0));
    }

    @Test public void emptyProfileCanLinkAppsLaterAndGuardSeesChanges() {
        var guard = open();
        var rules = open();
        String id = rules.save(null, schedule(540,1080)).id();
        assertEquals(UNLINKED, guard.state("a",540));
        assertFalse(rules.save(id, schedule(540,1080,"a","b")).pending());
        assertEquals(BLOCKED, guard.state("a",540));
        assertEquals(BLOCKED, guard.state("b",540));
    }

    @Test public void mixedChangeKeepsBothSchedulesUntilDeadline() {
        var rules = open();
        String id = rules.save(null, schedule(540,1080,"a","b")).id();
        var pending = rules.save(id, schedule(600,1140,"a","c"));
        assertEquals(now + Rules.DAY, pending.due());
        assertEquals(BLOCKED, rules.state("a",540));
        assertEquals(BLOCKED, rules.state("b",540));
        assertEquals(BLOCKED, rules.state("c",1100));
        assertEquals(ALLOWED, rules.state("c",540));
        now += Rules.DAY;
        assertEquals(ALLOWED, rules.state("a",540));
        assertEquals(UNLINKED, rules.state("b",540));
        assertEquals(BLOCKED, rules.state("c",1100));
        assertFalse(open().get(id).pending());
    }

    @Test public void unlinkAndDeleteCanBeCancelledAndDoNotAffectOtherProfiles() {
        var rules = open();
        String id = rules.save(null, schedule(540,1080,"a","b")).id();
        rules.save(null, schedule(600,720,"b"));
        assertTrue(rules.save(id, schedule(540,1080,"a")).pending());
        assertEquals(BLOCKED, rules.state("b",540));
        rules.cancel(id);
        assertTrue(rules.get(id).current().apps().contains("b"));
        rules.delete(id);
        assertEquals(now + Rules.DAY, rules.get(id).due());
        assertEquals(BLOCKED, rules.state("a",600));
        rules.cancel(id);
        assertFalse(rules.get(id).pending());
        rules.delete(id);
        now += Rules.DAY;
        assertNull(rules.get(id));
        assertEquals(BLOCKED, rules.state("b",600));
        assertEquals(UNLINKED, rules.state("a",600));
    }

    @Test public void invalidSchedulesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> schedule(540,540,"a"));
        assertThrows(IllegalArgumentException.class, () -> schedule(540,1440,"a"));
        assertThrows(IllegalArgumentException.class, () -> new Rules.Schedule("  ",0,1,java.util.Set.of()));
    }
}
