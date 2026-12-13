package dev.manat.focus;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.util.Comparator;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@CapacitorPlugin(name = "LiveUpdate")
public final class LiveUpdatePlugin extends Plugin {
    private static final String ENDPOINT = "https://github.com/whitenight209/manat/releases/download/live-";
    private static final int DOWNLOAD_LIMIT = 16 * 1024 * 1024;
    private static final long UNPACK_LIMIT = 32L * 1024 * 1024;
    private static final Object LOCK = new Object();

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private static final Object DOWNLOAD = new Object();
    private long lastCheck = -300_000;

    static int versionCode(Context context) {
        try {
            var info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= 28 ? (int) info.getLongVersionCode() : info.versionCode;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static SharedPreferences state(Context context) {
        return context.getSharedPreferences("manat-live-" + versionCode(context), Context.MODE_PRIVATE);
    }

    private static Path root(Context context) {
        return context.getNoBackupFilesDir().toPath().resolve("manat-live").resolve(Integer.toString(versionCode(context)));
    }

    static String beginBoot(Context context) {
        synchronized (LOCK) {
            var state = state(context);
            long trial = state.getLong("trial", 0);
            if (trial > 0) {
                if (!state.edit().remove("trial").putLong("rejected", trial).commit()) return null;
            }
            long active = state.getLong("active", 0);
            long pending = pendingRevision(context, state);
            if (!state.getBoolean("busy", false) && pending > 0
                    && state.edit().remove("pending").putLong("trial", pending).commit()) {
                return root(context).resolve(Long.toString(pending)).toString();
            }
            Path fallback = root(context).resolve(Long.toString(active));
            return active > 0 && Files.isRegularFile(fallback.resolve("index.html")) ? fallback.toString() : null;
        }
    }

    private static long pendingRevision(Context context, SharedPreferences state) {
        long pending = state.getLong("pending", 0);
        return pending > state.getLong("active", 0) && pending > state.getLong("rejected", 0)
                && Files.isRegularFile(root(context).resolve(Long.toString(pending)).resolve("index.html")) ? pending : 0;
    }

    @PluginMethod
    public void ready(PluginCall call) {
        synchronized (LOCK) {
            var state = state(getContext());
            long trial = state.getLong("trial", 0);
            if (trial > 0 && root(getContext()).resolve(Long.toString(trial)).toString().equals(getBridge().getServerBasePath())) {
                if (!state.edit().putLong("active", trial).remove("trial").commit()) {
                    call.reject("업데이트 상태를 저장하지 못했습니다.");
                    return;
                }
            }
        }
        call.resolve();
    }

    static boolean inTrial(Context context) { return state(context).getLong("trial", 0) > 0; }

    static long active(Context context) { return state(context).getLong("active", 0); }

    static android.graphics.Bitmap poster(Context context) {
        Path file = root(context).resolve(Long.toString(active(context))).resolve("poster.webp");
        if (Files.isRegularFile(file)) {
            var image = android.graphics.BitmapFactory.decodeFile(file.toString());
            if (image != null) return image;
        }
        try (var stream = context.getAssets().open("public/poster.webp")) {
            return android.graphics.BitmapFactory.decodeStream(stream);
        } catch (IOException e) {
            return null;
        }
    }

    @PluginMethod
    public void setBusy(PluginCall call) {
        synchronized (LOCK) {
            state(getContext()).edit().putBoolean("busy", call.getBoolean("busy", false)).apply();
        }
        call.resolve();
    }

    @PluginMethod
    public void check(PluginCall call) {
        worker.execute(() -> {
            try {
                long now = SystemClock.elapsedRealtime();
                if (call.getBoolean("manual", false) || now - lastCheck >= 300_000) {
                    lastCheck = now;
                    synchronized (DOWNLOAD) { stage(); }
                }
                synchronized (LOCK) {
                    Context context = getContext();
                    call.resolve(new JSObject().put("pending", pendingRevision(context, state(context)) > 0));
                }
            } catch (Exception e) {
                call.reject("라이브 업데이트 확인에 실패했습니다.");
            }
        });
    }

    @PluginMethod
    public void activate(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            synchronized (LOCK) {
                Context context = getContext();
                var state = state(context);
                if (state.getBoolean("busy", false)) {
                    call.reject("프로파일 편집을 마친 뒤 업데이트하세요.");
                    return;
                }
                if (state.getLong("trial", 0) > 0 || pendingRevision(context, state) == 0) {
                    call.reject("업데이트를 다시 확인해 주세요.");
                    return;
                }
            }
            call.resolve();
            getActivity().recreate();
        });
    }

    private void stage() throws Exception {
        Context context = getContext();
        int code = versionCode(context);
        HttpURLConnection connection = (HttpURLConnection) new URL(ENDPOINT + code + "/manat.live").openConnection();
        connection.setInstanceFollowRedirects(true);
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(15_000);
        try {
            int codeStatus = connection.getResponseCode();
            if (codeStatus == 404 || codeStatus == 204) return;
            if (!"https".equals(connection.getURL().getProtocol()) || codeStatus != 200) throw new IOException("Unexpected update status " + codeStatus);
            try (var input = new DataInputStream(connection.getInputStream())) {
                long revision = input.readLong();
                var state = state(context);
                // Deployment is monotonic, including when a broken revision has been rejected.
                for (String key : new String[] { "active", "trial", "pending", "rejected" }) {
                    if (revision <= state.getLong(key, 0)) return;
                }
                int signatureSize = input.readUnsignedShort();
                if (signatureSize == 0 || signatureSize > 1024) throw new IOException("Invalid signature length");
                byte[] signature = new byte[signatureSize];
                input.readFully(signature);
                Path root = Files.createDirectories(root(context));
                Path archive = Files.createTempFile(root, "update-", ".zip");
                Path staging = Files.createTempDirectory(root, "stage-");
                try {
                    authenticate(input, archive, code, revision, signature, signer(context));
                    unpack(archive, staging);
                    var bounds = new android.graphics.BitmapFactory.Options();
                    bounds.inJustDecodeBounds = true;
                    android.graphics.BitmapFactory.decodeFile(staging.resolve("poster.webp").toString(), bounds);
                    if (bounds.outWidth < 1 || bounds.outHeight < 1 || bounds.outWidth > 3072 || bounds.outHeight > 3072)
                        throw new IOException("Invalid poster");
                    synchronized (LOCK) {
                        Path next = root.resolve(Long.toString(revision));
                        deleteTree(next);
                        Files.move(staging, next, StandardCopyOption.ATOMIC_MOVE);
                        if (!state.edit().putLong("pending", revision).commit()) throw new IOException("Cannot stage update");
                        prune(root, state);
                    }
                } finally {
                    Files.deleteIfExists(archive);
                    deleteTree(staging);
                }
            }
        } finally {
            connection.disconnect();
        }
    }

    private static PublicKey signer(Context context) throws Exception {
        var cert = new UpdateSource(context).installed.signatures[0].toByteArray();
        return CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(cert)).getPublicKey();
    }

    static void authenticate(InputStream input, Path archive, int code, long revision,
                             byte[] signature, PublicKey key) throws Exception {
        Signature verifier = Signature.getInstance(key.getAlgorithm().equals("EC") ? "SHA256withECDSA" : "SHA256withRSA");
        verifier.initVerify(key);
        verifier.update("dev.manat.focus/live/v1".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        verifier.update(ByteBuffer.allocate(12).putInt(code).putLong(revision).array());
        try (OutputStream output = Files.newOutputStream(archive)) {
            byte[] buffer = new byte[65536];
            int total = 0;
            int size;
            while ((size = input.read(buffer)) != -1) {
                total += size;
                if (total > DOWNLOAD_LIMIT) throw new IOException("Bundle too large");
                verifier.update(buffer, 0, size);
                output.write(buffer, 0, size);
            }
        }
        if (!verifier.verify(signature)) throw new IOException("Invalid bundle signature");
    }

    static void unpack(Path archive, Path staging) throws IOException {
        long total = 0;
        int files = 0;
        byte[] buffer = new byte[65536];
        try (var zip = new ZipInputStream(Files.newInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (++files > 512 || !name.matches("[A-Za-z0-9_.-]+(?:/[A-Za-z0-9_.-]+)*")
                        || name.matches("(?:.*/)?\\.{1,2}(?:/.*)?")) throw new IOException("Invalid bundle path");
                Path path = staging.resolve(name).normalize();
                if (!path.startsWith(staging) || entry.isDirectory() || Files.exists(path)) {
                    throw new IOException("Invalid bundle entry");
                }
                Files.createDirectories(path.getParent());
                try (OutputStream output = Files.newOutputStream(path)) {
                    int size;
                    while ((size = zip.read(buffer)) != -1) {
                        total += size;
                        if (total > UNPACK_LIMIT) throw new IOException("Bundle contents too large");
                        output.write(buffer, 0, size);
                    }
                }
            }
        }
        if (!Files.isRegularFile(staging.resolve("index.html"))) throw new IOException("Missing index.html");
    }

    private static void prune(Path root, SharedPreferences state) throws IOException {
        try (var children = Files.newDirectoryStream(root, path -> path.getFileName().toString().matches("[0-9]+"))) {
            for (Path child : children) {
                long revision = Long.parseLong(child.getFileName().toString());
                if (revision != state.getLong("active", 0) && revision != state.getLong("trial", 0)
                        && revision != state.getLong("pending", 0)) deleteTree(child);
            }
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (var paths = Files.walk(dir)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) Files.delete(path);
        }
    }

    @Override
    protected void handleOnDestroy() {
        worker.shutdownNow();
    }
}
