import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.zip.*;

class SignLive {
    public static void main(String[] args) throws Exception {
        int code = Integer.parseInt(args[0]);
        long revision = Long.parseLong(args[1]);
        if (code <= 0 || revision <= 0 || revision > 9007199254740991L) throw new IllegalArgumentException();
        var root = Path.of("dist");
        if (!Files.isRegularFile(root.resolve("index.html")) || !Files.isRegularFile(root.resolve("poster.webp")))
            throw new IOException("Build the web app first");
        var archive = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(archive); var entries = Files.walk(root)) {
            var files = entries.filter(Files::isRegularFile).sorted().toList();
            if (files.size() > 512) throw new IOException("Too many files");
            long total = 0;
            for (Path file : files) {
                String name = root.relativize(file).toString().replace(File.separatorChar, '/');
                if (!name.matches("[A-Za-z0-9_.-]+(?:/[A-Za-z0-9_.-]+)*") || Files.isSymbolicLink(file))
                    throw new IOException("Unsupported path " + name);
                zip.putNextEntry(new ZipEntry(name));
                total += Files.copy(file, zip);
                if (total > 32L*1024*1024) throw new IOException("Bundle contents too large");
                zip.closeEntry();
            }
        }
        if (archive.size() > 16*1024*1024) throw new IOException("Bundle too large");
        char[] password = System.getenv("SIGN_PASS").toCharArray();
        var store = KeyStore.getInstance(new File(System.getenv("SIGN_FILE")), password);
        var key = (PrivateKey)store.getKey(System.getenv().getOrDefault("SIGN_ALIAS","manat"), password);
        var signer = Signature.getInstance(key.getAlgorithm().equals("EC") ? "SHA256withECDSA" : "SHA256withRSA");
        signer.initSign(key);
        signer.update("dev.manat.focus/live/v1".getBytes(StandardCharsets.UTF_8));
        signer.update(ByteBuffer.allocate(12).putInt(code).putLong(revision).array());
        signer.update(archive.toByteArray());
        byte[] signature = signer.sign();
        try (var out = new DataOutputStream(Files.newOutputStream(Path.of("manat.live")))) {
            out.writeLong(revision);
            out.writeShort(signature.length);
            out.write(signature);
            archive.writeTo(out);
        }
    }
}
