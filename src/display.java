package com.cv.Chuzzle2;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Point;
import android.view.WindowManager;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.regex.Pattern;

final class display {
    static void choose(Activity activity) {
        SharedPreferences video = activity.getSharedPreferences("video", 0);
        String[] modes = {"balanced", "native"};
        new AlertDialog.Builder(activity, android.R.style.Theme_Material_Light_Dialog_Alert)
            .setTitle("resolution on next launch")
            .setSingleChoiceItems(modes, video.getBoolean("native", false) ? 1 : 0, (dialog, index) -> {
                video.edit().putBoolean("native", index == 1).apply();
                dialog.dismiss();
            }).setNegativeButton("cancel", null).show();
    }

    static String size(Context context, boolean mali) {
        Point pixels = new Point();
        context.getSystemService(WindowManager.class).getDefaultDisplay().getRealSize(pixels);
        int width = Math.max(pixels.x, pixels.y);
        int height = Math.min(pixels.x, pixels.y);
        SharedPreferences video = context.getSharedPreferences("video", 0);
        int limit = video.getBoolean("fallback2", false) ? 360
            : video.getBoolean("native", false) ? height : mali ? 648 : 720;
        int target = Math.min(height, limit);
        int scaled = Math.round(width * (float)target / height);
        return (scaled + (scaled & 1)) + "x" + target;
    }

    /*//////////////////////////////////////////////////////////////////////*/

    static void configure(File saves, String size) throws IOException {
        Files.createDirectories(saves.toPath());
        File settings = new File(saves, "settings.txt");
        fullscreen(settings, size);
        File sandbox = new File(saves, "_sandbox/settings.txt");
        if (sandbox.isFile()) fullscreen(sandbox, size);
    }

    private static void fullscreen(File file, String size) throws IOException {
        String monitor = ".win32@MonitorRez(" + size + ")";
        String resolution = size.replace('x', ',');
        String before = file.isFile()
            ? new String(Files.readAllBytes(file.toPath()), StandardCharsets.ISO_8859_1) : "";
        String after = before;
        for (String suffix : new String[]{"", "[Fullscreen]"}) {
            after = set(after, "Graphics.Fullscreen" + monitor + suffix, "true");
            after = set(after, "Graphics.Resolution" + monitor + suffix, resolution);
        }
        if (before.equals(after)) return;
        File stage = new File(file.getParentFile(), ".display.tmp");
        Files.write(stage.toPath(), after.getBytes(StandardCharsets.ISO_8859_1));
        Files.move(stage.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String set(String text, String name, String value) {
        String line = name + "=" + value;
        java.util.regex.Matcher match = Pattern.compile("(?m)^" + Pattern.quote(name) + "=[^\\r\\n]*").matcher(text);
        if (match.find()) return match.replaceAll(line);
        return text + (text.isEmpty() || text.endsWith("\n") ? "" : "\r\n") + line + "\r\n";
    }
}
