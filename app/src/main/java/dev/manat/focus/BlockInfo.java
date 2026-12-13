package dev.manat.focus;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

record BlockInfo(List<Rules.Schedule> schedules, long endsAt, long refreshAt) {
    private static boolean applies(Rules.Schedule s, String pkg, int minute) {
        return s != null && s.apps().contains(pkg) && s.active(minute);
    }

    private static boolean blocked(List<Rules.Profile> profiles, String pkg, ZonedDateTime at) {
        int minute = Rules.weekMinute(at.toLocalDateTime());
        long millis = at.toInstant().toEpochMilli();
        for (var p : profiles) {
            if ((!p.pending() || millis < p.due()) && applies(p.current(), pkg, minute)) return true;
            if (applies(p.target(), pkg, minute)) return true;
        }
        return false;
    }

    static BlockInfo resolve(List<Rules.Profile> profiles, String pkg, long now, ZoneId zone) {
        var local = Instant.ofEpochMilli(now).atZone(zone);
        int minute = Rules.weekMinute(local.toLocalDateTime());
        var active = new ArrayList<Rules.Schedule>();
        long nextMinute = local.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1).toInstant().toEpochMilli();
        long refresh = nextMinute;
        for (var p : profiles) {
            if (p.pending() && p.due() > now) refresh = Math.min(refresh, p.due());
            if ((!p.pending() || now < p.due()) && applies(p.current(), pkg, minute)) active.add(p.current());
            if (applies(p.target(), pkg, minute)) active.add(p.target());
        }
        if (active.isEmpty()) return null;

        // Only minute boundaries and pending changes can end a block. After the
        // 24-hour delay, check a full local week for continuous schedules.
        long horizon = local.plusHours(24).plusWeeks(1).toInstant().toEpochMilli();
        long until = Long.MAX_VALUE;
        for (long t = nextMinute; t <= horizon; t += 60_000) {
            if (!blocked(profiles, pkg, Instant.ofEpochMilli(t).atZone(zone))) {
                until = t;
                break;
            }
        }
        for (var p : profiles) {
            if (p.due() > now && p.due() < until &&
                    !blocked(profiles, pkg, Instant.ofEpochMilli(p.due()).atZone(zone))) until = p.due();
        }
        return new BlockInfo(active, until, refresh);
    }
}
