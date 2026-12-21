package org.kde.necessitas.mucephi.android_xcas;

import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class UpdateChecker {

    private static final String REPO = "hendr15k/android_xcaspad";
    private static final String API_URL = "https://api.github.com/repos/" + REPO + "/releases/latest";

    public interface UpdateCallback {
        void onUpdateAvailable(String versionName, String releaseNotes, String apkUrl);
        void onNoUpdate();
        void onError(String message);
    }

    public static void checkForUpdate(final Context context, final String currentVersion, final UpdateCallback callback) {
        final Context appContext = context.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection conn = null;
                BufferedReader reader = null;
                try {
                    conn = (HttpURLConnection) new URL(API_URL).openConnection();
                    conn.setRequestMethod("GET");
                    conn.setRequestProperty("Accept", "application/vnd.github.v3+json");
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(10000);

                    int code = conn.getResponseCode();
                    if (code != 200) {
                        postError(callback, "GitHub API returned " + code);
                        return;
                    }

                    reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        sb.append(line);
                    }

                    JSONObject json = new JSONObject(sb.toString());
                    String tagName = json.getString("tag_name");
                    String body = json.optString("body", "");

                    String remoteVersion = tagName.startsWith("v") ? tagName.substring(1) : tagName;
                    String localVersion = currentVersion.startsWith("v") ? currentVersion.substring(1) : currentVersion;

                    if (compareVersions(remoteVersion, localVersion) > 0) {
                        String apkUrl = findApkUrl(json);
                        if (apkUrl != null) {
                            final String finalRemote = tagName;
                            final String finalBody = body;
                            final String finalApk = apkUrl;
                            postUpdate(callback, finalRemote, finalBody, finalApk);
                        } else {
                            postError(callback, "No APK found in release");
                        }
                    } else {
                        postNoUpdate(callback);
                    }

                } catch (Exception e) {
                    postError(callback, e.getMessage());
                } finally {
                    try {
                        if (reader != null) reader.close();
                    } catch (Exception ignored) {
                    }
                    if (conn != null) {
                        conn.disconnect();
                    }
                }
            }
        }).start();
    }

    private static String findApkUrl(JSONObject release) {
        try {
            JSONArray assets = release.getJSONArray("assets");
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                String name = asset.getString("name");
                if (name.endsWith(".apk")) {
                    return asset.getString("browser_download_url");
                }
            }
        } catch (Exception e) {
            // fall through
        }
        return null;
    }

    static int compareVersions(String v1, String v2) {
        String[] parts1 = v1.split("\\.");
        String[] parts2 = v2.split("\\.");
        int len = Math.max(parts1.length, parts2.length);
        for (int i = 0; i < len; i++) {
            String s1 = i < parts1.length ? parts1[i] : "0";
            String s2 = i < parts2.length ? parts2[i] : "0";
            // Compare leading digit runs as strings (length then lexicographic)
            // so arbitrarily large segments cannot overflow int.
            String d1 = leadingDigits(s1);
            String d2 = leadingDigits(s2);
            int segCmp = compareNumeric(d1, d2);
            if (segCmp != 0) return segCmp;
            int suffixCmp = compareSuffix(suffix(s1), suffix(s2));
            if (suffixCmp != 0) return suffixCmp;
        }
        return 0;
    }

    private static String leadingDigits(String segment) {
        int i = 0;
        while (i < segment.length() && Character.isDigit(segment.charAt(i))) {
            i++;
        }
        String digits = segment.substring(0, i);
        return digits.isEmpty() ? "0" : digits;
    }

    private static String suffix(String segment) {
        int i = 0;
        while (i < segment.length() && Character.isDigit(segment.charAt(i))) {
            i++;
        }
        return segment.substring(i);
    }

    /** Empty suffix (release) sorts AFTER any prerelease suffix.
     *  Numeric chunks compare numerically so "b10" > "b2". */
    private static int compareSuffix(String a, String b) {
        if (a.equals(b)) return 0;
        if (a.isEmpty()) return 1;
        if (b.isEmpty()) return -1;
        java.util.List<String> ca = chunks(a);
        java.util.List<String> cb = chunks(b);
        int n = Math.max(ca.size(), cb.size());
        for (int i = 0; i < n; i++) {
            if (i >= ca.size()) return -1;
            if (i >= cb.size()) return 1;
            String x = ca.get(i), y = cb.get(i);
            boolean xn = isDigits(x), yn = isDigits(y);
            if (xn && yn) {
                int c = compareNumeric(x, y);
                if (c != 0) return c;
            } else if (xn != yn) {
                return xn ? -1 : 1;
            } else {
                int c = x.compareTo(y);
                if (c != 0) return c;
            }
        }
        return 0;
    }

    private static java.util.List<String> chunks(String s) {
        java.util.List<String> out = new java.util.ArrayList<>();
        int i = 0;
        while (i < s.length()) {
            int j = i;
            boolean digit = Character.isDigit(s.charAt(j));
            while (j < s.length() && Character.isDigit(s.charAt(j)) == digit) {
                j++;
            }
            out.add(s.substring(i, j));
            i = j;
        }
        return out;
    }

    private static boolean isDigits(String s) {
        if (s.isEmpty()) return false;
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) return false;
        }
        return true;
    }

    private static int compareNumeric(String x, String y) {
        String a = x.replaceFirst("^0+(?=.)", "");
        String b = y.replaceFirst("^0+(?=.)", "");
        if (a.length() != b.length()) return a.length() < b.length() ? -1 : 1;
        return a.compareTo(b);
    }

    public static long downloadApk(Context context, String apkUrl) {
        if (apkUrl == null || !apkUrl.startsWith("https://")) {
            throw new IllegalArgumentException("Refusing non-HTTPS update URL");
        }
        DownloadManager dm = (DownloadManager) context.getSystemService(Context.DOWNLOAD_SERVICE);
        Uri uri = Uri.parse(apkUrl);
        DownloadManager.Request request = new DownloadManager.Request(uri);
        request.setTitle(context.getString(R.string.app_name));
        request.setDescription(context.getString(R.string.update_downloading));
        request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
        request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "xcaspad-update.apk");
        request.setMimeType("application/vnd.android.package-archive");
        return dm.enqueue(request);
    }

    private static final String PREF_PENDING_INSTALL = "pending_apk_install";

    /** Returns true when the installer was actually launched (the receiver can
     *  then unregister); on a missing permission the user is sent to Settings
     *  and the pending flag makes onResume retry. */
    public static boolean installApk(Context context) {
        File apk = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "xcaspad-update.apk");
        if (!apk.exists()) {
            context.getSharedPreferences(AppSpace.PREFS_XCASPAD, Context.MODE_PRIVATE)
                    .edit().remove(PREF_PENDING_INSTALL).apply();
            return false;
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !context.getPackageManager().canRequestPackageInstalls()) {
            context.getSharedPreferences(AppSpace.PREFS_XCASPAD, Context.MODE_PRIVATE)
                    .edit().putBoolean(PREF_PENDING_INSTALL, true).apply();
            Intent settings = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + context.getPackageName()));
            settings.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(settings);
            return false;
        }
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Uri uri = FileProvider.getUriForFile(context, context.getPackageName() + ".fileprovider", apk);
            intent.setDataAndType(uri, "application/vnd.android.package-archive");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            intent.setDataAndType(Uri.fromFile(apk), "application/vnd.android.package-archive");
        }

        try {
            context.startActivity(intent);
        } catch (Exception e) {
            return false; // keep pending flag for retry
        }
        context.getSharedPreferences(AppSpace.PREFS_XCASPAD, Context.MODE_PRIVATE)
                .edit().remove(PREF_PENDING_INSTALL).apply();
        return true;
    }

    /** Called from Activity.onResume: retries a pending install after the user
     *  returned from the "unknown app sources" settings screen. */
    public static void retryPendingInstall(Context context) {
        boolean pending = context.getSharedPreferences(AppSpace.PREFS_XCASPAD, Context.MODE_PRIVATE)
                .getBoolean(PREF_PENDING_INSTALL, false);
        if (!pending) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !context.getPackageManager().canRequestPackageInstalls()) {
            return;
        }
        installApk(context);
    }

    public static BroadcastReceiver installOnDownloadComplete(final Context context, final long downloadId) {
        final Context appContext = context.getApplicationContext();
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context ctx, Intent intent) {
                long id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                if (id == downloadId) {
                    if (installApk(appContext)) {
                        try {
                            appContext.unregisterReceiver(this);
                        } catch (Exception ignored) {
                        }
                    }
                }
            }
        };
        if (Build.VERSION.SDK_INT >= 33) {
            appContext.registerReceiver(receiver, new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                    Context.RECEIVER_NOT_EXPORTED);
        } else {
            appContext.registerReceiver(receiver, new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE));
        }
        return receiver;
    }

    private static void postUpdate(final UpdateCallback cb, final String ver, final String notes, final String url) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                cb.onUpdateAvailable(ver, notes, url);
            }
        });
    }

    private static void postNoUpdate(final UpdateCallback cb) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                cb.onNoUpdate();
            }
        });
    }

    private static void postError(final UpdateCallback cb, final String msg) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                cb.onError(msg);
            }
        });
    }
}
