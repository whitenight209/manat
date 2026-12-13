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

    private Rules.Schedule weekly(int mask, int start, int end) {
        var week = new java.util.ArrayList<Rules.Window>();
        for (int day = 0; day < 7; day++) week.add(new Rules.Window(start, end, (mask & (1 << day)) != 0));
        return new Rules.Schedule("집중", week, java.util.Collections.singleton("a"));
    }

    @Test public void nonConsecutiveDaysAndCustomTimesSurviveReopen() {
        var week = new java.util.ArrayList<>(weekly(0b0010101, 540, 1080).week());
        week.set(2, new Rules.Window(600, 720, true));
        var schedule = new Rules.Schedule("업무", week, java.util.Collections.singleton("a"));
        String id = open().save(null, schedule).id();
        var rules = open();
        assertEquals(schedule, rules.get(id).current());
        assertEquals("월·금  09:00 – 18:00\n수  10:00 – 12:00", schedule.hours());
        assertEquals(BLOCKED, rules.state("a", 540));
        assertEquals(ALLOWED, rules.state("a", 1440 + 540));
        assertEquals(ALLOWED, rules.state("a", 2 * 1440 + 599));
        assertEquals(BLOCKED, rules.state("a", 2 * 1440 + 600));
        assertEquals(ALLOWED, rules.state("a", 2 * 1440 + 720));
        assertEquals(BLOCKED, rules.state("a", 4 * 1440 + 540));
        assertEquals(ALLOWED, rules.state("a", 6 * 1440 + 540));
    }

    @Test public void sundayOnlySpillsIntoMondayButDoesNotStartAgainOnMonday() {
        var sunday = weekly(0b1000000, 1320, 120);
        assertTrue(sunday.active(6 * 1440 + 1320));
        assertFalse(sunday.active(6 * 1440 + 119));
        assertTrue(sunday.active(119));
        assertEquals("일 22:00 – 다음 날 02:00", sunday.activeHours(119));
        assertFalse(sunday.active(120));
        assertFalse(sunday.active(1320));
        assertEquals(0, Rules.weekMinute(java.time.LocalDateTime.parse("2026-12-14T00:00")));
    }

    @Test public void deselectingSundayWaitsButAddingDaysIsImmediate() {
        var rules = open();
        String id = rules.save(null, weekly(0b1000000, 540, 1080)).id();
        assertFalse(rules.save(id, weekly(0b1111111, 540, 1080)).pending());
        assertTrue(rules.save(id, weekly(0b0111111, 540, 1080)).pending());
        assertEquals(BLOCKED, open().state("a", 6 * 1440 + 600));
        now += Rules.DAY;
        assertEquals(ALLOWED, rules.state("a", 6 * 1440 + 600));
        assertEquals(BLOCKED, rules.state("a", 600));
    }

    @Test public void oldProfileAndPendingChangeRepeatAllWeek() {
        prefs.edit().putString(":profiles", """
            [{"id":"old","due":1000010,
              "current":{"name":"업무","start":540,"end":1080,"apps":["a"]},
              "target":{"name":"업무","start":600,"end":1080,"apps":["a"]}}]
            """).apply();
        var rules = open();
        assertTrue(rules.get("old").current().daily());
        for (int d = 0; d < 7; d++) assertEquals(BLOCKED, rules.state("a", d * 1440 + 540));
        now += 10;
        for (int d = 0; d < 7; d++) assertEquals(ALLOWED, rules.state("a", d * 1440 + 540));
    }

    @Test public void invalidSchedulesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> weekly(0, 540, 1080));
        assertThrows(IllegalArgumentException.class, () -> schedule(540,540,"a"));
        assertThrows(IllegalArgumentException.class, () -> schedule(540,1440,"a"));
        assertThrows(IllegalArgumentException.class, () -> new Rules.Schedule("  ",0,1,java.util.Set.of()));
    }
}
