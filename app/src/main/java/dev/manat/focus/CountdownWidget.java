package dev.manat.focus;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.widget.RemoteViews;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

public class CountdownWidget extends AppWidgetProvider {
    static String count(LocalDate today, LocalDate date) {
        long days = ChronoUnit.DAYS.between(today, date);
        if (days == 0) return "D-Day";
        return days > 0 ? "D-" + days : "D+" + (-days);
    }

    @Override public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent.getAction();
        if (Intent.ACTION_DATE_CHANGED.equals(action) || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) refresh(context);
    }

    static void refresh(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        for (CountdownWidget widget : new CountdownWidget[]{new CountdownWidget(), new TallCountdownWidget()}) {
            int[] ids = manager.getAppWidgetIds(new ComponentName(context, widget.getClass()));
            widget.onUpdate(context, manager, ids);
        }
    }

    protected int layout() { return R.layout.countdown; }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        SharedPreferences prefs = context.getSharedPreferences("countdown", Context.MODE_PRIVATE);
        RemoteViews views = new RemoteViews(context.getPackageName(), layout());
        if (prefs.contains("date")) {
            LocalDate date = LocalDate.parse(prefs.getString("date", ""));
            views.setTextViewText(R.id.event, prefs.getString("title", ""));
            views.setTextViewText(R.id.count, count(LocalDate.now(), date));
            if (layout() == R.layout.countdown_tall) {
                views.setTextViewText(R.id.date, date.toString().replace("-", "\n"));
            }
        }
        PendingIntent edit = PendingIntent.getActivity(context, 0, new Intent(context, Main.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        views.setOnClickPendingIntent(R.id.card, edit);
        manager.updateAppWidget(ids, views);
    }
}
