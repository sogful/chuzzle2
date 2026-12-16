package cat.soggy.chuzzle2;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;

public class main extends Activity {
    private File root;
    private TextView status;
    private Button setup, folder, launch;
    private Thread job;

    private Button button(LinearLayout view, String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setAllCaps(false);
        button.setOnClickListener(v -> action.run());
        view.addView(button, -1, -2);
        return button;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        int pad = (int)(24 * getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad * 3, pad, pad * 2);
        scroll.addView(content);
        setContentView(scroll);
        TextView title = new TextView(this);
        title.setText("Chuzzle 2");
        title.setTextSize(30);
        content.addView(title);
        status = new TextView(this);
        status.setTextSize(17);
        status.setPadding(0, pad, 0, pad);
        content.addView(status, -1, -2);
        setup = button(content, "select installer", () -> startActivityForResult(
            new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1));
        folder = button(content, "select game folder", () -> startActivityForResult(
            new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 2));
        launch = button(content, "open Winlator", () -> {
            Intent intent = getPackageManager().getLaunchIntentForPackage("com.winlator");
            if (intent != null) startActivity(intent);
            else status.setText("install Winlator first");
        });
        for (File dir : getExternalMediaDirs()) {
            if (dir != null && dir.canWrite()) {
                root = dir;
                break;
            }
        }
        display(null);
    }

    private void display(String message) {
        boolean ready = root != null && new File(root, "game/play.bat").isFile();
        setup.setEnabled(!ready && root != null && job == null);
        folder.setEnabled(setup.isEnabled());
        launch.setVisibility(ready ? 0 : 8);
        if (root == null) status.setText("media storage unavailable");
        else if (message != null) status.setText(message);
        else if (ready) status.setText("game imported\n\nmap this folder to a drive in Winlator and run game\\play.bat\n\n" + root);
        else status.setText("select SetupChuzzle2.exe or your installed Windows game folder. this preview requires Winlator.");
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
                    if (cursor == null) throw new IOException("cannot list folder");
                    while (cursor.moveToNext()) {
                        String name = cursor.getString(0);
                        if (name != null && !name.contains("/"))
                            ids.put(dir.isEmpty() ? name : dir + "/" + name, cursor.getString(1));
                    }
                }
            }
            if (!ids.containsKey(path)) throw new IOException("missing " + path);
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
            File stage = null;
            String message = null;
            try (InputStream catalog = getAssets().open("catalog.txt")) {
                stage = Files.createTempDirectory(root.toPath(), "import-").toFile();
                if (code == 1) {
                    try (InputStream input = getContentResolver().openInputStream(uri)) {
                        importer.install(input, catalog, stage);
                    }
                } else {
                    importer.folder(catalog, stage, new tree(uri));
                }
                String script = "@echo off\r\ncd /d \"%~dp0\"\r\nset \"APPDATA=%~dp0..\"\r\nstart /wait Chuzzle2.exe\r\n";
                Files.write(new File(stage, "play.bat").toPath(), script.getBytes("US-ASCII"));
                Files.move(stage.toPath(), new File(root, "game").toPath());
            } catch (Exception error) {
                message = "import failed. " + error.getMessage();
                if (stage != null) discard(stage);
            }
            String resulttext = message;
            runOnUiThread(() -> {
                job = null;
                display(resulttext);
            });
        });
        display("copying and checking game files");
        job.start();
    }

    private void discard(File dir) {
        File[] files = dir.listFiles();
        if (files != null) for (File file : files) {
            if (file.isDirectory() && !Files.isSymbolicLink(file.toPath())) discard(file);
            else file.delete();
        }
        dir.delete();
    }

    @Override protected void onDestroy() {
        if (job != null) job.interrupt();
        super.onDestroy();
    }
}
