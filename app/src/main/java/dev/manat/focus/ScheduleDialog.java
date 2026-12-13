package dev.manat.focus;

import android.app.Dialog;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.fragment.app.DialogFragment;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;
import java.text.DateFormat;
import java.util.Date;

public class ScheduleDialog extends DialogFragment {
    private int start, end;
    private MaterialButton from, until;
    private TextView help;

    static void open(Main activity, String pkg, String label) {
        ScheduleDialog dialog = new ScheduleDialog();
        Bundle args = new Bundle();
        args.putString("pkg", pkg);
        args.putString("label", label);
        dialog.setArguments(args);
        dialog.show(activity.getSupportFragmentManager(), "schedule");
    }

    @Override public Dialog onCreateDialog(Bundle state) {
        Main activity = (Main) requireActivity();
        Rules rules = new Rules(activity.getSharedPreferences("rules", 0));
        String pkg = requireArguments().getString("pkg");
        Rules.Rule rule = rules.read(pkg);
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(activity)
                .setTitle(requireArguments().getString("label")).setNegativeButton("취소", null);
        if (rule.due() != 0) {
            String due = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(rule.due()));
            return builder.setMessage("기존 차단 시간  " + rule.current().label() + "\n변경 예정  " + rule.target().label()
                    + "\n\n" + due + "까지 두 일정의 차단 시간 모두 적용됩니다.")
                    .setPositiveButton("예약 취소", (d, w) -> { rules.cancel(pkg); activity.refresh(); })
                    .setNegativeButton("닫기", null).create();
        }
        // Existing preferences store the complementary allowed interval.
        var content = new UpdateSource(activity).content();
        start = rule.scheduled() ? rule.current().end() : content.start();
        end = rule.scheduled() ? rule.current().start() : content.end();
        if (state != null) {
            start = state.getInt("start");
            end = state.getInt("end");
        }
        LinearLayout body = new LinearLayout(builder.getContext());
        body.setOrientation(LinearLayout.VERTICAL);
        int gap = Math.round(24 * getResources().getDisplayMetrics().density);
        body.setPadding(gap, gap / 2, gap, 0);
        if (!rule.scheduled()) {
            TextView tip = new TextView(body.getContext());
            tip.setText(content.tip());
            body.addView(tip);
        }
        from = timeButton(body, true);
        until = timeButton(body, false);
        help = new TextView(body.getContext());
        help.setPadding(0, gap / 2, 0, 0);
        body.addView(help);
        update();
        if (rule.scheduled()) builder.setNeutralButton("차단 해제", (d,w) -> {
            rules.save(pkg, new Rules.Window(0,0));
            activity.refresh();
        });
        var alert = builder.setView(body).setPositiveButton("저장", null).create();
        alert.setOnShowListener(d -> alert.getButton(Dialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (start == end) return;
            rules.save(pkg, new Rules.Window(end, start));
            activity.refresh();
            dismiss();
        }));
        return alert;
    }

    private MaterialButton timeButton(LinearLayout body, boolean first) {
        MaterialButton button = new MaterialButton(body.getContext(), null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        button.setIconResource(R.drawable.ic_schedule);
        body.addView(button);
        String tag = first ? "start" : "end";
        if (getChildFragmentManager().findFragmentByTag(tag) instanceof MaterialTimePicker restored)
            listen(restored, first);
        button.setOnClickListener(v -> {
            int minute = first ? start : end;
            MaterialTimePicker picker = new MaterialTimePicker.Builder().setTimeFormat(TimeFormat.CLOCK_24H)
                    .setHour(minute / 60).setMinute(minute % 60).setTitleText(first ? "차단 시작" : "차단 종료").build();
            listen(picker, first);
            picker.show(getChildFragmentManager(), tag);
        });
        return button;
    }

    private void listen(MaterialTimePicker picker, boolean first) {
        picker.addOnPositiveButtonClickListener(v -> {
            int value = picker.getHour() * 60 + picker.getMinute();
            if (first) start = value;
            else end = value;
            update();
        });
    }

    private void update() {
        from.setText("차단 시작   " + Rules.Window.time(start));
        until.setText("차단 종료   " + (end < start ? "다음 날 " : "") + Rules.Window.time(end));
        help.setText(start == end ? "시작과 종료 시각을 다르게 선택하세요." :
                "매일 반복됩니다. 차단 시간을 줄이거나 차단을 해제하면 24시간 뒤에 반영됩니다.");
    }

    @Override public void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("start", start);
        state.putInt("end", end);
    }
}
