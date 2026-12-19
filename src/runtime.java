package com.cv.Chuzzle2;

import android.content.Context;
import android.content.Intent;
import android.system.Os;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import org.json.JSONObject;

final class runtime {
    private static Class<?> type(String name) throws Exception {
        return Class.forName("com.winlator." + name);
    }

    private static Object call(Object target, String name, Class<?>[] signature, Object... args) throws Exception {
        Class<?> owner = target instanceof Class ? (Class<?>)target : target.getClass();
        Method method = owner.getDeclaredMethod(name, signature);
        method.setAccessible(true);
        return method.invoke(target instanceof Class ? null : target, args);
    }

    /*//////////////////////////////////////////////////////////////////////*/

    static String result(Context context) {
        File log = new File(context.getFilesDir(), "rootfs/home/xuser-1/.cache/Chuzzle2_d3d11.log");
        if (!log.isFile()) return null;
        try (java.io.BufferedReader lines = Files.newBufferedReader(log.toPath())) {
            String line;
            while ((line = lines.readLine()) != null) {
                if (line.contains("VK_ERROR_DEVICE_LOST")) {
                    context.getSharedPreferences("video", 0).edit().putBoolean("fallback2", true).apply();
                    return "The graphics driver stopped. Tap Retry to try software rendering.";
                }
            }
        } catch (IOException error) {
            android.util.Log.w("Chuzzle", "could not read graphics log", error);
        }
        return null;
    }

    private static void unpack(Context context, String name, File target) throws Exception {
        Files.createDirectories(target.toPath());
        Class<?> format = type("core.TarCompressorUtils$Type");
        boolean ok = (boolean)call(type("core.TarCompressorUtils"), "extract",
            new Class[]{format, Context.class, String.class, File.class},
            format.getField("ZSTD").get(null), context, name, target);
        if (!ok) throw new IOException("Could not unpack " + name);
    }

    private static String queue(Context context) throws Exception {
        File dir = new File(context.getFilesDir(), "vulkan");
        Files.createDirectories(dir.toPath());
        File library = new File(dir, "queue.so");
        try (java.io.InputStream data = context.getAssets().open("queue.so")) {
            Files.copy(data, library.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        JSONObject layer = new JSONObject().put("name", "VK_LAYER_CV_queue").put("type", "GLOBAL")
            .put("library_path", library.getAbsolutePath()).put("api_version", "1.1.0")
            .put("implementation_version", "1").put("description", "synchronized presentation");
        JSONObject manifest = new JSONObject().put("file_format_version", "1.0.0").put("layer", layer);
        Files.write(new File(dir, "queue.json").toPath(), manifest.toString().getBytes("UTF-8"));
        return " VK_LAYER_PATH=" + dir + " VK_INSTANCE_LAYERS=VK_LAYER_CV_queue";
    }

    private static String environment(Context context, File root, JSONObject graphics, boolean mali) throws Exception {
        boolean fallback = context.getSharedPreferences("video", 0).getBoolean("fallback2", false);
        String env = "WINEESYNC=1 DXVK_FRAME_RATE=60 DXVK_STATE_CACHE=" + (mali ? "1" : "0") + " DXVK_LOG_LEVEL=error"
            + " DXVK_LOG_PATH=Z:\\home\\xuser\\.cache";
        if (!graphics.optBoolean("software", fallback)) return mali ? env + queue(context) : env;
        File dir = new File(context.getFilesDir(), "renderer-2");
        if (!dir.isDirectory()) {
            File stage = new File(context.getFilesDir(), "renderer-partial");
            unpack(context, "renderer.tzst", stage);
            Files.move(stage.toPath(), dir.toPath());
        }
        return env + " LD_LIBRARY_PATH=" + root + "/usr/lib:" + dir
            + " VK_DRIVER_FILES=" + dir + "/lvp.json VK_ICD_FILENAMES=" + dir + "/lvp.json"
            + " LD_PRELOAD=" + dir + "/regions.so MESA_VK_WSI_DEBUG=noshm"
            + " LP_NUM_THREADS=5 MESA_SHADER_CACHE_DISABLE=true";
    }

    /*//////////////////////////////////////////////////////////////////////*/

    private static JSONObject read(File file) throws Exception {
        if (!file.isFile()) return new JSONObject();
        return new JSONObject(new String(Files.readAllBytes(file.toPath()), "UTF-8"));
    }

    static synchronized Intent prepare(Context context, File media) throws Exception {
        for (String[] alias : new String[][]{{"fs", "files"}, {"ca", "cache"}, {"stor", "storage"}}) {
            File link = new File(context.getDataDir(), alias[0]);
            if (!Files.isSymbolicLink(link.toPath())) Os.symlink(alias[1], link.getAbsolutePath());
        }
        File files = context.getFilesDir();
        File root = new File(files, "rootfs");
        if (!new File(root, ".compact").exists()) {
            File stage = new File(files, "runtime-stage");
            unpack(context, "rootfs.tzst", stage);
            File home = new File(stage, "home/xuser-1");
            unpack(context, "container_pattern.tzst", home);
            Files.createDirectories(new File(stage, ".winlator").toPath());
            Files.write(new File(stage, ".winlator/.rfs_version").toPath(), "24".getBytes("UTF-8"));
            Files.write(new File(stage, ".compact").toPath(), new byte[0]);
            if (root.exists()) {
                File previous = new File(root, "home/xuser-1/.wine/drive_c/users/xuser/AppData/Roaming/Chuzzle2");
                if (previous.exists() && !Files.isSymbolicLink(previous.toPath()))
                    throw new IOException("Back up the old save directory before upgrading");
                Files.move(root.toPath(), new File(context.getCacheDir(), "old-runtime").toPath());
            }
            Files.move(stage.toPath(), root.toPath());
        }
        File old = new File(files, "renderer-1");
        if (old.isDirectory()) Files.move(old.toPath(), new File(context.getCacheDir(), "old-renderer").toPath());

        File modules = new File(root, "opt/wine/lib/wine/x86_64-windows");
        File system = new File(root, "home/xuser-1/.wine/drive_c/windows/system32");
        File linked = new File(root, ".linked");
        if (!linked.exists()) {
            try (java.nio.file.DirectoryStream<java.nio.file.Path> entries = Files.newDirectoryStream(modules.toPath())) {
                for (java.nio.file.Path module : entries) {
                    String name = module.getFileName().toString();
                    if (name.startsWith("d3d") || name.startsWith("dxgi") || name.startsWith("wined3d")
                        || name.endsWith(".sys")) continue;
                    File target = new File(system, name);
                    if (!Files.exists(target.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
                        Os.symlink(module.toString(), target.getAbsolutePath());
                }
            }
            Files.write(linked.toPath(), new byte[0]);
        }

        File config = new File(files, "graphics.json");
        JSONObject graphics = read(config);
        String gpu = (String)call(type("core.GPUHelper"), "glGetRenderer", new Class[]{Context.class}, context);
        boolean mali = gpu.contains("Mali-G57");
        String options = mali ? "vkMaxVersion=1.1,asyncPipelineCreation=false,resourceMemoryType=0,presentMode=2,framerate=60|" : "";
        File path = new File(root, "home/xuser-1/.container");
        JSONObject profile = read(path);
        profile.put("id", 1).put("name", "Chuzzle 2").put("drives", "D:" + media.getAbsolutePath());
        String size = graphics.optString("size", display.size(context, mali));
        // boolean portrait = importer.settings(context, media, vertical);
        // if (portrait) size = "648x1436";
        importer.settings(context, media);
        importer.sky(context, media, mali);
        display.configure(new File(media, "Chuzzle2"), size);
        profile.put("screenSize", size);
        profile.put("box64Preset", graphics.optString("cpu", "PERFORMANCE"));
        profile.put("graphicsDriver", graphics.optString("driver", "vortek,gladio"));
        profile.put("dxwrapper", graphics.optString("wrapper", "dxvk"));
        profile.put("dxwrapperConfig", graphics.optString("dx", ""));
        profile.put("graphicsDriverConfig", graphics.optString("options", options));
        profile.put("envVars", graphics.optString("environment", environment(context, root, graphics, mali)));
        profile.put("audioDriver", "alsa").put("hudMode", 0).put("startupSelection", 1);
        profile.put("desktopTheme", "LIGHT,IMAGE,#0277bd");
        profile.put("wincomponents", "direct3d=0,directsound=0,directmusic=0,directshow=0,directplay=0,"
            + "xaudio=0,vcrun2005=0,vcrun2010=0,wmdecoder=0");
        File next = new File(path.getParentFile(), ".next");
        Files.write(next.toPath(), profile.toString().getBytes("UTF-8"));
        Os.rename(next.getPath(), path.getPath());
        File saves = new File(media, "Chuzzle2");
        Files.createDirectories(saves.toPath());
        File link = new File(root, "home/xuser-1/.wine/drive_c/users/xuser/AppData/Roaming/Chuzzle2");
        if (!Files.isSymbolicLink(link.toPath())) Os.symlink(saves.getPath(), link.getPath());
        if (!Files.isSameFile(link.toPath(), saves.toPath())) throw new IOException("Check save directory");
        return new Intent(context, type("XServerDisplayActivity"))
            // .putExtra("portrait", portrait)
            .putExtra("container_id", 1)
            .putExtra("exec_path", new File(media, "game/Chuzzle2.exe").getAbsolutePath());
    }
}
