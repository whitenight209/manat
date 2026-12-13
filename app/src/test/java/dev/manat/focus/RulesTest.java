package dev.manat.focus;

import android.content.SharedPreferences;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class RulesTest {
    private SharedPreferences prefs;
    private Rules rules;

    @Before public void setup() {
        prefs = RuntimeEnvironment.getApplication().getSharedPreferences("rules", 0);
        prefs.edit().clear().apply();
        rules = new Rules(prefs);
    }

    @Test public void existingAllowedWindowDisplaysComplementaryBlock() {
        prefs.edit().putString("app", "1080,540,1080,540,0").apply();
        Rules.Rule rule = rules.read("app");
        assertEquals("09:00 – 18:00", rule.current().label());
        assertTrue(rule.allows(539));
        assertFalse(rule.allows(540));
        assertFalse(rule.allows(1079));
        assertTrue(rule.allows(1080));
        assertTrue(rules.read("other").allows(540));
    }

    @Test public void overnightBlockStartsImmediately() {
        rules.save("app", new Rules.Window(360,1320));
        Rules.Rule rule = rules.read("app");
        assertFalse(rule.allows(1320));
        assertFalse(rule.allows(0));
        assertTrue(rule.allows(360));
        assertEquals(0, rule.due());
    }

    @Test public void removalWaitsOneDayAndCanBeCancelled() {
        rules.save("app", new Rules.Window(1080,540));
        long before = System.currentTimeMillis();
        rules.save("app", new Rules.Window(0,0));
        Rules.Rule pending = rules.read("app");
        assertTrue(pending.due() >= before + Rules.DAY);
        assertTrue(pending.due() <= System.currentTimeMillis() + Rules.DAY);
        assertFalse(pending.allows(600));
        rules.cancel("app");
        assertEquals(0, rules.read("app").due());
        assertFalse(rules.read("app").allows(600));
        prefs.edit().putString("app", "1080,540,0,0,1").apply();
        assertFalse(rules.read("app").scheduled());
        assertTrue(rules.read("app").allows(600));
    }

    @Test public void mixedChangeBlocksBothIntervalsDuringDelay() {
        rules.save("app", new Rules.Window(1080,540));
        rules.save("app", new Rules.Window(1140,600));
        assertFalse(rules.read("app").allows(540));
        assertFalse(rules.read("app").allows(1100));
        assertTrue(rules.read("app").allows(1140));
    }
}
