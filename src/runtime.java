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

    private static final Class<?>[] none = {};
    private static final Class<?>[] string = {String.class};

    /*//////////////////////////////////////////////////////////////////////*/

    static String result(Context context) {
        File log = new File(context.getFilesDir(), "rootfs/home/xuser-1/.cache/Chuzzle2_d3d11.log");
        if (!log.isFile()) return null;
        try (java.io.BufferedReader lines = Files.newBufferedReader(log.toPath())) {
            String line;
            while ((line = lines.readLine()) != null) {
                if (line.contains("VK_ERROR_DEVICE_LOST")) {
                    context.getSharedPreferences("video", 0).edit().putBoolean("software", true).apply();
                    return "the graphics driver stopped. tap play to try software rendering";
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
        if (!ok) throw new IOException("could not unpack " + name);
    }

    private static String environment(Context context, File root, JSONObject graphics) throws Exception {
        String gpu = (String)call(type("core.GPUHelper"), "glGetRenderer", new Class[]{Context.class}, context);
        boolean fallback = gpu.contains("Mali-G57") || context.getSharedPreferences("video", 0).getBoolean("software", false);
        String env = "WINEESYNC=1 DXVK_FRAME_RATE=30 DXVK_STATE_CACHE=0 DXVK_LOG_LEVEL=error"
            + " DXVK_LOG_PATH=Z:\\home\\xuser\\.cache";
        if (!graphics.optBoolean("software", fallback)) return env;
        File dir = new File(context.getFilesDir(), "renderer-1");
        if (!dir.isDirectory()) {
            File stage = new File(context.getFilesDir(), "renderer-partial");
            unpack(context, "renderer.tzst", stage);
            Files.move(stage.toPath(), dir.toPath());
        }
        return env + " LD_LIBRARY_PATH=" + root + "/usr/lib:" + dir
            + " VK_DRIVER_FILES=" + dir + "/lvp.json VK_ICD_FILENAMES=" + dir + "/lvp.json"
            + " LD_PRELOAD=" + dir + "/regions.so MESA_VK_WSI_DEBUG=noshm"
            + " LP_NUM_THREADS=3 MESA_SHADER_CACHE_DISABLE=true";
    }

    /*//////////////////////////////////////////////////////////////////////*/

    static synchronized Intent prepare(Context context, File media) throws Exception {
        for (String[] alias : new String[][]{{"fs", "files"}, {"ca", "cache"}, {"stor", "storage"}}) {
            File link = new File(context.getDataDir(), alias[0]);
            if (!Files.isSymbolicLink(link.toPath())) Os.symlink(alias[1], link.getAbsolutePath());
        }
        Object fs = call(type("xenvironment.RootFS"), "find", new Class[]{Context.class}, context);
        File root = (File)call(fs, "getRootDir", none);
        if (!(boolean)call(fs, "isValid", none)) {
            unpack(context, "rootfs.tzst", root);
            call(fs, "createRFSVersionFile", new Class[]{int.class}, 24);
        }
        Object manager = type("container.ContainerManager").getConstructor(Context.class).newInstance(context);
        Object profile = call(manager, "getContainerById", new Class[]{int.class}, 1);
        if (profile == null) {
            JSONObject options = new JSONObject().put("name", "Chuzzle 2");
            profile = call(manager, "createContainer", new Class[]{JSONObject.class}, options);
            if (profile == null) throw new IOException("could not create game environment");
        }
        call(profile, "setDrives", string, "D:" + media.getAbsolutePath());
        File config = new File(context.getFilesDir(), "graphics.json");
        JSONObject graphics = config.isFile() ? new JSONObject(new String(Files.readAllBytes(config.toPath()), "UTF-8")) : new JSONObject();
        call(profile, "setScreenSize", string, graphics.optString("size", "960x540"));
        call(profile, "setBox64Preset", string, graphics.optString("cpu", "PERFORMANCE"));
        call(profile, "setGraphicsDriver", string, graphics.optString("driver", "vortek,gladio"));
        call(profile, "setDXWrapper", string, graphics.optString("wrapper", "dxvk"));
        call(profile, "setDXWrapperConfig", string, graphics.optString("dx", ""));
        call(profile, "setEnvVars", string, graphics.optString("environment", environment(context, root, graphics)));
        call(profile, "setGraphicsDriverConfig", string, graphics.optString("options", ""));
        call(profile, "saveData", none);
        File saves = new File(media, "Chuzzle2");
        Files.createDirectories(saves.toPath());
        File link = new File(root, "home/xuser-1/.wine/drive_c/users/xuser/AppData/Roaming/Chuzzle2");
        if (!Files.isSymbolicLink(link.toPath())) Os.symlink(saves.getPath(), link.getPath());
        if (!Files.isSameFile(link.toPath(), saves.toPath())) throw new IOException("check save directory");
        return new Intent(context, type("XServerDisplayActivity"))
            .putExtra("container_id", 1)
            .putExtra("exec_path", new File(media, "game/Chuzzle2.exe").getAbsolutePath());
    }
}
