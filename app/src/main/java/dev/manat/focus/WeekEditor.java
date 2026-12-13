package dev.manat.focus;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.fragment.app.FragmentActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class WeekEditor {
    // Slots 0–6 are Monday–Sunday. The extra slot edits one time shared by all selected days.
    private static final int SHARED = Rules.DAYS;
    private final FragmentActivity activity;
    private final MaterialButton[] days = new MaterialButton[Rules.DAYS];
    private final int[] starts = new int[Rules.DAYS + 1];
    private final int[] ends = new int[Rules.DAYS + 1];
    private final MaterialSwitch separate;
    private final LinearLayout rows;
    private final TextView help;
    private int mask;
    private String error;

    WeekEditor(FragmentActivity activity, View form, Rules.Schedule initial, int start, int end, Bundle state) {
        this.activity = activity;
        rows = form.findViewById(R.id.time_rows);
        help = form.findViewById(R.id.help);
        separate = form.findViewById(R.id.different_times);
        if (state != null) {
            mask = state.getInt("days");
            System.arraycopy(state.getIntArray("starts"), 0, starts, 0, starts.length);
            System.arraycopy(state.getIntArray("ends"), 0, ends, 0, ends.length);
            separate.setChecked(state.getBoolean("separate"));
        } else if (initial != null) {
            for (int i = 0; i < Rules.DAYS; i++) {
                Rules.Window window = initial.week().get(i);
                starts[i] = window.start();
                ends[i] = window.end();
                if (window.enabled()) mask |= 1 << i;
            }
            int first = Integer.numberOfTrailingZeros(mask);
            starts[SHARED] = starts[first];
            ends[SHARED] = ends[first];
            for (int i = 0; i < Rules.DAYS; i++) {
                if (selected(i) && (starts[i] != starts[first] || ends[i] != ends[first])) separate.setChecked(true);
            }
        } else {
            mask = 0b1111111;
            Arrays.fill(starts, start);
            Arrays.fill(ends, end);
        }

        LinearLayout choices = form.findViewById(R.id.days);
        for (int i = 0; i < days.length; i++) {
            int day = i;
            MaterialButton button = (MaterialButton) activity.getLayoutInflater().inflate(R.layout.day_choice, choices, false);
            button.setText(Rules.dayName(day));
            button.setContentDescription(Rules.dayName(day) + "요일");
            button.setOnClickListener(v -> select(mask ^ (1 << day)));
            choices.addView(button);
            days[i] = button;
        }
        form.findViewById(R.id.every_day).setOnClickListener(v -> select(0b1111111));
        form.findViewById(R.id.weekdays).setOnClickListener(v -> select(0b0011111));
        form.findViewById(R.id.weekend).setOnClickListener(v -> select(0b1100000));
        separate.setOnCheckedChangeListener((v, checked) -> {
            if (!checked && mask != 0) {
                int first = Integer.numberOfTrailingZeros(mask);
                starts[SHARED] = starts[first];
                ends[SHARED] = ends[first];
            }
            render();
        });
        select(mask);
        var fragment = activity.getSupportFragmentManager().findFragmentByTag("schedule_time");
        if (state != null && fragment instanceof MaterialTimePicker picker)
            listen(picker, state.getInt("slot"), state.getBoolean("startPicker"));
    }

    private boolean selected(int day) { return (mask & (1 << day)) != 0; }

    private void select(int value) {
        mask = value;
        for (int i = 0; i < days.length; i++) days[i].setChecked(selected(i));
        render();
    }

    private void render() {
        rows.removeAllViews();
        error = mask == 0 ? activity.getString(R.string.pick_day) : null;
        if (separate.isChecked()) {
            for (int day = 0; day < days.length; day++) if (selected(day)) addRow(day);
        } else if (mask != 0) addRow(SHARED);
        help.setText(error == null ? activity.getString(R.string.delay) : error);
        help.setTextColor(com.google.android.material.color.MaterialColors.getColor(help, error == null
                ? com.google.android.material.R.attr.colorOnSurfaceVariant : com.google.android.material.R.attr.colorError));
    }

    private void addRow(int slot) {
        View row = activity.getLayoutInflater().inflate(R.layout.time_row, rows, false);
        row.setSaveFromParentEnabled(false);
        TextView label = row.findViewById(R.id.day_label);
        String prefix = slot == SHARED ? "" : Rules.dayName(slot) + "요일 ";
        if (slot == SHARED) label.setVisibility(View.GONE);
        else label.setText(Rules.dayName(slot));
        MaterialButton from = row.findViewById(R.id.start);
        MaterialButton until = row.findViewById(R.id.end);
        from.setText(activity.getString(R.string.start_time, Rules.time(starts[slot])));
        until.setText(activity.getString(ends[slot] < starts[slot] ? R.string.next_day_end : R.string.end_time,
                Rules.time(ends[slot])));
        from.setContentDescription(prefix + from.getText());
        until.setContentDescription(prefix + until.getText());
        from.setOnClickListener(v -> pick(slot, true, prefix));
        until.setOnClickListener(v -> pick(slot, false, prefix));
        rows.addView(row);
        if (starts[slot] == ends[slot] && error == null) error = prefix + activity.getString(R.string.invalid_range);
    }

    private int editingSlot;
    private boolean editingStart;

    private void pick(int slot, boolean start, String prefix) {
        int minute = start ? starts[slot] : ends[slot];
        var picker = new MaterialTimePicker.Builder().setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour(minute / 60).setMinute(minute % 60)
                .setTitleText(prefix + (start ? "차단 시작" : "차단 종료")).build();
        listen(picker, slot, start);
        picker.show(activity.getSupportFragmentManager(), "schedule_time");
    }

    private void listen(MaterialTimePicker picker, int slot, boolean start) {
        editingSlot = slot;
        editingStart = start;
        picker.addOnPositiveButtonClickListener(v -> {
            int minute = picker.getHour() * 60 + picker.getMinute();
            if (slot == SHARED) {
                Arrays.fill(starts, start ? minute : starts[SHARED]);
                Arrays.fill(ends, start ? ends[SHARED] : minute);
            } else if (start) starts[slot] = minute;
            else ends[slot] = minute;
            render();
        });
    }

    String error() { return error; }

    List<Rules.Window> week() {
        List<Rules.Window> result = new ArrayList<>();
        for (int day = 0; day < days.length; day++) {
            int slot = separate.isChecked() ? day : SHARED;
            result.add(new Rules.Window(starts[slot], ends[slot], selected(day)));
        }
        return result;
    }

    void saveState(Bundle state) {
        state.putInt("days", mask);
        state.putIntArray("starts", starts.clone());
        state.putIntArray("ends", ends.clone());
        state.putBoolean("separate", separate.isChecked());
        state.putInt("slot", editingSlot);
        state.putBoolean("startPicker", editingStart);
    }
}
