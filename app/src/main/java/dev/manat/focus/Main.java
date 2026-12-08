package dev.manat.focus;

import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import androidx.activity.OnBackPressedCallback;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.textfield.TextInputEditText;
import java.time.*;
import java.util.List;

public class Main extends AppCompatActivity {
    private Events events;
    private LinearLayout body;
    private TextInputEditText name;
    private boolean editing;
    private String editingId;
    private LocalDate date;
    private MaterialButton dateButton;
    private int widget;
    private final OnBackPressedCallback leaveEditor = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { list(); }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getOnBackPressedDispatcher().addCallback(this, leaveEditor);
        events = new Events(this);
        widget = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
        setResult(RESULT_CANCELED);
        ScrollView scroll = new ScrollView(this);
        scroll.setOnApplyWindowInsetsListener((v,i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(24), dp(20), dp(24));
        scroll.addView(body);
        setContentView(scroll);
        if (state != null && state.getBoolean("editing")) {
            edit(state.getString("id"), state.getString("name"), LocalDate.parse(state.getString("date")));
        } else list();
        if (getSupportFragmentManager().findFragmentByTag("calendar") instanceof MaterialDatePicker<?> picker)
            picker.addOnPositiveButtonClickListener(value -> chooseDay((Long)value));
    }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView label(String text, int style) {
        TextView v = new TextView(this);
        v.setTextAppearance(style);
        v.setText(text);
        return v;
    }
    private MaterialButton button(String text, Runnable action) {
        MaterialButton b = new MaterialButton(this);
        b.setText(text);
        b.setOnClickListener(v -> action.run());
        body.addView(b);
        return b;
    }
    private void list() {
        editing = false;
        leaveEditor.setEnabled(false);
        body.removeAllViews();
        body.addView(label(widget == 0 ? "나의 디데이" : "맨 먼저 표시할 디데이", com.google.android.material.R.style.TextAppearance_Material3_HeadlineMedium));
        List<Events.Event> entries = events.all();
        for (Events.Event event : entries) {
            MaterialCardView card = new MaterialCardView(this);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1,-2);
            params.topMargin = dp(10);
            body.addView(card,params);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(16),dp(12),dp(16),dp(12));
            row.addView(label(event.name(),com.google.android.material.R.style.TextAppearance_Material3_TitleMedium));
            row.addView(label(CountdownWidget.count(LocalDate.now(),event.date())+"  ·  "+event.date(),
                    com.google.android.material.R.style.TextAppearance_Material3_BodyMedium));
            card.addView(row);
            card.setOnClickListener(v -> {
                if (widget != 0) select(event.id());
                else edit(event.id(),event.name(),event.date());
            });
        }
        button("디데이 추가", () -> edit(null,"",LocalDate.now()));
        if (widget == 0 && !entries.isEmpty()) button("홈 화면에 위젯 추가", () -> {
            AppWidgetManager manager = AppWidgetManager.getInstance(this);
            if (!manager.isRequestPinAppWidgetSupported() ||
                    !manager.requestPinAppWidget(new ComponentName(this,CountdownWidget.class),null,null))
                Toast.makeText(this,"홈 화면을 길게 눌러 위젯에서 마나트 디데이를 선택하세요.",Toast.LENGTH_LONG).show();
        });
    }
    private void select(String id) {
        events.select(widget,id);
        CountdownWidget.refresh(this);
        setResult(RESULT_OK,new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widget));
        finish();
    }
    private void edit(String id, String text, LocalDate initial) {
        editing = true;
        leaveEditor.setEnabled(true);
        editingId = id;
        date = initial;
        body.removeAllViews();
        body.addView(label(id == null ? "디데이 추가" : "디데이 편집",com.google.android.material.R.style.TextAppearance_Material3_HeadlineMedium));
        TextInputLayout field = new TextInputLayout(this);
        field.setHint("일정 이름");
        name = new TextInputEditText(field.getContext());
        name.setSingleLine(true);
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(80)});
        name.setText(text);
        field.addView(name);
        body.addView(field);
        dateButton = button(date.toString(), () -> {
            MaterialDatePicker<Long> picker = MaterialDatePicker.Builder.datePicker()
                    .setTitleText("목표 날짜").setSelection(date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()).build();
            picker.addOnPositiveButtonClickListener(this::chooseDay);
            picker.show(getSupportFragmentManager(),"calendar");
        });
        button("저장", () -> {
            String value = name.getText().toString().trim();
            if (value.isEmpty()) { field.setError("일정 이름을 입력하세요."); return; }
            Events.Event saved = events.save(id,value,date);
            if (widget != 0) select(saved.id());
            else { CountdownWidget.refresh(this); list(); }
        });
        if (id != null) button("삭제", () -> new MaterialAlertDialogBuilder(this)
                .setMessage("이 디데이를 삭제할까요?").setNegativeButton("취소",null)
                .setPositiveButton("삭제",(dialog,which)->{events.delete(id); CountdownWidget.refresh(this); list();}).show());
        button("목록으로",this::list);
    }
    private void chooseDay(Long millis) {
        date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate();
        dateButton.setText(date.toString());
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("editing", editing);
        if (editing) {
            state.putString("id",editingId);
            state.putString("date",date.toString());
            state.putString("name",name.getText().toString());
        }
    }
}
