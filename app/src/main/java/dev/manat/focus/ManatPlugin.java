package dev.manat.focus;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.provider.Settings;
import android.util.Base64;
import android.view.accessibility.AccessibilityManager;
import androidx.core.content.FileProvider;
import com.getcapacitor.*;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.ByteArrayOutputStream;
import java.util.*;
import org.json.*;

@CapacitorPlugin(name = "Manat")
public final class ManatPlugin extends Plugin {
    private Rules rules() { return new Rules(getContext().getSharedPreferences("rules", 0)); }

    private JSONObject schedule(Rules.Schedule schedule) throws JSONException {
        var labels = new JSONArray();
        var pm = getContext().getPackageManager();
        for (String pkg : schedule.apps()) {
            try { labels.put(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()); }
            catch (PackageManager.NameNotFoundException e) { labels.put(pkg); }
        }
        return schedule.json().put("labels", labels).put("hours", schedule.hours());
    }

    @PluginMethod public void snapshot(PluginCall call) {
        try {
            var context = getContext();
            boolean enabled = context.getSystemService(AccessibilityManager.class)
                    .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                    .stream().anyMatch(s -> Guard.class.getName().equals(s.getResolveInfo().serviceInfo.name)
                            && context.getPackageName().equals(s.getResolveInfo().serviceInfo.packageName));
            var profiles = new JSONArray();
            // Expired requests can write the rules. Serialize with the editor and Guard.
            var read = new java.util.concurrent.FutureTask<>(() -> rules().all());
            getActivity().runOnUiThread(read);
            for (var p : read.get()) {
                var item = new JSONObject().put("id", p.id()).put("current", schedule(p.current())).put("due", p.due());
                if (p.target() != null) item.put("target", schedule(p.target()));
                profiles.put(item);
            }
            var source = new UpdateSource(context);
            var content = source.content();
            call.resolve(new JSObject().put("enabled", enabled).put("profiles", profiles)
                    .put("tip", content.tip()).put("start", content.start()).put("end", content.end())
                    .put("auto", source.prefs.getBoolean("auto", true))
                    .put("disclosure", context.getString(R.string.disclosure)));
        } catch (Exception e) { call.reject("프로파일을 읽지 못했습니다."); }
    }

    @PluginMethod public void access(PluginCall call) {
        getActivity().startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        call.resolve();
    }

    private Set<String> excluded() {
        var result = new HashSet<>(Arrays.asList(getContext().getPackageName(), "com.android.settings"));
        var home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        for (var info : getContext().getPackageManager().queryIntentActivities(home, 0))
            result.add(info.activityInfo.packageName);
        return result;
    }

    @PluginMethod public void apps(PluginCall call) {
        var pm = getContext().getPackageManager();
        var seen = excluded();
        var apps = new JSONArray();
        var launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (var info : pm.queryIntentActivities(launch, 0)) {
            String pkg = info.activityInfo.packageName;
            if (!seen.add(pkg)) continue;
            var icon = info.loadIcon(pm);
            var bitmap = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888);
            icon.setBounds(0, 0, 80, 80);
            icon.draw(new Canvas(bitmap));
            var out = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            bitmap.recycle();
            apps.put(new JSObject().put("pkg", pkg).put("label", info.loadLabel(pm).toString())
                    .put("icon", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)));
        }
        call.resolve(new JSObject().put("apps", apps));
    }

    @PluginMethod public void change(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            try {
                var rules = rules();
                String id = call.getString("id");
                switch (call.getString("action", "")) {
                    case "save" -> {
                        var schedule = Rules.Schedule.parse(call.getData().getJSONObject("schedule"));
                        if (!Collections.disjoint(excluded(), schedule.apps())) throw new IllegalArgumentException();
                        rules.save(id, schedule);
                    }
                    case "delete" -> rules.delete(id);
                    case "cancel" -> rules.cancel(id);
                    default -> throw new IllegalArgumentException();
                }
                call.resolve();
            } catch (JSONException | IllegalArgumentException | IllegalStateException e) {
                call.reject("이름과 차단 시간을 확인하고 다시 시도하세요.");
            }
        });
    }

    @PluginMethod public void update(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            var activity = (Main)getActivity();
            Updates model = activity.updates;
            var source = model.source;
            try {
                switch (call.getString("action", "")) {
                    case "auto" -> source.prefs.edit().putBoolean("auto", call.getBoolean("enabled", true)).apply();
                    case "check" -> model.checkApp();
                    case "content" -> model.checkContent();
                    case "download" -> model.download();
                    case "install" -> {
                        var file = model.app.getValue().apk();
                        if (file == null || !file.isFile()) model.download();
                        else if (!activity.getPackageManager().canRequestPackageInstalls()) {
                            activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + activity.getPackageName())));
                        } else {
                            Uri uri = FileProvider.getUriForFile(activity, activity.getPackageName() + ".updates", file);
                            activity.startActivity(new Intent(Intent.ACTION_VIEW)
                                    .setDataAndType(uri, "application/vnd.android.package-archive")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                        }
                    }
                }
                var app = model.app.getValue();
                var data = model.content.getValue();
                call.resolve(new JSObject().put("version", source.installed.versionName)
                        .put("live", LiveUpdatePlugin.active(activity)).put("message", app.message())
                        .put("busy", app.busy()).put("install", app.apk() != null)
                        .put("release", app.release() == null ? "" : app.release().version())
                        .put("revision", source.content().revision()).put("content", data.message())
                        .put("checking", data.busy()));
            } catch (RuntimeException e) { call.reject("업데이트 화면을 열지 못했습니다."); }
        });
    }

    @Override protected void handleOnResume() {
        notifyListeners("resume", new JSObject());
    }
}
