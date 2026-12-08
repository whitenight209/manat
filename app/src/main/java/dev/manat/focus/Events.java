package dev.manat.focus;

import android.content.Context;
import android.content.SharedPreferences;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

final class Events {
    record Event(String id, String name, LocalDate date) {}
    private final SharedPreferences prefs;
    Events(Context context) {
        prefs = context.getSharedPreferences("countdown", Context.MODE_PRIVATE);
        if (prefs.contains("date")) {
            prefs.edit().putString("name:legacy", prefs.getString("title", "디데이"))
                    .putString("date:legacy", prefs.getString("date", ""))
                    .putString("default", "legacy").remove("date").remove("title").apply();
        }
    }
    Event get(String id) {
        String date = prefs.getString("date:" + id, null);
        return date == null ? null : new Event(id, prefs.getString("name:" + id, ""), LocalDate.parse(date));
    }
    List<Event> all() {
        List<Event> result = new ArrayList<>();
        for (String key : prefs.getAll().keySet()) {
            if (key.startsWith("date:")) result.add(get(key.substring(5)));
        }
        result.sort(Comparator.comparing(Event::date).thenComparing(Event::name).thenComparing(Event::id));
        return result;
    }
    Event save(String id, String name, LocalDate date) {
        if (id == null) id = UUID.randomUUID().toString();
        SharedPreferences.Editor edit = prefs.edit().putString("name:" + id, name)
                .putString("date:" + id, date.toString());
        if (!prefs.contains("default")) edit.putString("default", id);
        edit.apply();
        return new Event(id, name, date);
    }
    void delete(String id) {
        prefs.edit().remove("date:" + id).remove("name:" + id).apply();
    }
    Event selected(int widget) {
        return get(prefs.getString("widget:" + widget, prefs.getString("default", "")));
    }
    void select(int widget, String id) { prefs.edit().putString("widget:" + widget, id).apply(); }
    void forget(int widget) { prefs.edit().remove("widget:" + widget).apply(); }
}
