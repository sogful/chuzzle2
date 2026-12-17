package com.cv.Chuzzle2;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

public final class importer {
    public interface source {
        InputStream open(String path) throws IOException;
    }

    public static void install(InputStream setup, InputStream catalog, File emptydir) throws IOException {
        if (setup == null) throw new IOException("could not open installer");
        extract(catalog, emptydir, new archive(setup), null);
    }

    public static void folder(InputStream catalog, File emptydir, source files) throws IOException {
        extract(catalog, emptydir, null, files);
    }

    static void settings(android.content.Context context, File media) throws IOException {
        File game = new File(media, "game/Chuzzle2.exe");
        if (game.length() != 5286400) return;
        int fullscreen = 0x1d654a;
        byte[] data = Files.readAllBytes(game.toPath());
        MessageDigest hash = sha256();
        hash.update(data);
        if (matches(hash, "cfd5d50c379e0d805a25f40701f073545ffaf62e3cee30cad21f15ab9bd53d1c")) {
            Files.write(new File(context.getFilesDir(), "Chuzzle2.original").toPath(), data);
        } else {
            hash.update(data);
            if (!matches(hash, "55ee3551e38c478bf3c2590b49feecb22f55bb0747e35d088be6bf34e1966b8a")) return;
        }
        int gamepad = fullscreen + 0xa4;
        data[fullscreen] = (byte)0xe9;
        java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putInt(fullscreen + 1, gamepad - fullscreen - 5);
        // route F12 release to the game's save callback
        String checkpoint = "4883fe7b7537488b0d48a51d004885c9742b488b01ff90f8010000eb20";
        for (int i = 0; i < checkpoint.length(); i += 2) {
            data[0x323afb + i / 2] = (byte)Integer.parseInt(checkpoint.substring(i, i + 2), 16);
        }
        File stage = new File(game.getParentFile(), ".settings.tmp");
        Files.write(stage.toPath(), data);
        Files.move(stage.toPath(), game.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    static void sky(android.content.Context context, File media) throws IOException {
        File file = new File(media, "game/shaders/starrynight.shader");
        if (!file.isFile() || file.length() != 3746) return;
        MessageDigest hash = sha256();
        byte[] original = Files.readAllBytes(file.toPath());
        hash.update(original);
        if (!matches(hash, "f1d264d6ddf40ea17d0549ae497a1b602abd41c85edd07e11e201072bf52099e")) return;
        File backup = new File(context.getFilesDir(), "starrynight.original");
        Files.write(backup.toPath(), original);
        File stage = new File(file.getParentFile(), ".sky.tmp");
        try (InputStream data = context.getAssets().open("sky.shader")) {
            Files.copy(data, stage.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        Files.move(stage.toPath(), file.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new AssertionError(error);
        }
    }

    private static boolean matches(MessageDigest hash, String expected) {
        StringBuilder hex = new StringBuilder(64);
        for (byte value : hash.digest()) {
            hex.append(Character.forDigit((value >> 4) & 15, 16));
            hex.append(Character.forDigit(value & 15, 16));
        }
        return expected.contentEquals(hex);
    }

    /*//////////////////////////////////////////////////////////////////////*/

    private static final class archive {
        final MessageDigest hash = sha256();
        final DataInputStream input;
        int position;
        int previous = -1;
        byte[] packed;

        archive(InputStream setup) {
            input = new DataInputStream(new DigestInputStream(new BufferedInputStream(setup, 65536), hash));
        }

        InputStream block(int offset, int marker, byte[] buffer) throws IOException {
            if (offset != previous) {
                if (offset < position) throw new IOException("invalid file order");
                while (position < offset) {
                    int count = Math.min(buffer.length, offset - position);
                    input.readFully(buffer, 0, count);
                    position += count;
                }
                if (Integer.reverseBytes(input.readInt()) != marker) {
                    throw new IOException("unsupported or damaged installer");
                }
                packed = new byte[marker & Integer.MAX_VALUE];
                input.readFully(packed);
                position += packed.length + 4;
                previous = offset;
            }
            return new ByteArrayInputStream(packed);
        }

        void finish(String expected, byte[] buffer) throws IOException {
            while (input.read(buffer) != -1) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("import cancelled");
            }
            if (!matches(hash, expected)) throw new IOException("installer checksum mismatch");
        }
    }

    /*//////////////////////////////////////////////////////////////////////*/

    private static void extract(InputStream catalog, File dir, archive setup, source files) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("cannot create game folder");
        String[] contents = dir.list();
        if (contents == null || contents.length != 0) throw new IOException("expected an empty game folder");
        BufferedReader reader = new BufferedReader(new InputStreamReader(catalog, StandardCharsets.UTF_8));
        String expected = reader.readLine();
        byte[] buffer = new byte[65536];
        String line;
        int count = 0;
        while ((line = reader.readLine()) != null) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("import cancelled");
            String[] item = line.split("\t", 5);
            if (item.length != 5) throw new IOException("invalid game catalog");
            int offset = Integer.parseInt(item[0]);
            int marker = Integer.parseInt(item[1]);
            int size = Integer.parseInt(item[2]);
            String name = item[4];
            File dest = new File(dir, name);
            if (!dest.getCanonicalPath().startsWith(dir.getCanonicalPath() + File.separator)) {
                throw new IOException("invalid game path");
            }
            File parent = dest.getParentFile();
            if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("cannot create " + name);
            Inflater decoder = setup != null && marker < 0 ? new Inflater(true) : null;
            try (InputStream raw = setup == null ? files.open(name) : setup.block(offset, marker, buffer)) {
                if (raw == null) throw new IOException("missing " + name);
                InputStream data = decoder == null ? raw : new InflaterInputStream(raw, decoder, buffer.length);
                write(data, dest, size, item[3], buffer);
            } finally {
                if (decoder != null) decoder.end();
            }
            count++;
        }
        if (count == 0) throw new IOException("empty game catalog");
        if (setup != null) setup.finish(expected, buffer);
    }

    private static void write(InputStream data, File dest, int size, String expected, byte[] buffer)
            throws IOException {
        MessageDigest hash = sha256();
        try (FileOutputStream out = new FileOutputStream(dest)) {
            int n;
            while ((n = data.read(buffer)) != -1) {
                if (n > size) throw new IOException("unexpected file size for " + dest.getName());
                out.write(buffer, 0, n);
                hash.update(buffer, 0, n);
                size -= n;
            }
        }
        if (size != 0 || !matches(hash, expected)) {
            throw new IOException("unsupported or damaged file " + dest.getName());
        }
    }
}
