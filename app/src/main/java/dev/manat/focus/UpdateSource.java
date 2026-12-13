package dev.manat.focus;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import androidx.core.content.pm.PackageInfoCompat;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import java.util.Locale;
import org.json.*;

final class UpdateSource {
    static final String LATEST = "https://api.github.com/repos/whitenight209/manat/releases/latest";
    static final String CONTENT = "https://raw.githubusercontent.com/whitenight209/manat/main/updates/content.json";
    private static final String DOWNLOAD = "https://github.com/whitenight209/manat/releases/download/";
    private static final int MAX_APK = 100 * 1024 * 1024;
    private final Context context;
    final SharedPreferences prefs;
    final PackageInfo installed;

    UpdateSource(Context context) {
        this.context = context.getApplicationContext();
        prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE);
        try {
            installed = context.getPackageManager().getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNATURES);
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    record Content(int revision, String tip, int start, int end) {
        static Content parse(JSONObject data) throws JSONException {
            int revision = data.getInt("revision");
            String tip = data.getString("tip").trim();
            int start = minute(data.getString("start"));
            int end = minute(data.getString("end"));
            if (data.getInt("schema") != 1 || revision < 1 || start == end ||
                    tip.isEmpty() || tip.length() > 100 || tip.matches("(?s).*\\p{C}.*"))
                throw new JSONException("Invalid content");
            return new Content(revision, tip, start, end);
        }
        private static int minute(String time) throws JSONException {
            if (!time.matches("([01][0-9]|2[0-3]):[0-5][0-9]")) throw new JSONException("Invalid time");
            return Integer.parseInt(time.substring(0,2)) * 60 + Integer.parseInt(time.substring(3));
        }
    }

    Content content() {
        try {
            return Content.parse(new JSONObject(prefs.getString("content", "{}")));
        } catch (JSONException e) {
            return new Content(1, "집중할 시간에 맞춰 시작과 종료 시각을 선택하세요.", 540, 1080);
        }
    }

    boolean applyContent(JSONObject json) throws JSONException {
        if (Content.parse(json).revision() <= content().revision()) return false;
        prefs.edit().putString("content", json.toString()).apply();
        return true;
    }

    record Release(String version, String digest, int size) {
        String url() { return DOWNLOAD + "v" + version + "/manat-v" + version + ".apk"; }

        static Release newer(JSONObject json, String local) throws JSONException {
            String tag = json.getString("tag_name");
            if (!tag.matches("v[0-9]{1,8}([.][0-9]{1,8}){2}") ||
                    json.getBoolean("draft") || json.getBoolean("prerelease")) return null;
            String version = tag.substring(1);
            String[] remote = version.split("[.]"), current = local.split("[.]");
            for (int i = 0; i < 3; i++) {
                int diff = Integer.parseInt(remote[i]) - Integer.parseInt(current[i]);
                if (diff > 0) break;
                if (diff < 0 || i == 2) return null;
            }
            JSONArray assets = json.getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                if (!("manat-" + tag + ".apk").equals(asset.getString("name"))) continue;
                String digest = asset.getString("digest");
                long size = asset.getLong("size");
                if (size <= 0 || size > MAX_APK || !digest.matches("sha256:[a-f0-9]{64}")) break;
                return new Release(version, digest.substring(7), (int)size);
            }
            throw new JSONException("Missing signed release asset");
        }
    }

    static JSONObject json(String url) throws IOException, JSONException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        fetch(url, out, 512 * 1024);
        return new JSONObject(out.toString(StandardCharsets.UTF_8.name()));
    }

    private static void fetch(String url, OutputStream out, int limit) throws IOException {
        HttpURLConnection connection = (HttpURLConnection)new URL(url).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(20000);
        connection.setRequestProperty("User-Agent", "Manat-Android");
        try {
            if (connection.getResponseCode() != 200 || !"https".equals(connection.getURL().getProtocol()))
                throw new IOException("Update unavailable");
            try (InputStream input = connection.getInputStream()) {
                byte[] buffer = new byte[16384];
                int n;
                while ((n = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted() || (limit -= n) < 0) throw new IOException();
                    out.write(buffer, 0, n);
                }
            }
        } finally {
            connection.disconnect();
        }
    }

    File download(Release release) throws IOException, GeneralSecurityException {
        File dir = new File(context.getCacheDir(), "updates");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
        File temp = File.createTempFile("download", ".apk", dir);
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            try (var out = new DigestOutputStream(new FileOutputStream(temp), sha)) {
                fetch(release.url(), out, release.size());
            }
            StringBuilder hash = new StringBuilder();
            for (byte b : sha.digest()) hash.append(String.format(Locale.ROOT, "%02x", b));
            if (temp.length() != release.size() || !hash.toString().equals(release.digest()))
                throw new GeneralSecurityException();
            PackageInfo candidate = context.getPackageManager()
                    .getPackageArchiveInfo(temp.getPath(), PackageManager.GET_SIGNATURES);
            if (!compatible(installed, candidate, release.version())) throw new GeneralSecurityException();
            File apk = new File(dir, "manat.apk");
            if (!temp.renameTo(apk)) throw new IOException();
            return apk;
        } finally {
            if (temp.exists()) temp.delete();
        }
    }

    static boolean compatible(PackageInfo local, PackageInfo next, String version) {
        return next != null && local.packageName.equals(next.packageName) && version.equals(next.versionName)
                && PackageInfoCompat.getLongVersionCode(next) > PackageInfoCompat.getLongVersionCode(local)
                && local.signatures != null && local.signatures.length > 0
                && Arrays.equals(local.signatures, next.signatures);
    }
}
