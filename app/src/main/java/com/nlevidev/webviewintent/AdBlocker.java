package com.nlevidev.webviewintent;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Domain-based ad/tracker blocker.
 * <p>
 * Android WebView cannot run browser extensions such as uBlock Origin, so this uses a
 * hosts-format blocklist (the same kind of list uBlock Origin ships with). The list is
 * downloaded once, stored in app-internal storage, and matched against request hosts
 * including their parent domains.
 */
public class AdBlocker {

    /** StevenBlack unified hosts (adware + malware). Hosts-file format. */
    private static final String BLOCKLIST_URL =
            "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts";
    private static final String BLOCKLIST_FILE = "blocklist_hosts.txt";

    public interface Callback {
        /** Called on the main thread. count < 0 means failure. */
        void onResult(int count);
    }

    private final File file;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private volatile Set<String> domains = Collections.emptySet();

    public AdBlocker(Context context) {
        file = new File(context.getFilesDir(), BLOCKLIST_FILE);
    }

    public boolean hasList() {
        return file.isFile() && file.length() > 0;
    }

    /** Load the stored list from disk in the background. */
    public void load(Callback callback) {
        executor.execute(() -> {
            int count = -1;
            if (hasList()) {
                try (InputStream in = new FileInputStream(file)) {
                    domains = parse(in);
                    count = domains.size();
                } catch (IOException ignored) {}
            }
            post(callback, count);
        });
    }

    /** Download a fresh list, store it, then load it. */
    public void download(Callback callback) {
        executor.execute(() -> {
            int count = -1;
            File tmp = new File(file.getPath() + ".tmp");
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(BLOCKLIST_URL).openConnection();
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) {
                    throw new IOException("HTTP " + conn.getResponseCode());
                }
                try (InputStream in = conn.getInputStream();
                     OutputStream out = new FileOutputStream(tmp)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                Set<String> parsed;
                try (InputStream in = new FileInputStream(tmp)) {
                    parsed = parse(in);
                }
                if (parsed.isEmpty()) throw new IOException("empty list");
                if (!tmp.renameTo(file)) throw new IOException("rename failed");
                domains = parsed;
                count = parsed.size();
            } catch (IOException ignored) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            } finally {
                if (conn != null) conn.disconnect();
            }
            post(callback, count);
        });
    }

    /** Thread-safe; called from WebView's request thread. */
    public boolean isBlocked(String host) {
        if (host == null) return false;
        Set<String> set = domains;
        if (set.isEmpty()) return false;
        host = host.toLowerCase(Locale.ROOT);
        // Check host and each parent domain: a.b.ads.com -> b.ads.com -> ads.com
        while (true) {
            if (set.contains(host)) return true;
            int dot = host.indexOf('.');
            if (dot < 0 || dot == host.length() - 1) return false;
            host = host.substring(dot + 1);
            if (host.indexOf('.') < 0) return false; // don't match bare TLDs
        }
    }

    private static Set<String> parse(InputStream in) throws IOException {
        Set<String> set = new HashSet<>();
        BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String line;
        while ((line = reader.readLine()) != null) {
            int hash = line.indexOf('#');
            if (hash >= 0) line = line.substring(0, hash);
            line = line.trim();
            if (line.isEmpty()) continue;
            String[] parts = line.split("\\s+");
            // "0.0.0.0 domain" or bare "domain"
            String domain = parts.length >= 2 ? parts[1] : parts[0];
            domain = domain.toLowerCase(Locale.ROOT);
            if (domain.equals("localhost") || domain.equals("0.0.0.0")
                    || domain.equals("local") || domain.startsWith("localhost.")
                    || domain.equals("broadcasthost") || domain.indexOf('.') < 0) {
                continue;
            }
            set.add(domain);
        }
        return Collections.unmodifiableSet(set);
    }

    private void post(Callback callback, int count) {
        if (callback != null) mainHandler.post(() -> callback.onResult(count));
    }
}
