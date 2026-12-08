package dev.manat.focus;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.InputFilter;
import android.widget.*;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public class Main extends Activity {
    private LocalDate date;
    private Button chooseDate;
    private TextView preview;
    private EditText title;
    private SharedPreferences prefs;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = getSharedPreferences("countdown", MODE_PRIVATE);
        String stored = prefs.getString("date", LocalDate.now().toString());
        date = LocalDate.parse(state == null ? stored : state.getString("date", stored));

        ScrollView scroll = new ScrollView(this);
        LinearLayout form = new LinearLayout(this);
        int pad = Math.round(24 * getResources().getDisplayMetrics().density);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(pad,pad,pad,pad);
        scroll.setOnApplyWindowInsetsListener((v,i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
        scroll.addView(form);
        setContentView(scroll);
        preview = new TextView(this);
        preview.setTextSize(42);
        form.addView(preview);
        title = new EditText(this);
        title.setSingleLine(true);
        title.setHint("일정 이름");
        title.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        title.setText(state == null ? prefs.getString("title","") : state.getString("title"));
        form.addView(title);
        chooseDate = new Button(this);
        chooseDate.setOnClickListener(v -> new DatePickerDialog(this, (picker,y,m,d) -> {
            date = LocalDate.of(y,m+1,d);
            updatePreview();
        },date.getYear(),date.getMonthValue()-1,date.getDayOfMonth()).show());
        form.addView(chooseDate);
        Button save = new Button(this);
        save.setText("저장");
        save.setOnClickListener(v -> { if (saveEvent()) Toast.makeText(this,"저장했어요.",Toast.LENGTH_SHORT).show(); });
        form.addView(save);
        AppWidgetManager manager = AppWidgetManager.getInstance(this);
        Button pin = new Button(this);
        pin.setText("기본 위젯 추가");
        pin.setOnClickListener(v -> pinWidget(manager, CountdownWidget.class));
        form.addView(pin);
        Button tall = new Button(this);
        tall.setText("세로형 위젯 추가 (1×4)");
        tall.setOnClickListener(v -> pinWidget(manager, TallCountdownWidget.class));
        form.addView(tall);
    }

    private void pinWidget(AppWidgetManager manager, Class<? extends CountdownWidget> provider) {
        if (!saveEvent()) return;
        if (!manager.isRequestPinAppWidgetSupported() ||
                !manager.requestPinAppWidget(new ComponentName(this, provider), null, null)) {
            Toast.makeText(this,"홈 화면을 길게 눌러 위젯에서 마나트 디데이를 선택하세요.",Toast.LENGTH_LONG).show();
        }
    }

    private boolean saveEvent() {
        String name = title.getText().toString().trim();
        if (name.isEmpty()) {
            title.setError("일정 이름을 입력하세요.");
            return false;
        }
        prefs.edit().putString("title",name).putString("date",date.toString()).apply();
        CountdownWidget.refresh(this);
        return true;
    }

    @Override protected void onResume() { super.onResume(); updatePreview(); }
    private void updatePreview() {
        preview.setText(CountdownWidget.count(LocalDate.now(), date));
        chooseDate.setText(date.format(DateTimeFormatter.ofPattern("yyyy년 M월 d일 (E)", Locale.KOREAN)));
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("date",date.toString());
        state.putString("title",title.getText().toString());
    }
}
