package dev.manat.focus;

import android.app.Application;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.MutableLiveData;
import java.io.File;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONException;
import org.json.JSONObject;

public class Updates extends AndroidViewModel {
    final UpdateSource source;
    record Status(UpdateSource.Release release, String message, boolean busy, File apk) {}
    final MutableLiveData<Status> app = new MutableLiveData<>();
    record ContentStatus(String message, boolean busy) {}
    final MutableLiveData<ContentStatus> content = new MutableLiveData<>(new ContentStatus("", false));
    private final ExecutorService io = Executors.newFixedThreadPool(2);

    public Updates(Application application) {
        super(application);
        source = new UpdateSource(application);
        try {
            var cached = new JSONObject(source.prefs.getString("latest", ""));
            app.setValue(result(UpdateSource.Release.newer(cached, source.installed.versionName)));
        } catch (JSONException e) {
            app.setValue(new Status(null, "", false, null));
        }
    }

    private Status result(UpdateSource.Release release) {
        return new Status(release, release == null ? "최신 버전입니다." :
                "새 버전 v" + release.version() + "을 설치할 수 있습니다.", false, null);
    }

    private boolean due(String key) {
        long elapsed = System.currentTimeMillis() - source.prefs.getLong(key, 0);
        return elapsed < 0 || elapsed >= Rules.DAY;
    }

    void automatic() {
        if (!source.prefs.getBoolean("auto", true)) return;
        if (due("appChecked")) checkApp();
        if (due("contentChecked")) checkContent();
    }

    void checkApp() {
        Status previous = app.getValue();
        if (previous.busy() || previous.apk() != null) return;
        source.prefs.edit().putLong("appChecked", System.currentTimeMillis()).apply();
        app.setValue(new Status(previous.release(), "새 버전 확인 중…", true, null));
        io.execute(() -> {
            try {
                JSONObject json = UpdateSource.json(UpdateSource.LATEST);
                var latest = UpdateSource.Release.newer(json, source.installed.versionName);
                source.prefs.edit().putString("latest", json.toString()).apply();
                app.postValue(result(latest));
            } catch (IOException | JSONException e) {
                app.postValue(new Status(previous.release(), "버전을 확인하지 못했습니다.", false, null));
            }
        });
    }

    void checkContent() {
        if (content.getValue().busy()) return;
        content.setValue(new ContentStatus("내부 데이터 확인 중…", true));
        io.execute(() -> {
            try {
                boolean updated = source.applyContent(UpdateSource.json(UpdateSource.CONTENT));
                content.postValue(new ContentStatus(updated ? "새 데이터를 적용했습니다." : "최신 데이터입니다.", false));
            } catch (IOException | JSONException e) {
                content.postValue(new ContentStatus("갱신 실패 · 기존 데이터를 유지합니다.", false));
            }
        });
        source.prefs.edit().putLong("contentChecked", System.currentTimeMillis()).apply();
    }

    void download() {
        var release = app.getValue().release();
        if (release == null || app.getValue().busy()) return;
        app.setValue(new Status(release, "다운로드 및 서명 확인 중…", true, null));
        io.execute(() -> {
            try {
                File apk = source.download(release);
                app.postValue(new Status(release, "검증 완료 · Android에서 설치를 확인하세요.", false, apk));
            } catch (GeneralSecurityException e) {
                app.postValue(new Status(release, "파일 또는 서명이 일치하지 않습니다. 정식 버전에서 다시 시도하세요.", false, null));
            } catch (IOException e) {
                app.postValue(new Status(release, "다운로드에 실패했습니다.", false, null));
            }
        });
    }

    @Override protected void onCleared() { io.shutdownNow(); }
}
