package dev.manat.focus;

import android.content.SharedPreferences;
import java.time.LocalDateTime;
import java.util.*;
import java.util.function.LongSupplier;
import org.json.*;

final class Rules {
    static final long DAY = 86_400_000L;
    private static final String KEY = ":profiles";
    private final SharedPreferences prefs;
    private final LongSupplier clock;
    private String cached;
    private List<Profile> profiles;
    private long nextChange;

    Rules(SharedPreferences prefs) { this(prefs, System::currentTimeMillis); }

    Rules(SharedPreferences prefs, LongSupplier clock) {
        this.prefs = prefs;
        this.clock = clock;
        if (!prefs.contains(KEY)) migrate();
    }

    static final int MINUTES_PER_DAY = 1440;
    static final int DAYS = 7;

    // Monday 00:00 is zero. A window belongs to the day on which it starts.
    static int weekMinute(LocalDateTime local) {
        return (local.getDayOfWeek().getValue() - 1) * MINUTES_PER_DAY
                + local.getHour() * 60 + local.getMinute();
    }

    static String dayName(int day) { return "월화수목금토일".substring(day, day + 1); }

    record Window(int start, int end, boolean enabled) {
        Window {
            if (start < 0 || end < 0 || start >= MINUTES_PER_DAY || end >= MINUTES_PER_DAY ||
                    (enabled && start == end)) throw new IllegalArgumentException("Invalid time range");
        }
        String hours() { return time(start) + " – " + (end < start ? "다음 날 " : "") + time(end); }
    }

    record Schedule(String name, List<Window> week, Set<String> apps) {
        Schedule(String name, int start, int end, Set<String> apps) {
            this(name, Collections.nCopies(DAYS, new Window(start, end, true)), apps);
        }

        Schedule {
            name = name.trim();
            if (name.isEmpty() || week.size() != DAYS || week.stream().noneMatch(Window::enabled))
                throw new IllegalArgumentException("Invalid profile");
            week = Collections.unmodifiableList(new ArrayList<>(week));
            apps = Collections.unmodifiableSet(new LinkedHashSet<>(apps));
        }

        boolean daily() { return Collections.frequency(week, week.get(0)) == DAYS; }

        private boolean covers(int day, int minute) {
            Window w = week.get(day);
            return w.enabled && minute >= w.start && (w.end < w.start || minute < w.end);
        }

        private boolean carriesOver(int day, int minute) {
            Window w = week.get(day);
            return w.enabled && w.end < w.start && minute < w.end;
        }

        boolean active(int weekMinute) {
            int day = weekMinute / MINUTES_PER_DAY, minute = weekMinute % MINUTES_PER_DAY;
            return covers(day, minute) || carriesOver((day + DAYS - 1) % DAYS, minute);
        }

        String activeHours(int weekMinute) {
            if (daily()) return week.get(0).hours();
            int day = weekMinute / MINUTES_PER_DAY, minute = weekMinute % MINUTES_PER_DAY;
            int previous = (day + DAYS - 1) % DAYS;
            List<String> lines = new ArrayList<>();
            if (carriesOver(previous, minute)) lines.add(dayName(previous) + " " + week.get(previous).hours());
            if (covers(day, minute)) lines.add(dayName(day) + " " + week.get(day).hours());
            return String.join("\n", lines);
        }

        String hours() {
            if (daily()) return week.get(0).hours();
            Map<Window, List<String>> groups = new LinkedHashMap<>();
            for (int day = 0; day < DAYS; day++) {
                Window w = week.get(day);
                if (w.enabled) groups.computeIfAbsent(w, key -> new ArrayList<>()).add(dayName(day));
            }
            List<String> lines = new ArrayList<>();
            groups.forEach((w, names) -> {
                String days = String.join("·", names);
                String label = switch (days) {
                    case "월·화·수·목·금" -> "평일";
                    case "토·일" -> "주말";
                    default -> days;
                };
                lines.add(label + "  " + w.hours());
            });
            return String.join("\n", lines);
        }

        boolean relaxes(Schedule old) {
            if (old.apps.isEmpty()) return false;
            if (!apps.containsAll(old.apps)) return true;
            for (int m = 0; m < DAYS * MINUTES_PER_DAY; m++) if (old.active(m) && !active(m)) return true;
            return false;
        }

        JSONObject json() throws JSONException {
            JSONObject json = new JSONObject().put("name", name).put("apps", new JSONArray(apps));
            if (daily()) return json.put("start", week.get(0).start).put("end", week.get(0).end);
            JSONArray days = new JSONArray();
            for (Window w : week) days.put(new JSONObject().put("start", w.start)
                    .put("end", w.end).put("enabled", w.enabled));
            return json.put("week", days);
        }

        static Schedule parse(JSONObject json) throws JSONException {
            Set<String> apps = new LinkedHashSet<>();
            JSONArray packages = json.getJSONArray("apps");
            for (int i = 0; i < packages.length(); i++) apps.add(packages.getString(i));
            String name = json.getString("name");
            if (!json.has("week")) return new Schedule(name, json.getInt("start"), json.getInt("end"), apps);
            JSONArray days = json.getJSONArray("week");
            List<Window> week = new ArrayList<>();
            for (int d = 0; d < DAYS; d++) {
                JSONObject w = days.getJSONObject(d);
                week.add(new Window(w.getInt("start"), w.getInt("end"), w.getBoolean("enabled")));
            }
            return new Schedule(name, week, apps);
        }
    }

    static String time(int minute) {
        return String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60);
    }

    // A nonzero deadline with no target means deletion. Until then both schedules apply.
    record Profile(String id, Schedule current, Schedule target, long due) {
        boolean pending() { return due != 0; }
    }

    enum State { UNLINKED, ALLOWED, BLOCKED }

    State state(String pkg, int weekMinute) {
        State result = State.UNLINKED;
        for (Profile profile : all()) {
            if (profile.current.apps.contains(pkg)) {
                if (profile.current.active(weekMinute)) return State.BLOCKED;
                result = State.ALLOWED;
            }
            if (profile.target != null && profile.target.apps.contains(pkg)) {
                if (profile.target.active(weekMinute)) return State.BLOCKED;
                result = State.ALLOWED;
            }
        }
        return result;
    }

    List<Profile> all() {
        String raw = prefs.getString(KEY, "[]");
        long now = clock.getAsLong();
        if (raw.equals(cached) && now < nextChange) return profiles;
        List<Profile> result = new ArrayList<>();
        long next = Long.MAX_VALUE;
        boolean expired = false;
        try {
            JSONArray data = new JSONArray(raw);
            for (int i = 0; i < data.length(); i++) {
                JSONObject obj = data.getJSONObject(i);
                String id = obj.getString("id");
                long due = obj.getLong("due");
                Schedule target = obj.has("target") ? Schedule.parse(obj.getJSONObject("target")) : null;
                if (due != 0 && now >= due) {
                    expired = true;
                    if (target != null) result.add(new Profile(id, target, null, 0));
                } else {
                    result.add(new Profile(id, Schedule.parse(obj.getJSONObject("current")), target, due));
                    if (due != 0) next = Math.min(next, due);
                }
            }
        } catch (JSONException ex) { throw new IllegalStateException(ex); }
        if (expired) write(result);
        cached = expired ? prefs.getString(KEY, "[]") : raw;
        nextChange = next;
        profiles = Collections.unmodifiableList(result);
        return profiles;
    }

    Profile get(String id) {
        for (Profile p : all()) if (p.id.equals(id)) return p;
        return null;
    }

    Profile save(String id, Schedule schedule) {
        List<Profile> list = new ArrayList<>(all());
        Profile saved;
        if (id == null) {
            saved = new Profile(UUID.randomUUID().toString(), schedule, null, 0);
            list.add(saved);
        } else {
            Profile old = get(id);
            if (old == null || old.pending()) throw new IllegalStateException("Profile changed");
            saved = schedule.relaxes(old.current)
                    ? new Profile(id, old.current, schedule, clock.getAsLong() + DAY)
                    : new Profile(id, schedule, null, 0);
            list.set(list.indexOf(old), saved);
        }
        write(list);
        return saved;
    }

    void delete(String id) {
        Profile old = get(id);
        if (old == null || old.pending()) return;
        List<Profile> list = new ArrayList<>(all());
        if (old.current.apps.isEmpty()) list.remove(old);
        else list.set(list.indexOf(old), new Profile(id, old.current, null, clock.getAsLong() + DAY));
        write(list);
    }

    void cancel(String id) {
        Profile old = get(id);
        if (old == null || !old.pending()) return;
        List<Profile> list = new ArrayList<>(all());
        list.set(list.indexOf(old), new Profile(id, old.current, null, 0));
        write(list);
    }

    private void write(List<Profile> list) {
        JSONArray data = new JSONArray();
        try {
            for (Profile p : list) {
                JSONObject obj = new JSONObject().put("id", p.id).put("current", p.current.json()).put("due", p.due);
                if (p.target != null) obj.put("target", p.target.json());
                data.put(obj);
            }
        } catch (JSONException ex) { throw new IllegalStateException(ex); }
        prefs.edit().putString(KEY, data.toString()).apply();
    }

    // v0.4 stored the complementary allowed window for each package. Group identical rules.
    private void migrate() {
        Map<String, Set<String>> groups = new TreeMap<>();
        long now = clock.getAsLong();
        for (var entry : prefs.getAll().entrySet()) {
            if (!(entry.getValue() instanceof String value)) continue;
            String[] fields = value.split(",");
            if (fields.length != 5) continue;
            if (Long.parseLong(fields[4]) <= now) {
                if (fields[2].equals(fields[3])) continue;
                value = fields[2]+","+fields[3]+",0,0,0";
            }
            groups.computeIfAbsent(value, k -> new TreeSet<>()).add(entry.getKey());
        }
        List<Profile> list = new ArrayList<>();
        groups.forEach((key, apps) -> {
            String[] f = key.split(",");
            String name = "기존 일정 " + (list.size() + 1);
            Schedule current = new Schedule(name, Integer.parseInt(f[1]), Integer.parseInt(f[0]), apps);
            Schedule target = f[2].equals(f[3]) ? null :
                    new Schedule(name, Integer.parseInt(f[3]), Integer.parseInt(f[2]), apps);
            list.add(new Profile(UUID.randomUUID().toString(), current, target, Long.parseLong(f[4])));
        });
        write(list);
    }
}
