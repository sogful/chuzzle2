package com.cv.Chuzzle2;

import java.io.EOFException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class importer {
    public interface source {
        Collection<String> paths() throws IOException;
        InputStream open(String path) throws IOException;
    }

    public static void install(InputStream setup, File game) throws IOException {
        if (setup == null) throw new IOException("Could not open installer");
        try {
            extract(game, new installer(setup));
        } catch (EOFException | java.util.zip.ZipException error) {
            throw new IOException("Could not read this installer. Try selecting the installed game folder", error);
        }
    }

    static void settings(android.content.Context context, File media) throws IOException {
        File game = new File(media, "game/Chuzzle2.exe");
        if (game.length() != 5286400) return;
        int fullscreen = 0x1d654a;
        byte[] data = Files.readAllBytes(game.toPath());
        String current = digest(data);
        String vertical = "9351ea1eb34ca3b6c324526979f417730036f7ac74b9772f91786678d3335dd5";
        String horizontal = "c7489b7cdc22602d01d880abad46d865d318511d828710ca14797fba8f288c16";
        // String target = portrait ? vertical : horizontal;
        String target = horizontal;
        if (current.equals(target)) return;
        if (current.equals("cfd5d50c379e0d805a25f40701f073545ffaf62e3cee30cad21f15ab9bd53d1c")) {
            Files.write(new File(context.getFilesDir(), "Chuzzle2.original").toPath(), data);
        } else if (current.equals(vertical)
                || current.equals("7e854225103161cd2439d4456bbf6f1f0813695d9feef23c781d0c0fbaa4a0c1")) {
            data = Files.readAllBytes(new File(context.getFilesDir(), "Chuzzle2.original").toPath());
            if (!digest(data).equals("cfd5d50c379e0d805a25f40701f073545ffaf62e3cee30cad21f15ab9bd53d1c")) {
                throw new IOException("Check the original game files");
            }
        } else if (!current.equals("55ee3551e38c478bf3c2590b49feecb22f55bb0747e35d088be6bf34e1966b8a")) {
            return;
        }
        int gamepad = fullscreen + 0xa4;
        data[fullscreen] = (byte)0xe9;
        java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putInt(fullscreen + 1, gamepad - fullscreen - 5);
        // route F12 release to the game's save callback
        patch(data, 0x323afb, "4883fe7b7537488b0d48a51d004885c9742b488b01ff90f8010000eb20");
        // virtual height, title button radius and spacing, board height
        // patch(data, 0x1d959d, portrait ? "bba12400" : "73272500");
        // patch(data, 0x1d95c2, portrait ? "f00a0000" : "20030000");
        // patch(data, 0x2d1420, portrait ? "a0b11400" : "e00d1400");
        // patch(data, 0x2d1444, portrait ? "580e1400" : "f4e11300");
        // patch(data, 0x182ec9, portrait ? "f30f10059bcd28009090909090" : "f30f104124f30f5c057af32800");
        // layout(data, portrait);
        if (!digest(data).equals(target)) throw new IOException("Unexpected game layout");
        File stage = new File(game.getParentFile(), ".settings.tmp");
        Files.write(stage.toPath(), data);
        Files.move(stage.toPath(), game.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        // return portrait;
    }

    /*//////////////////////////////////////////////////////////////////////*/

    // private static void layout(byte[] data, boolean portrait) {
        // use the bottom-centered board with room for its frame
        // patch(data, 0x182a5a, portrait ? "909090909090" : "0f855d040000");
        // patch(data, 0x182c45, portrait ? "909090909090" : "0f84ac0b0000");
        // patch(data, 0x182c52, portrait ? "eb4d9090909090" : "80b9d40e000071");
        // patch(data, 0x182ac8, portrait ? "c8f72800" : "8ccb2800");
        // patch(data, 0x182ae2, portrait ? "6ad12800" : "16d12800");
        // patch(data, 0x182ad9, portrait ? "73d12800" : "ffd02800");

        // anchor the bottle and hint above the board
        // patch(data, 0x6c43a, portrait ? "e9ae0200009090" : "488b1d67ce4500");
        // patch(data, 0x6c6ed, portrait
            // ? "f30f107720f3410f59f3f3410f113641c746040000f0c3b8000048c4660f6ef8eb41"
            // : "48833dabcb4500007459e86497120084c07450488b0599cb4500f30f10481cf30f5c");

        // center each mode logo using the page width instead of the left margin
        // java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        // int width = portrait ? 0x423758 : 0x4d0528;
        // for (int offset : new int[]{0x267ee, 0x26902, 0x26a0c, 0x26b09, 0x26c0c, 0x26d0c, 0x26e05, 0x26f1b,
                // 0x27015, 0x27146, 0x27246, 0x2734c, 0x2745c, 0x27552, 0x2765e, 0x27761}) {
            // data[offset] = (byte)(portrait ? 0x10 : 0x5c);
            // buffer.putInt(offset + 2, width - offset - 6);
        // }
    // }

    private static void patch(byte[] data, int offset, String hex) {
        for (int i = 0; i < hex.length(); i += 2) {
            data[offset + i / 2] = (byte)Integer.parseInt(hex.substring(i, i + 2), 16);
        }
    }

    private static String digest(byte[] data) {
        MessageDigest hash = sha256();
        hash.update(data);
        return hex(hash);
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
        return expected.equals(hex(hash));
    }

    private static String hex(MessageDigest hash) {
        StringBuilder hex = new StringBuilder(64);
        for (byte value : hash.digest()) {
            hex.append(Character.forDigit((value >> 4) & 15, 16));
            hex.append(Character.forDigit(value & 15, 16));
        }
        return hex.toString();
    }

    /*//////////////////////////////////////////////////////////////////////*/

    static boolean ready(File dir) {
        return new File(dir, "Chuzzle2.exe").isFile() && !new File(dir, ".importing").exists();
    }

    static boolean assetdir(String name) {
        return name.matches("(?i)ads|data|images|music|shaders|sounds");
    }

    static boolean gamefile(String name) {
        return name.equalsIgnoreCase("Chuzzle2.exe") || name.matches("(?i).+\\.(dll|cfg|ini|pak|bundle)");
    }

    static void validate(String name) throws IOException {
        if (name.isEmpty() || name.equals(".") || name.equals("..") || name.equalsIgnoreCase(".importing")
                || !name.matches("[^\\p{Cntrl}:/\\\\]+")) throw new IOException("Invalid game path");
    }

    static synchronized void extract(File dir, source files) throws IOException {
        Collection<String> paths = files.paths();
        Set<String> names = new HashSet<>();
        boolean images = false;
        boolean data = false;
        for (String path : paths) {
            for (String part : path.split("/", -1)) validate(part);
            String key = path.toLowerCase(Locale.ROOT);
            if (!names.add(key)) throw new IOException("Duplicate game file");
            images |= key.startsWith("images/");
            data |= key.startsWith("data/");
        }
        if (!names.contains("chuzzle2.exe") || !data || !images) {
            throw new IOException("Choose the Chuzzle 2 installer or a folder with Chuzzle2.exe, data and images");
        }
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create game folder");
        File pending = new File(dir, ".importing");
        if (!pending.isFile()) {
            String[] contents = dir.list();
            if (contents == null || contents.length != 0 || !pending.createNewFile()) {
                throw new IOException("The game folder is already in use.");
            }
        }
        byte[] buffer = new byte[65536];
        long remaining = 1073741824L;
        String base = dir.getCanonicalPath() + File.separator;
        for (String path : paths) {
            boolean executable = path.equalsIgnoreCase("Chuzzle2.exe");
            File dest = new File(dir, executable ? "Chuzzle2.exe" : path);
            if (!dest.getCanonicalPath().startsWith(base)) throw new IOException("Invalid game path");
            File parent = dest.getParentFile();
            if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("Cannot create " + path);
            try (InputStream input = files.open(path)) {
                if (input == null) throw new IOException("Missing " + path);
                try (FileOutputStream out = new FileOutputStream(dest)) {
                    if (executable) {
                        if (input.read() != 'M' || input.read() != 'Z') throw new IOException("Invalid Chuzzle2.exe");
                        out.write('M');
                        out.write('Z');
                    }
                    int n;
                    while ((n = input.read(buffer)) != -1) {
                        if (Thread.currentThread().isInterrupted()) throw new IOException("Import cancelled");
                        remaining -= n;
                        if (remaining < 0) throw new IOException("Game files are too large");
                        out.write(buffer, 0, n);
                    }
                }
            }
        }
        Files.delete(pending.toPath());
    }
}
