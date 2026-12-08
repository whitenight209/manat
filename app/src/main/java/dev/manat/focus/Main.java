package dev.manat.focus;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.text.DateFormat;

public class Main extends Activity {
    private Rules rules;
    private LinearLayout body;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        rules = new Rules(getSharedPreferences("rules",0));
        ScrollView scroll = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int gap = (int)(16*getResources().getDisplayMetrics().density);
        body.setPadding(gap,gap,gap,gap);
        scroll.setOnApplyWindowInsetsListener((v,i) -> {
            v.setPadding(0,i.getSystemWindowInsetTop(),0,i.getSystemWindowInsetBottom());
            return i;
        });
        scroll.addView(body);
        setContentView(scroll);
    }
    private void button(String name, Runnable action) {
        Button b = new Button(this);
        b.setText(name);
        b.setOnClickListener(v -> action.run());
        body.addView(b);
    }
    @Override protected void onResume() { super.onResume(); render(); }
    private void render() {
        body.removeAllViews();
        TextView title = new TextView(this);
        title.setText("앱별 허용 시간");
        title.setTextSize(26);
        body.addView(title);
        TextView info = new TextView(this);
        info.setText("매일 반복됩니다. 허용 시간을 늘리거나 제한을 해제하면 24시간 뒤에 반영됩니다.");
        body.addView(info);
        button("접근성 서비스 설정", () -> new AlertDialog.Builder(this)
                .setMessage(R.string.disclosure).setNegativeButton("취소",null)
                .setPositiveButton("설정 열기",(d,w)->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))).show());
        Intent launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        PackageManager pm = getPackageManager();
        ResolveInfo home = pm.resolveActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),PackageManager.MATCH_DEFAULT_ONLY);
        List<ResolveInfo> apps = pm.queryIntentActivities(launch,0);
        apps.sort(new ResolveInfo.DisplayNameComparator(pm));
        Set<String> seen = new HashSet<>();
        for (ResolveInfo app : apps) {
            String pkg = app.activityInfo.packageName;
            if (!seen.add(pkg) || pkg.equals(getPackageName()) || pkg.equals("com.android.settings")
                    || home != null && pkg.equals(home.activityInfo.packageName)) continue;
            String label = app.loadLabel(pm).toString();
            Rules.Rule rule = rules.read(pkg);
            String summary = rule.current().label();
            if (rule.due() != 0) summary += " → " + rule.target().label() + " (" +
                    DateFormat.getDateTimeInstance().format(new Date(rule.due())) + " 적용)";
            button(label+" · "+summary, () -> edit(pkg,label));
        }
    }
    private void edit(String pkg, String label) {
        Rules.Rule rule = rules.read(pkg);
        if (rule.due() != 0) {
            new AlertDialog.Builder(this).setTitle(label).setMessage("예약한 변경을 취소할까요?")
                    .setNegativeButton("닫기",null).setPositiveButton("예약 취소",(d,w)->{rules.cancel(pkg); render();}).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle(label).setItems(new String[]{"허용 시간 설정","제한 해제"},
                (d,w)->{
                    if (w == 1) { rules.save(pkg,new Rules.Window(0,0)); render(); return; }
                    pick("시작 시간",rule.current().start(),start -> pick("종료 시간",rule.current().end(),end -> {
                        if (start == end) Toast.makeText(this,"시작과 종료를 다르게 선택하세요.",Toast.LENGTH_SHORT).show();
                        else rules.save(pkg,new Rules.Window(start,end));
                        render();
                    }));
                }).show();
    }
    private void pick(String label,int minute,java.util.function.IntConsumer done) {
        TimePickerDialog dialog = new TimePickerDialog(this,(v,h,m)->done.accept(h*60+m),minute/60,minute%60,true);
        dialog.setTitle(label);
        dialog.show();
    }
}
