package com.cv.Chuzzle2;

// import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
// import android.graphics.drawable.Icon;
import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

import java.io.*;
import java.util.*;

public class main extends Activity {
    private File root;
    private Thread job;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        Window window = getWindow();
        window.setStatusBarColor(0);
        window.setNavigationBarColor(0);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams layout = window.getAttributes();
            layout.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(layout);
        }
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false);
        immersive();
        for (File dir : getExternalMediaDirs()) {
            if (dir != null && dir.canWrite()) {
                root = dir;
                break;
            }
        }
        if (getIntent().hasExtra("start_path")) {
            String error = runtime.result(this);
            if (error == null) finishAndRemoveTask();
            else display(error);
        } else if (ready()) {
            play();
        } else {
            display(null);
        }
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) immersive();
    }

    private void immersive() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController bars = getWindow().getDecorView().getWindowInsetsController();
            if (bars == null) return;
            bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            bars.hide(WindowInsets.Type.systemBars());
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    private boolean ready() {
        return root != null && importer.ready(new File(root, "game"));
    }

    private String detail(Exception error) {
        if (error instanceof SecurityException || error instanceof java.nio.file.AccessDeniedException) {
            return "Access denied. Check the selected files and try again.";
        }
        if (error instanceof java.nio.file.FileSystemException) {
            return "Could not save the game files. Check available storage and try again.";
        }
        String message = error.getMessage();
        if (message == null || message.isEmpty()) return "Please try again.";
        return Character.toUpperCase(message.charAt(0)) + message.substring(1);
    }

    private void display(String message) {
        if (job != null) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        appearance.show(this, root == null ? "Media storage unavailable." : message, root == null || ready(),
            job != null,
            () -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1),
            () -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 2),
            root == null ? this::recreate : this::play);
    }

    // private void shortcut() {
        // ShortcutManager shortcuts = getSystemService(ShortcutManager.class);
        // if (shortcuts == null || !shortcuts.getDynamicShortcuts().isEmpty()) return;
        // ShortcutInfo portrait = new ShortcutInfo.Builder(this, "portrait")
            // .setShortLabel("portrait (experimental)")
            // .setIcon(Icon.createWithResource(this, getApplicationInfo().icon))
            // .setIntent(new Intent(this, main.class).setAction("com.cv.Chuzzle2.PORTRAIT"))
            // .build();
        // shortcuts.addDynamicShortcuts(Collections.singletonList(portrait));
    // }

    private void play() {
        if (job != null) return;
        job = new Thread(() -> {
            try {
                // shortcut();
                ShortcutManager shortcuts = getSystemService(ShortcutManager.class);
                if (shortcuts != null && !shortcuts.getDynamicShortcuts().isEmpty()) {
                    shortcuts.removeDynamicShortcuts(Collections.singletonList("portrait"));
                }
            } catch (RuntimeException error) {
                android.util.Log.w("Chuzzle", "shortcut unavailable", error);
            }
            try {
                // Intent game = runtime.prepare(this, root, "com.cv.Chuzzle2.PORTRAIT".equals(getIntent().getAction()));
                Intent game = runtime.prepare(this, root);
                runOnUiThread(() -> {
                    job = null;
                    if (isDestroyed() || isFinishing()) return;
                    getApplication().registerActivityLifecycleCallbacks(new touch());
                    startActivity(game);
                    finish();
                });
            } catch (Exception error) {
                android.util.Log.e("Chuzzle", "startup failed", error);
                runOnUiThread(() -> {
                    job = null;
                    if (!isDestroyed()) display("Could not start the game. " + detail(error));
                });
            }
        });
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(new View(this));
        job.start();
    }

    /*//////////////////////////////////////////////////////////////////////*/

    private class tree implements importer.source {
        final Uri base;
        final Map<String, String> ids = new HashMap<>();
        final Set<String> loaded = new HashSet<>();

        tree(Uri uri) {
            base = uri;
            ids.put("", DocumentsContract.getTreeDocumentId(uri));
        }

        String resolve(String path) throws IOException {
            if (ids.containsKey(path)) return ids.get(path);
            String dir = path.substring(0, Math.max(0, path.lastIndexOf('/')));
            String parent = resolve(dir);
            if (loaded.add(dir)) {
                Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(base, parent);
                String[] fields = {Document.COLUMN_DISPLAY_NAME, Document.COLUMN_DOCUMENT_ID};
                try (Cursor cursor = getContentResolver().query(children, fields, null, null, null)) {
                    if (cursor == null) throw new IOException("Cannot list folder");
                    while (cursor.moveToNext()) {
                        String name = cursor.getString(0);
                        if (name != null && !name.contains("/"))
                            ids.put(dir.isEmpty() ? name : dir + "/" + name, cursor.getString(1));
                    }
                }
            }
            if (!ids.containsKey(path)) throw new IOException("Missing " + path);
            return ids.get(path);
        }

        public InputStream open(String path) throws IOException {
            return getContentResolver().openInputStream(DocumentsContract.buildDocumentUriUsingTree(base, resolve(path)));
        }
    }

    /*//////////////////////////////////////////////////////////////////////*/

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null || job != null) return;
        Uri uri = data.getData();
        job = new Thread(() -> {
            String message = null;
            try (InputStream catalog = getAssets().open("importer/assets/static/catalog.txt")) {
                File game = new File(root, "game");
                if (code == 1) {
                    try (InputStream input = getContentResolver().openInputStream(uri)) {
                        importer.install(input, catalog, game);
                    }
                } else {
                    importer.folder(catalog, game, new tree(uri));
                }
            } catch (Exception error) {
                message = "Import failed. " + detail(error);
                android.util.Log.e("Chuzzle", "import failed", error);
            }
            String resulttext = message;
            runOnUiThread(() -> {
                job = null;
                if (isDestroyed() || isFinishing()) return;
                if (resulttext == null) play();
                else display(resulttext);
            });
        });
        display("Copying and checking game files");
        job.start();
    }

    @Override protected void onDestroy() {
        if (job != null) job.interrupt();
        super.onDestroy();
    }
}
