package dev.manat.focus;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.*;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.core.content.FileProvider;
import androidx.fragment.app.DialogFragment;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import java.io.File;

public class UpdateDialog extends DialogFragment {
    private Updates model;
    private final androidx.activity.result.ActivityResultLauncher<Intent> permission =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (requireContext().getPackageManager().canRequestPackageInstalls()) install();
            });

    @Override public Dialog onCreateDialog(Bundle state) {
        model = new ViewModelProvider(requireActivity()).get(Updates.class);
        var builder = new MaterialAlertDialogBuilder(requireContext());
        var context = builder.getContext();
        ScrollView scroll = new ScrollView(context);
        LinearLayout body = new LinearLayout(context);
        body.setOrientation(LinearLayout.VERTICAL);
        int gap = Math.round(24 * getResources().getDisplayMetrics().density);
        body.setPadding(gap, gap / 2, gap, 0);
        scroll.addView(body);

        MaterialSwitch auto = new MaterialSwitch(context);
        auto.setText("하루 한 번 앱 실행 시 자동 확인");
        auto.setChecked(model.source.prefs.getBoolean("auto", true));
        auto.setOnCheckedChangeListener((v, checked) -> {
            model.source.prefs.edit().putBoolean("auto", checked).apply();
            if (checked) model.automatic();
        });
        body.addView(auto);
        TextView app = new TextView(context);
        app.setPadding(0, gap / 2, 0, 0);
        body.addView(app);
        MaterialButton action = new MaterialButton(context);
        body.addView(action);
        model.app.observe(this, status -> {
            app.setText(getString(R.string.app_name) + " v" + model.source.installed.versionName + "\n" + status.message());
            action.setEnabled(!status.busy());
            action.setText(status.apk() != null ? "설치하기" :
                    status.release() != null ? "v" + status.release().version() + " 다운로드" : "새 버전 확인");
            action.setOnClickListener(v -> {
                if (status.apk() != null) install();
                else if (status.release() != null) model.download();
                else model.checkApp();
            });
        });

        TextView details = new TextView(context);
        details.setPadding(0, gap, 0, 0);
        body.addView(details);
        MaterialButton refresh = new MaterialButton(context, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        refresh.setText("내부 데이터만 업데이트");
        refresh.setOnClickListener(v -> model.checkContent());
        body.addView(refresh);
        model.content.observe(this, status -> {
            var data = model.source.content();
            details.setText("내부 데이터 v" + data.revision() + "\n안내 문구와 새 일정의 추천 시간만 갱신합니다. 저장한 일정은 유지됩니다.\n" + status.message());
            refresh.setEnabled(!status.busy());
        });
        return builder.setTitle(R.string.updates).setView(scroll).setNegativeButton("닫기", null).create();
    }

    private void install() {
        var context = requireContext();
        File apk = model.app.getValue().apk();
        if (apk == null || !apk.isFile()) {
            model.download();
            return;
        }
        try {
            if (!context.getPackageManager().canRequestPackageInstalls()) {
                permission.launch(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + context.getPackageName())));
                return;
            }
            Uri uri = FileProvider.getUriForFile(context, context.getPackageName() + ".updates", apk);
            startActivity(new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(context, "이 기기에서 설치 화면을 열 수 없습니다.", Toast.LENGTH_LONG).show();
        }
    }
}
