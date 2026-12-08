package dev.manat.focus;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.time.LocalDate;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class CountdownWidgetTest {
    @Test public void resizeShowsAllThreeEventsInOneColumn() {
        Context context = RuntimeEnvironment.getApplication();
        Events store = new Events(context);
        for (int i = 0; i < 3; i++) store.save(null,"일정 " + i,LocalDate.now().plusDays(i));
        CountdownWidget widget = new CountdownWidget();
        PendingIntent tap = PendingIntent.getActivity(context,1,new Intent(context,Main.class),PendingIntent.FLAG_IMMUTABLE);
        for (int height : new int[]{56, 180}) {
            ViewGroup grid = (ViewGroup) widget.grid(context,store.all(),tap,56,height)
                    .apply(context,new FrameLayout(context));
            assertEquals(height == 56 ? 1 : 3, grid.getChildCount());
            for (int i = 0; i < grid.getChildCount(); i++) {
                ViewGroup row = (ViewGroup) grid.getChildAt(i);
                assertEquals(1,row.getChildCount());
                assertEquals("일정 " + i, ((TextView) row.findViewById(R.id.event)).getText());
            }
        }
    }
    @Test public void migrationPreservesExistingWidgetAndIndependentSelections() {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences("countdown",0).edit().putString("title","기존 일정")
                .putString("date","2027-02-01").apply();
        Events store = new Events(context);
        Events.Event second = store.save(null,"새 일정",LocalDate.now());
        store.select(8,second.id());
        Events reopened = new Events(context);
        assertEquals(2,reopened.all().size());
        assertEquals("기존 일정",reopened.selected(7).name());
        assertEquals(second,reopened.selected(8));
    }
}
