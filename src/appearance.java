package com.cv.Chuzzle2;

import android.app.Activity;
import android.net.Uri;
import android.view.View;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

public final class appearance {
    public static void show(Activity activity, String status, boolean ready, boolean busy,
            Runnable setup, Runnable folder, Runnable play) {
        View decor = activity.getWindow().getDecorView();
        WebView page = decor.findViewWithTag(appearance.class);
        if (page == null) {
            page = new WebView(activity);
            page.setTag(appearance.class);
            page.setBackgroundColor(0xff050177);
            page.setVerticalScrollBarEnabled(false);
            page.setOnLongClickListener(view -> true);
            WebSettings settings = page.getSettings();
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setBlockNetworkLoads(true);
            settings.setJavaScriptEnabled(true);
            FrameLayout frame = new FrameLayout(activity);
            frame.setBackgroundColor(0xff050177);
            frame.setFitsSystemWindows(true);
            frame.addView(page);
            activity.setContentView(frame);
        }

        page.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!busy && request.isForMainFrame() && request.hasGesture()) {
                    String action = request.getUrl().toString();
                    if (ready && action.equals("chuzzle://play")) play.run();
                    if (!ready && action.equals("chuzzle://setup")) setup.run();
                    if (!ready && action.equals("chuzzle://folder")) folder.run();
                }
                return true;
            }
        });
        Uri.Builder url = Uri.parse("file:///android_asset/importer/index.html").buildUpon();
        if (ready) url.appendQueryParameter("ready", "1");
        if (busy) url.appendQueryParameter("busy", "1");
        if (status != null) url.appendQueryParameter("status", status);
        page.loadUrl(url.toString());
    }
}
