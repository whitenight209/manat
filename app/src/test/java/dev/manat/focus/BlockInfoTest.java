package dev.manat.focus;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class BlockInfoTest {
    private static final long NOW = Instant.parse("2026-12-13T23:15:30Z").toEpochMilli();

    private Rules.Schedule schedule(int start, int end) {
        return new Rules.Schedule("집중", start, end, Collections.singleton("app"));
    }

    private Rules.Profile profile(int start, int end) {
        return new Rules.Profile("profile", schedule(start, end), null, 0);
    }

    @Test public void followsOverlapsAndTouchingWindowsAcrossMidnight() {
        var profiles = Arrays.asList(profile(1380, 30), profile(1400, 60), profile(60, 120));
        var result = BlockInfo.resolve(profiles, "app", NOW, ZoneOffset.UTC);
        assertEquals(1, result.schedules().size());
        assertEquals(Instant.parse("2026-12-14T02:00:00Z").toEpochMilli(), result.endsAt());
        assertEquals(NOW + 30000, result.refreshAt());
        assertNull(BlockInfo.resolve(profiles, "other", NOW, ZoneOffset.UTC));
        assertNull(BlockInfo.resolve(profiles, "app", result.endsAt(), ZoneOffset.UTC));
    }

    @Test public void accountsForDeletionBeforeNextMinute() {
        var deleting = new Rules.Profile("profile", schedule(1380, 60), null, NOW + 8000);
        var result = BlockInfo.resolve(Collections.singletonList(deleting), "app", NOW, ZoneOffset.UTC);
        assertEquals(NOW + 8000, result.endsAt());
        assertEquals(result.endsAt(), result.refreshAt());
    }

    @Test public void targetStillBlocksAfterPendingChange() {
        var changing = new Rules.Profile("profile", schedule(1380, 60), schedule(1350, 30), NOW + 8000);
        var result = BlockInfo.resolve(Collections.singletonList(changing), "app", NOW, ZoneOffset.UTC);
        assertEquals(Instant.parse("2026-12-14T00:30:00Z").toEpochMilli(), result.endsAt());
    }

    @Test public void countdownCanContinueForSeveralDaysAndEndsOnFirstUnselectedDay() {
        var week = new ArrayList<>(Collections.nCopies(7, new Rules.Window(720, 0, true)));
        week.set(3, new Rules.Window(720, 0, false)); // First gap is Thursday at noon.
        var afternoons = new Rules.Schedule("오후", week, Collections.singleton("app"));
        var profiles = Arrays.asList(profile(0,720), new Rules.Profile("weekday", afternoons, null, 0));
        var result = BlockInfo.resolve(profiles, "app", NOW, ZoneOffset.UTC);
        assertEquals(Instant.parse("2026-12-17T12:00:00Z").toEpochMilli(), result.endsAt());
    }

    @Test public void allDayCoverageDoesNotShowAnIncorrectCountdown() {
        var profiles = Arrays.asList(profile(0, 720), profile(720, 0));
        assertEquals(Long.MAX_VALUE, BlockInfo.resolve(profiles, "app", NOW, ZoneOffset.UTC).endsAt());
    }
}
