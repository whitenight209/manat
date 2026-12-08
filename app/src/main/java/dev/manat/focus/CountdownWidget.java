package dev.manat.focus;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;

import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.widget.RemoteViews;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, CountdownWidget.class));
        new CountdownWidget().onUpdate(context, manager, ids);
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) update(context, manager, id, manager.getAppWidgetOptions(id));
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
            int id, Bundle options) {
        update(context, manager, id, options);
    }

    private void update(Context context, AppWidgetManager manager, int id, Bundle options) {
        Events events = new Events(context);
        List<Events.Event> entries = events.all();
        Events.Event first = events.selected(id);
        if (first != null) {
            entries.remove(first);
            entries.add(0,first);
        }
        Intent intent = new Intent(context,Main.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);
        PendingIntent edit = PendingIntent.getActivity(context,id,intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (Build.VERSION.SDK_INT >= 31) {
            ArrayList<SizeF> sizes = options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES);
            if (sizes != null && !sizes.isEmpty() && sizes.size() <= 16) {
                Map<SizeF,RemoteViews> layouts = new LinkedHashMap<>();
                for (SizeF size : sizes) layouts.put(size, grid(context,entries,edit,size.getWidth(),size.getHeight()));
                manager.updateAppWidget(id,new RemoteViews(layouts));
                return;
            }
        }
        int minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,40);
        int minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,40);
        RemoteViews portrait = grid(context,entries,edit,minWidth,
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,minHeight));
        RemoteViews landscape = grid(context,entries,edit,
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,minWidth),minHeight);
        manager.updateAppWidget(id,new RemoteViews(landscape,portrait));
    }

    // Launchers report available dp, not grid spans. Reserve room for two text lines per entry.
    static int slots(float dp) { return Math.max(1,Math.min(6,(int)((dp + 12) / 60))); }

    RemoteViews grid(Context context, List<Events.Event> entries, PendingIntent edit,
            float width, float height) {
        String pkg = context.getPackageName();
        RemoteViews grid = new RemoteViews(pkg,R.layout.widget_grid);
        grid.removeAllViews(R.id.grid);
        grid.setOnClickPendingIntent(R.id.grid,edit);
        int columns = slots(width);
        int visible = Math.min(Math.max(1,entries.size()),columns * slots(height));
        LocalDate today = LocalDate.now();
        for (int i = 0; i < visible;) {
            RemoteViews row = new RemoteViews(pkg,R.layout.widget_row);
            for (int col = 0; col < columns && i < visible; col++,i++) {
                Events.Event event = entries.isEmpty() ? null : entries.get(i);
                RemoteViews cell = new RemoteViews(pkg,R.layout.countdown);
                cell.setTextViewText(R.id.event,event == null ? "일정 추가" : event.name());
                cell.setTextViewText(R.id.count,event == null ? "＋" : count(today,event.date()));
                row.addView(R.id.row,cell);
            }
            grid.addView(R.id.grid,row);
        }
        return grid;
    }

    @Override public void onDeleted(Context context, int[] ids) {
        Events events = new Events(context);
        for (int id : ids) events.forget(id);
    }
}
