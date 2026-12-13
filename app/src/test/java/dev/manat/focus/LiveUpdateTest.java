package dev.manat.focus;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.zip.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LiveUpdateTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test public void bindsToSignerApkRevisionAndContent() throws Exception {
        var gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        var pair = gen.generateKeyPair();
        var signer = Signature.getInstance("SHA256withRSA");
        signer.initSign(pair.getPrivate());
        signer.update("dev.manat.focus/live/v1".getBytes(StandardCharsets.UTF_8));
        signer.update(ByteBuffer.allocate(12).putInt(12).putLong(7).array());
        byte[] bytes = {1,2,3};
        signer.update(bytes);
        var sig = signer.sign();
        var file = tmp.newFile().toPath();
        var key = pair.getPublic();
        LiveUpdatePlugin.authenticate(new ByteArrayInputStream(bytes), file, 12, 7, sig, key);
        assertArrayEquals(bytes, Files.readAllBytes(file));
        assertThrows(IOException.class, () -> LiveUpdatePlugin.authenticate(
                new ByteArrayInputStream(bytes), file, 13, 7, sig, key));
        assertThrows(IOException.class, () -> LiveUpdatePlugin.authenticate(
                new ByteArrayInputStream(bytes), file, 12, 8, sig, key));
        assertThrows(IOException.class, () -> LiveUpdatePlugin.authenticate(
                new ByteArrayInputStream(bytes), file, 12, 7, sig, gen.generateKeyPair().getPublic()));
        bytes[0]++;
        assertThrows(IOException.class, () -> LiveUpdatePlugin.authenticate(
                new ByteArrayInputStream(bytes), file, 12, 7, sig, key));
    }

    private Path archive(String name) throws IOException {
        var zip = tmp.newFile().toPath();
        try (var out = new ZipOutputStream(Files.newOutputStream(zip))) {
            out.putNextEntry(new ZipEntry(name));
            out.write(1);
        }
        return zip;
    }

    @Test public void rejectsTraversalAndMissingEntrypoint() throws Exception {
        var root = tmp.newFolder().toPath();
        assertThrows(IOException.class, () -> LiveUpdatePlugin.unpack(archive("../outside"), root));
        assertFalse(Files.exists(root.resolve("../outside")));
        assertThrows(IOException.class, () -> LiveUpdatePlugin.unpack(archive("assets/main.js"), root));
        LiveUpdatePlugin.unpack(archive("index.html"), root);
        assertTrue(Files.isRegularFile(root.resolve("index.html")));
    }

    @Test public void defersWhileEditingAndRollsBackFailedBoot() throws Exception {
        var app = RuntimeEnvironment.getApplication();
        int code = LiveUpdatePlugin.versionCode(app);
        var prefs = app.getSharedPreferences("manat-live-" + code, 0);
        var root = app.getNoBackupFilesDir().toPath().resolve("manat-live/" + code);
        for (String id : new String[]{"1","2"})
            Files.createFile(Files.createDirectories(root.resolve(id)).resolve("index.html"));
        prefs.edit().putLong("active", 1).putLong("pending", 2).putBoolean("busy", true).commit();
        assertEquals(root.resolve("1").toString(), LiveUpdatePlugin.beginBoot(app));
        prefs.edit().putBoolean("busy", false).commit();
        assertEquals(root.resolve("2").toString(), LiveUpdatePlugin.beginBoot(app));
        assertTrue(LiveUpdatePlugin.inTrial(app));
        assertEquals(root.resolve("1").toString(), LiveUpdatePlugin.beginBoot(app));
        assertFalse(LiveUpdatePlugin.inTrial(app));
        assertEquals(2, prefs.getLong("rejected", 0));
        prefs.edit().putLong("pending", 2).commit();
        assertEquals(root.resolve("1").toString(), LiveUpdatePlugin.beginBoot(app));
    }
}
