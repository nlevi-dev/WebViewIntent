package com.nlevidev.webviewintent;

import android.annotation.SuppressLint;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.webkit.CookieManager;
import android.webkit.GeolocationPermissions;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebStorage;
import android.webkit.WebViewDatabase;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

import java.io.ByteArrayInputStream;
import java.util.Objects;

public class MainActivity extends AppCompatActivity {

    private static final String[] blacklistAny = {};
    private static final String[] blacklistPrefixes = {"","http://","https://","www.","http://www.","https://www."};
    private static final String[] blacklistStart = {};
    private static final String[] whitelistStart = {"google.com/url?q="};
    private WebView webView;
    private ProgressBar progressBar;
    private TextView titleView;
    private String currentUrl = "";

    private static final String PREFS = "settings";
    private static final String PREF_CLEAR_ON_EXIT = "clear_on_exit";
    private static final String PREF_AD_BLOCK = "ad_block";
    private SharedPreferences prefs;
    private AdBlocker adBlocker;
    private volatile boolean adBlockEnabled;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        WindowCompat.setDecorFitsSystemWindows(getWindow(), true);
        Objects.requireNonNull(getSupportActionBar()).hide();

        titleView = findViewById(R.id.actionbar_title);
        titleView.setOnClickListener(v -> copyUrlToClipboard());
        progressBar = findViewById(R.id.actionbar_progress);
        findViewById(R.id.actionbar_settings).setOnClickListener(v -> showSettings());

        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        adBlocker = new AdBlocker(this);
        adBlockEnabled = prefs.getBoolean(PREF_AD_BLOCK, true);
        initAdBlocker();

        webView = findViewById(R.id.webview);

        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);

        webView.setWebViewClient(new WebViewClient() {

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                updateTitle(url);
                if (progressBar != null) progressBar.setVisibility(View.VISIBLE);
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                updateTitle(url);
                if (progressBar != null) progressBar.setVisibility(View.GONE);
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                if (adBlockEnabled && !request.isForMainFrame()
                        && adBlocker.isBlocked(request.getUrl().getHost())) {
                    return new WebResourceResponse("text/plain", "utf-8",
                            new ByteArrayInputStream(new byte[0]));
                }
                return null;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                checkBlacklistAndQuit(uri.toString());
                String scheme = uri.getScheme();
                if (scheme != null && (scheme.equals("http") || scheme.equals("https"))) {
                    view.loadUrl(uri.toString());
                    return true;
                }
                try {
                    if (uri.toString().startsWith("intent://")) {
                        Intent intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME);
                        startActivity(intent);
                    } else {
                        Intent intent = new Intent(Intent.ACTION_VIEW, uri);
                        startActivity(intent);
                    }
                } catch (Exception ignored) {}
                return true;
            }
        });

        if (savedInstanceState == null && prefs.getBoolean(PREF_CLEAR_ON_EXIT, false)) {
            // Also wipe on a fresh start, in case the previous run was killed
            // (e.g. swiped away) before onDestroy could clear it.
            clearUserData(() -> handleIntent(getIntent()));
        } else {
            handleIntent(getIntent());
        }
    }

    private void initAdBlocker() {
        if (!adBlockEnabled) return;
        if (adBlocker.hasList()) {
            adBlocker.load(null);
        } else {
            // First start (or list missing): fetch the blocklist.
            downloadBlocklist();
        }
    }

    private void downloadBlocklist() {
        Toast.makeText(this, R.string.blocklist_downloading, Toast.LENGTH_SHORT).show();
        adBlocker.download(count -> {
            if (isFinishing()) return;
            if (count < 0) {
                Toast.makeText(this, R.string.blocklist_failed, Toast.LENGTH_LONG).show();
            } else {
                Toast.makeText(this, getString(R.string.blocklist_ready, count),
                        Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void showSettings() {
        String[] items = {
                getString(R.string.setting_clear_on_exit),
                getString(R.string.setting_ad_block),
        };
        boolean[] checked = {
                prefs.getBoolean(PREF_CLEAR_ON_EXIT, false),
                adBlockEnabled,
        };
        new AlertDialog.Builder(this)
                .setTitle(R.string.settings)
                .setMultiChoiceItems(items, checked, (dialog, which, isChecked) -> {
                    if (which == 0) {
                        prefs.edit().putBoolean(PREF_CLEAR_ON_EXIT, isChecked).apply();
                    } else if (which == 1) {
                        prefs.edit().putBoolean(PREF_AD_BLOCK, isChecked).apply();
                        adBlockEnabled = isChecked;
                        initAdBlocker();
                    }
                })
                .setNeutralButton(R.string.update_blocklist, (d, w) -> downloadBlocklist())
                .setPositiveButton(R.string.close, null)
                .show();
    }

    /** Wipes cookies, web storage, cache, history, form data and saved credentials. */
    private void clearUserData(Runnable onDone) {
        WebStorage.getInstance().deleteAllData();
        GeolocationPermissions.getInstance().clearAll();
        WebViewDatabase.getInstance(this).clearHttpAuthUsernamePassword();
        webView.clearCache(true);
        webView.clearFormData();
        webView.clearHistory();
        CookieManager cookies = CookieManager.getInstance();
        cookies.removeAllCookies(removed -> {
            cookies.flush();
            if (onDone != null) onDone.run();
        });
    }

    @Override
    protected void onDestroy() {
        if (isFinishing() && prefs.getBoolean(PREF_CLEAR_ON_EXIT, false)) {
            clearUserData(null);
        }
        super.onDestroy();
    }

    private void updateTitle(String url) {
        currentUrl = url;
        if (titleView != null) {
            titleView.setText(url);
        }
    }

    private void copyUrlToClipboard() {
        if (currentUrl == null || currentUrl.isEmpty()) return;

        ClipboardManager clipboard =
                (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        ClipData clip = ClipData.newPlainText("URL", currentUrl);
        clipboard.setPrimaryClip(clip);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    private void checkBlacklistAndQuit(String url) {
        url = url.toLowerCase();
        String urlBeforeQuery = url.split("\\?")[0];
        for (String black : blacklistAny) {
            black = black.toLowerCase();
            if (urlBeforeQuery.contains(black)) {
                showBlacklistToastAndQuit();
                return;
            }
        }
        for (String prefix : blacklistPrefixes) {
            for (String blackStart : blacklistStart) {
                boolean whitelisted = false;
                for (String whiteStart : whitelistStart) {
                    String white = (prefix + whiteStart).toLowerCase();
                    if (url.startsWith(white)) {
                        whitelisted = true;
                        break;
                    }
                }
                if (whitelisted) continue;
                String black = (prefix + blackStart).toLowerCase();
                if (url.startsWith(black)) {
                    showBlacklistToastAndQuit();
                    return;
                }
            }
        }
    }

    private void showBlacklistToastAndQuit() {
        Toast.makeText(this, "Blacklisted activity!", Toast.LENGTH_LONG).show();
        if (prefs.getBoolean(PREF_CLEAR_ON_EXIT, false)) {
            clearUserData(null);
            CookieManager.getInstance().flush();
        }
        System.exit(0);
    }

    private void handleIntent(Intent intent) {
        Uri data = intent.getData();
        if (data != null) {
            checkBlacklistAndQuit(data.toString());
            webView.loadUrl(data.toString());
        } else {
            webView.loadUrl("https://example.com");
        }
    }

    @SuppressLint("GestureBackNavigation")
    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) {
            webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}