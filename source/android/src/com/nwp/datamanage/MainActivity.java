package com.nwp.datamanage;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    private static final String HOST = "appassets.local";
    private static final String HOME = "https://" + HOST + "/index.html";
    private static final int REQ_FILE = 2001;
    private static final int REQ_PERM = 2002;

    private WebView web;
    private FrameLayout rootView;
    private WebView probeWeb;
    private boolean probeDone;
    private int probeFolderIdx;
    private boolean probeFolderTried;
    private boolean apkDownloading;
    private String foundVer, foundName;
    private boolean tapApkDone;
    private int tapDlTries;
    private final StringBuilder probeLog = new StringBuilder();

    private void plog(String t) {
        if (t == null) return;
        if (probeLog.length() > 1200) probeLog.setLength(0);
        probeLog.append("[").append(probeLog.length()).append("]").append(t).append("\n");
        final String all = probeLog.toString();
        if (web != null) {
            runOnUiThread(new Runnable() {
                public void run() {
                    try { web.evaluateJavascript("window.__onDbg&&window.__onDbg(" + org.json.JSONObject.quote(all) + ");", null); } catch (Exception e) { }
                }
            });
        }
    }
    private ValueCallback<Uri[]> fileCallback;
    private String pendingName, pendingMime, pendingB64;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        FrameLayout root = new FrameLayout(this);
        rootView = root;
        root.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setUserAgentString(s.getUserAgentString() + " NWPApp/3.6");

        final Bridge bridge = new Bridge();
        web.addJavascriptInterface(bridge, "Android");
        web.setWebViewClient(new Client());
        web.setWebChromeClient(new Chrome());

        web.setOnLongClickListener(new android.view.View.OnLongClickListener() {
            public boolean onLongClick(android.view.View v) {
                WebView.HitTestResult r = web.getHitTestResult();
                if (r != null) {
                    int t = r.getType();
                    if (t == WebView.HitTestResult.IMAGE_TYPE
                            || t == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
                        String u = r.getExtra();
                        if (u != null && u.startsWith("blob:")) {
                            web.evaluateJavascript("window.__nwpSaveImage && window.__nwpSaveImage("
                                    + org.json.JSONObject.quote(u) + ")", null);
                            return true;
                        }
                    }
                }
                return false;
            }
        });

        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState);
        } else {
            web.loadUrl(HOME);
            new android.os.Handler(getMainLooper()).postDelayed(new Runnable() {
                public void run() { }
            }, 1500);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        web.saveState(outState);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK && web.canGoBack()) {
            web.goBack();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    /* ---------------- WebViewClient ---------------- */

    private class Client extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            Uri u = request.getUrl();
            if (u != null && HOST.equalsIgnoreCase(u.getHost())) {
                return serveAsset(u.getPath());
            }
            return null;
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return handleUrl(request.getUrl());
        }

        @SuppressWarnings("deprecation")
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, String url) {
            return handleUrl(Uri.parse(url));
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
        }
    }

    private boolean handleUrl(Uri u) {
        if (u == null) return false;
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.US);
        if (HOST.equalsIgnoreCase(u.getHost())) return false;
        if (scheme.equals("http") || scheme.equals("https")) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, u));
            } catch (Exception ignored) {
            }
            return true;
        }
        if (scheme.equals("tel") || scheme.equals("mailto") || scheme.equals("sms")) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, u));
            } catch (Exception ignored) {
            }
            return true;
        }
        return true;
    }

    /* ---------------- WebChromeClient ---------------- */

    private class Chrome extends WebChromeClient {
        @Override
        public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> callback,
                                         FileChooserParams params) {
            if (fileCallback != null) fileCallback.onReceiveValue(null);
            fileCallback = callback;
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            if (params != null && params.getAcceptTypes() != null && params.getAcceptTypes().length > 0) {
                String t = params.getAcceptTypes()[0];
                if (t != null && t.length() > 0 && !t.contains(",")) i.setType(t);
            }
            if (params != null && params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            }
            try {
                startActivityForResult(Intent.createChooser(i, "选择文件"), REQ_FILE);
            } catch (Exception e) {
                fileCallback = null;
                return false;
            }
            return true;
        }

        @Override
        public boolean onConsoleMessage(ConsoleMessage cm) {
            return true;
        }

        @Override
        public boolean onJsAlert(WebView view, String url, String message,
                                 final android.webkit.JsResult result) {
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("提示")
                    .setMessage(message)
                    .setPositiveButton("确定", new android.content.DialogInterface.OnClickListener() {
                        public void onClick(android.content.DialogInterface d, int w) { result.confirm(); }
                    })
                    .setCancelable(false)
                    .show();
            return true;
        }

        @Override
        public boolean onJsConfirm(WebView view, String url, String message,
                                   final android.webkit.JsResult result) {
            new AlertDialog.Builder(MainActivity.this)
                    .setTitle("提示")
                    .setMessage(message)
                    .setPositiveButton("确定", new android.content.DialogInterface.OnClickListener() {
                        public void onClick(android.content.DialogInterface d, int w) { result.confirm(); }
                    })
                    .setNegativeButton("取消", new android.content.DialogInterface.OnClickListener() {
                        public void onClick(android.content.DialogInterface d, int w) { result.cancel(); }
                    })
                    .setCancelable(false)
                    .show();
            return true;
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_FILE) {
            if (fileCallback == null) return;
            Uri[] out = null;
            if (resultCode == RESULT_OK && data != null) {
                if (data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    out = new Uri[n];
                    for (int i = 0; i < n; i++) out[i] = data.getClipData().getItemAt(i).getUri();
                } else if (data.getData() != null) {
                    out = new Uri[]{data.getData()};
                }
            }
            fileCallback.onReceiveValue(out);
            fileCallback = null;
        }
    }

    /* ---------------- assets ---------------- */

    private WebResourceResponse serveAsset(String path) {
        if (path == null || path.length() == 0 || path.equals("/")) path = "/index.html";
        try {
            path = URLDecoder.decode(path, "UTF-8");
        } catch (Exception ignored) {
        }
        String asset = path.startsWith("/") ? path.substring(1) : path;
        Map<String, String> headers = new HashMap<>();
        headers.put("Access-Control-Allow-Origin", "*");
        headers.put("Cache-Control", "no-cache");
        try {
            InputStream in = openAssetOrCached(asset);
            String mime = mimeOf(asset);
            String charset = isText(mime) ? "utf-8" : null;
            return new WebResourceResponse(mime, charset, 200, "OK", headers, in);
        } catch (IOException e) {
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", headers,
                    new ByteArrayInputStream("404".getBytes()));
        }
    }

    /* 优先读取热更新缓存（files/www），没有再读打包内 assets */
    private InputStream openAssetOrCached(String asset) throws IOException {
        File f = new File(new File(getFilesDir(), "www"), asset);
        if (asset.endsWith("index.html")) {
            String av = assetPageVer(), cv = null;
            if (f.isFile() && f.length() > 0) {
                try { cv = pageVerOfFile(f); } catch (Exception e) { cv = null; }
            }
            if (av != null && (cv == null || cmpVerLocal(av, cv) > 0)) {
                try { f.delete(); } catch (Exception e) { }
                return getAssets().open(asset);
            }
            if (cv != null) {
                try { return new java.io.FileInputStream(f); } catch (Exception e) { }
            }
        } else {
            try { if (f.isFile() && f.length() > 0) return new java.io.FileInputStream(f); } catch (Exception e) { }
        }
        return getAssets().open(asset);
    }

    private String assetPageVer() {
        try {
            java.io.InputStream in = getAssets().open("index.html");
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            String txt = new String(bo.toByteArray(), "UTF-8");
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("CUR_VER\\s*=\\s*\"([0-9]+(?:\\.[0-9]+){1,2})\"").matcher(txt);
            return m.find() ? m.group(1) : null;
        } catch (Exception e) { return null; }
    }

    private String pageVerOfFile(File f) {
        try {
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            String txt = new String(bo.toByteArray(), "UTF-8");
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("CUR_VER\\s*=\\s*\"([0-9]+(?:\\.[0-9]+){1,2})\"").matcher(txt);
            return m.find() ? m.group(1) : null;
        } catch (Exception e) { return null; }
    }

    private static int cmpVerLocal(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        int n = Math.max(x.length, y.length);
        for (int i = 0; i < n; i++) {
            int p = i < x.length ? parseIntSafe(x[i]) : 0;
            int q = i < y.length ? parseIntSafe(y[i]) : 0;
            if (p != q) return p > q ? 1 : -1;
        }
        return 0;
    }

    private static int parseIntSafe(String t) {
        try { return Integer.parseInt(t.trim()); } catch (Exception e) { return 0; }
    }

    private static boolean isText(String mime) {
        return mime.startsWith("text/") || mime.contains("json") || mime.contains("javascript")
                || mime.contains("svg") || mime.contains("xml");
    }

    private static String mimeOf(String name) {
        String n = name.toLowerCase(Locale.US);
        if (n.endsWith(".html") || n.endsWith(".htm")) return "text/html";
        if (n.endsWith(".js")) return "application/javascript";
        if (n.endsWith(".css")) return "text/css";
        if (n.endsWith(".json")) return "application/json";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".svg")) return "image/svg+xml";
        if (n.endsWith(".webp")) return "image/webp";
        if (n.endsWith(".ico")) return "image/x-icon";
        if (n.endsWith(".woff2")) return "font/woff2";
        if (n.endsWith(".woff")) return "font/woff";
        if (n.endsWith(".ttf")) return "font/ttf";
        return "application/octet-stream";
    }

    /* ---------------- JS bridge ---------------- */

    public class Bridge {

        @JavascriptInterface
        public String saveFile(String name, String mime, String b64) {
            if (name == null || name.length() == 0) name = "nwp_" + stamp() + ".dat";
            if (mime == null || mime.length() == 0) mime = "application/octet-stream";
            if (b64 == null) return "ERR:empty";
            try {
                if (needLegacyStoragePermission()) {
                    pendingName = name;
                    pendingMime = mime;
                    pendingB64 = b64;
                    runOnUiThread(new Runnable() {
                        public void run() {
                            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_PERM);
                        }
                    });
                    return "PENDING";
                }
                String path = writeFile(name, mime, b64);
                final String msg = "已保存到 " + path;
                toastOnUi(msg);
                return path;
            } catch (Exception e) {
                final String msg = "保存失败：" + e.getMessage();
                toastOnUi(msg);
                return "ERR:" + e.getMessage();
            }
        }

        @JavascriptInterface
        public boolean shareFile(String name, String mime, String b64) {
            try {
                if (name == null || name.length() == 0) name = "nwp_" + stamp();
                if (mime == null || mime.length() == 0) mime = "application/octet-stream";
                if (b64 == null) return false;
                final byte[] data = Base64.decode(b64, Base64.DEFAULT);
                String safeName = name.replaceAll("[\\\\/:*?\"<>|]", "_");
                java.io.File f = ShareProvider.fileFor(MainActivity.this, safeName);
                FileOutputStream fos = new FileOutputStream(f);
                fos.write(data);
                fos.flush();
                fos.close();

                final Uri uri = Uri.parse("content://" + ShareProvider.AUTHORITY + "/"
                        + Uri.encode(safeName));
                final String m = mime;
                runOnUiThread(new Runnable() {
                    public void run() {
                        Intent send = new Intent(Intent.ACTION_SEND);
                        send.setType(m);
                        send.putExtra(Intent.EXTRA_STREAM, uri);
                        send.putExtra(Intent.EXTRA_SUBJECT, "机台实作明细台账");
                        send.putExtra(Intent.EXTRA_TITLE, "机台实作明细台账");
                        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        try {
                            startActivity(Intent.createChooser(send, "转发到"));
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "没有可用的转发应用", Toast.LENGTH_LONG).show();
                        }
                    }
                });
                return true;
            } catch (Exception e) {
                toastOnUi("转发失败：" + e.getMessage());
                return false;
            }
        }

        @JavascriptInterface
        public void toast(String msg) {
            if (msg == null) return;
            toastOnUi(msg);
        }

        @JavascriptInterface
        public String appInfo() {
            return "3.6";
        }

        /* ---------- 自动更新 ---------- */
        private static final String SHARE_ID = "5CfnoyLP";
        private static final String SHARE_URL = "https://share.feijipan.com/s/5CfnoyLP";

        @JavascriptInterface
        public void checkUpdate() {
            checkHotForced();
        }

        @JavascriptInterface
        public void checkHotForced() {
            getSharedPreferences("nwp", MODE_PRIVATE).edit().putBoolean("hotForce", true).commit();
            checkHot();
        }

        /* ===== 云端数据（GitHub contents API） ===== */
        private static final String GH_TOKEN = "PUT_YOUR_GITHUB_TOKEN_HERE";
        private static final String GH_CONTENTS = "https://api.github.com/repos/a872617/nwpdata/contents/";
        private final java.util.HashMap<String, String> ghSha = new java.util.HashMap<String, String>();

        private String ghCall(String method, String url, String jsonBody) throws Exception {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(6000);
            c.setReadTimeout(15000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("Authorization", "Bearer " + GH_TOKEN);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("User-Agent", "NWPApp");
            if (jsonBody != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] b = jsonBody.getBytes("UTF-8");
                c.setFixedLengthStreamingMode(b.length);
                c.getOutputStream().write(b);
                c.getOutputStream().flush();
            }
            int code = c.getResponseCode();
            java.io.InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            if (in != null) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
            }
            String body = new String(bo.toByteArray(), "UTF-8");
            if (code < 200 || code >= 300) throw new java.io.IOException("HTTP " + code + " " + (body.length() > 80 ? body.substring(0, 80) : body));
            return body;
        }

        @JavascriptInterface
        public void cloudPut(final String id, final String json) {
            new Thread(new Runnable() {
                public void run() {
                    boolean ok = false;
                    String msg = "";
                    try {
                        String url = GH_CONTENTS + "data/" + id + ".json";
                        String sha = ghSha.get(id);
                        if (sha == null) {
                            try {
                                String g = ghCall("GET", url, null);
                                sha = new org.json.JSONObject(g).optString("sha", "");
                                if (sha.length() == 0) sha = null;
                            } catch (Exception e) { sha = null; }
                        }
                        org.json.JSONObject o = new org.json.JSONObject();
                        o.put("message", "sync " + id);
                        o.put("content", android.util.Base64.encodeToString(json.getBytes("UTF-8"), android.util.Base64.NO_WRAP));
                        if (sha != null) o.put("sha", sha);
                        String r = ghCall("PUT", url, o.toString());
                        String ns = new org.json.JSONObject(r).getJSONObject("content").optString("sha", "");
                        if (ns.length() > 0) ghSha.put(id, ns);
                        ok = true;
                    } catch (Exception e) {
                        msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                    }
                    toWeb("window.__onCloudPut&&window.__onCloudPut(" + org.json.JSONObject.quote(id) + "," + ok + "," + org.json.JSONObject.quote(msg) + ");");
                }
            }).start();
        }

        @JavascriptInterface
        public void cloudGet(final String id) {
            new Thread(new Runnable() {
                public void run() {
                    String out = "";
                    String msg = "";
                    try {
                        String url = GH_CONTENTS + "data/" + id + ".json";
                        String r = ghCall("GET", url, null);
                        org.json.JSONObject o = new org.json.JSONObject(r);
                        String sha = o.optString("sha", "");
                        if (sha.length() > 0) ghSha.put(id, sha);
                        String c = o.optString("content", "");
                        if (c.length() > 0) {
                            byte[] raw = android.util.Base64.decode(c.replace("\n", ""), android.util.Base64.DEFAULT);
                            out = new String(raw, "UTF-8");
                        }
                    } catch (Exception e) {
                        msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                    }
                    toWeb("window.__onCloudGet&&window.__onCloudGet(" + org.json.JSONObject.quote(id) + "," + org.json.JSONObject.quote(out) + "," + org.json.JSONObject.quote(msg) + ");");
                }
            }).start();
        }

        /* ===== 页面热更新：从仓库拉 index.html，静默覆盖，无需安装 ===== */
        private static final String HOT_BASE = "https://gitee.com/guigui2016/nwpapp/raw/master/";

        private String grabVer(String html) {
            if (html == null) return null;
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("CUR_VER\\s*=\\s*\"([0-9]+(?:\\.[0-9]+){1,2})\"").matcher(html);
            return m.find() ? m.group(1) : null;
        }

        private String localPageVer() {
            String av = assetPageVer();
            String cv = null;
            try {
                File f = new File(new File(getFilesDir(), "www"), "index.html");
                if (f.isFile()) cv = grabVer(new String(readAll(f), "UTF-8"));
            } catch (Exception e) { }
            if (av == null) return cv;
            if (cv == null) return av;
            return cmpVer(av, cv) >= 0 ? av : cv;
        }

        private String md5(String txt) {
            try {
                java.security.MessageDigest md = java.security.MessageDigest.getInstance("MD5");
                byte[] b = md.digest(txt.getBytes("UTF-8"));
                StringBuilder sb = new StringBuilder();
                for (byte x : b) sb.append(String.format("%02x", x));
                return sb.toString();
            } catch (Exception e) { return null; }
        }

        private byte[] readAll(File f) throws Exception {
            return readAll(new java.io.FileInputStream(f));
        }

        private byte[] readAll(java.io.InputStream in) throws Exception {
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            return bo.toByteArray();
        }

        /* 剪贴板里如果是新页面的直链，自动应用（无需粘贴） */
        public void hotFromClipboard() {
            try {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) MainActivity.this.getSystemService(CLIPBOARD_SERVICE);
                if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null
                        || cm.getPrimaryClip().getItemCount() == 0) return;
                CharSequence cs = cm.getPrimaryClip().getItemAt(0).coerceToText(MainActivity.this);
                final String t = cs == null ? "" : cs.toString().trim();
                if (!t.startsWith("http") || t.length() > 300) return;
                if (t.contains(" ")) return;
                new Thread(new Runnable() {
                    public void run() {
                        String txt = null;
                        try { txt = httpGet(t); } catch (Exception e) { txt = null; }
                        if (txt == null || txt.length() < 60000 || txt.indexOf("</html>") < 0) return;
                        String tv = grabVer(txt), lv = localPageVer();
                        if (tv == null) return;
                        if (lv == null) lv = "0";
                        if (cmpVer(tv, lv) <= 0) return;
                        getSharedPreferences("nwp", MODE_PRIVATE).edit().putString("hotUrl", t).commit();
                        writePageAndReload(norm(txt), tv);
                    }
                }).start();
            } catch (Exception e) { }
        }

        private void writePageAndReload(String html, String ver) {
            try {
                File dir = new File(getFilesDir(), "www");
                if (!dir.exists()) dir.mkdirs();
                java.io.FileOutputStream fo = new java.io.FileOutputStream(new File(dir, "index.html"));
                fo.write(html.getBytes("UTF-8"));
                fo.flush();
                fo.close();
                toWeb("window.__onHot&&window.__onHot('" + ver + "');");
            } catch (Exception e) { }
        }

        @JavascriptInterface
        public void setHotUrl(final String url) {
            getSharedPreferences("nwp", MODE_PRIVATE).edit().putString("hotUrl", url == null ? "" : url.trim()).commit();
            toWeb("window.__onHotLog&&window.__onHotLog(" + org.json.JSONObject.quote("更新地址已保存") + ");");
            if (url != null && url.trim().length() > 12) checkHot();
        }

        @JavascriptInterface
        public String getHotUrl() {
            return getSharedPreferences("nwp", MODE_PRIVATE).getString("hotUrl", "");
        }

        @JavascriptInterface
        public void checkHot() {
            new Thread(new Runnable() {
                public void run() {
                    try {
                        toWeb("window.__onHotLog&&window.__onHotLog('开始抓取…');");
                        final String[] cands = new String[] {
                                "https://raw.githubusercontent.com/a872617/nwpapp/main/index.html",
                                "https://cdn.jsdelivr.net/gh/a872617/nwpapp@main/index.html",
                                "https://gh-proxy.com/https://raw.githubusercontent.com/a872617/nwpapp/main/index.html"
                        };
                        String html = null;
                        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(cands.length);
                        java.util.concurrent.CompletionService<Object[]> cs =
                                new java.util.concurrent.ExecutorCompletionService<Object[]>(pool);
                        for (int i = 0; i < cands.length; i++) {
                            final String cu = cands[i];
                            final int idx = i;
                            cs.submit(new java.util.concurrent.Callable<Object[]>() {
                                public Object[] call() {
                                    Object[] r = new Object[4];
                                    long t0 = System.currentTimeMillis();
                                    r[0] = idx;
                                    try { r[1] = fetchPlain(cu, idx == 0 && !getSharedPreferences("nwp", MODE_PRIVATE).getBoolean("hotForce", false)); }
                                    catch (Exception e) { r[1] = null; r[3] = e.getClass().getSimpleName(); }
                                    r[2] = System.currentTimeMillis() - t0;
                                    return r;
                                }
                            });
                        }
                        int hits = 0;
                        boolean noChange = false;
                        boolean upToDate = false;
                        for (int i = 0; i < cands.length && html == null; i++) {
                            Object[] r = null;
                            try { r = cs.poll(13, java.util.concurrent.TimeUnit.SECONDS).get(); } catch (Exception e) { r = null; }
                            if (r == null) break;
                            hits++;
                            String v = (String) r[1];
                            String host = hostOf(cands[(Integer) r[0]]);
                            boolean notmod = "NOTMOD".equals(v);
                            String line = "#" + hits + " " + host + (notmod ? " 304 无变化" : (v == null ? " 失败 " + (r[3] == null ? "" : r[3]) : " len=" + v.length()))
                                    + " " + r[2] + "ms";
                            toWeb("window.__onHotLog&&window.__onHotLog(" + org.json.JSONObject.quote(line) + ");");
                            if (notmod) { noChange = true; break; }
                            if (v != null && v.length() > 60000 && v.indexOf("</html>") > 0 && v.indexOf("CUR_VER") > 0) {
                                String tv = grabVer(v), lv = localPageVer();
                                if (lv == null) lv = "0";
                                if (tv != null && cmpVer(tv, lv) <= 0) {
                                    toWeb("window.__onHotLog&&window.__onHotLog(" + org.json.JSONObject.quote("该通道版本 " + tv + " 不比本地高，继续等其它通道") + ");");
                                    upToDate = true;
                                } else html = norm(v);
                            }
                        }
                        try { pool.shutdownNow(); } catch (Exception e) { }
                        if ((noChange || upToDate) && html == null) {
                            toWeb("window.__onHotNone&&window.__onHotNone('" + localPageVer() + "');");
                            return;
                        }
                        if (html == null) {
                            toWeb("window.__onHotFail&&window.__onHotFail(" + hits + ");");
                            return;
                        }

                        String rv = grabVer(html);
                        if (rv == null) rv = "3.6";
                        String cur = localPageVer();
                        if (cur == null) cur = "3.6";
                        String hNew = md5(norm(html));
                        String hOld = null;
                        File dir0 = new File(getFilesDir(), "www");
                        File curFile = new File(dir0, "index.html");
                        if (curFile.isFile()) hOld = md5(norm(new String(readAll(curFile), "UTF-8")));
                        else {
                            java.io.InputStream in0 = getAssets().open("index.html");
                            hOld = md5(norm(new String(readAll(in0), "UTF-8")));
                            in0.close();
                        }
                        if (hNew != null && hNew.equals(hOld)) {
                            toWeb("window.__onHotNone&&window.__onHotNone('" + cur + "');");
                            return;
                        }
                        File dir = new File(getFilesDir(), "www");
                        if (!dir.exists()) dir.mkdirs();
                        File out = new File(dir, "index.html");
                        java.io.FileOutputStream fo = new java.io.FileOutputStream(out);
                        fo.write(html.getBytes("UTF-8"));
                        fo.flush();
                        fo.close();
                        try {
                            String bjs = httpGet(HOT_BASE + "bridge.js");
                            if (bjs != null && bjs.length() > 200) {
                                java.io.FileOutputStream f2 = new java.io.FileOutputStream(new File(dir, "bridge.js"));
                                f2.write(bjs.getBytes("UTF-8"));
                                f2.flush();
                                f2.close();
                            }
                        } catch (Exception e) { }
                        toWeb("window.__onHot&&window.__onHot('" + rv + "');");
                    } catch (Exception e) { }
                }
            }).start();
        }

        /* ===== Gitee Release（主更新源） ===== */
        private static final String GT_BASE = "https://gitee.com/api/v5/repos/guigui2016/nwpapp";
        private static final String GT_DL = "https://gitee.com/guigui2016/nwpapp/releases/download/";

        /* 返回 {版本, 文件名, 下载地址}；没有可用发行版返回 null */
        private String[] giteeLatest() {
            try {
                String res = httpGet(GT_BASE + "/releases/latest");
                if (res == null || res.trim().length() == 0) return null;
                org.json.JSONObject o = new org.json.JSONObject(res);
                String tag = o.optString("tag_name", "").trim();
                if (tag.length() == 0) tag = o.optString("name", "").trim();
                String ver = tag.replaceAll("^[vV]", "").trim();
                String url = null, name = null;
                org.json.JSONArray assets = o.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        org.json.JSONObject a = assets.optJSONObject(i);
                        if (a == null) continue;
                        String an = a.optString("name", "");
                        if (!an.toLowerCase().endsWith(".apk")) continue;
                        String u = a.optString("browser_download_url", "");
                        if (u.length() == 0) u = GT_DL + tag + "/" + an;
                        url = u;
                        name = an;
                        break;
                    }
                }
                if (name != null && (ver.length() == 0 || !ver.matches("\\d+(\\.\\d+){1,2}"))) {
                    java.util.regex.Matcher m = java.util.regex.Pattern
                            .compile("(\\d+(?:\\.\\d+){1,2})").matcher(name);
                    if (m.find()) ver = m.group(1);
                }
                if (url == null || ver == null || ver.length() == 0) return giteeRepoFile();
                return new String[]{ver, name, url};
            } catch (Exception e) {
                return null;
            }
        }

        /* 兜底：仓库根目录直接放 APK（按文件名版本号取最高） */
        private String[] giteeRepoFile() {
            try {
                String res = httpGet(GT_BASE + "/contents/");
                if (res == null) return null;
                org.json.JSONArray arr = new org.json.JSONArray(res);
                java.util.regex.Pattern p = java.util.regex.Pattern.compile("(\\d+(?:\\.\\d+){1,2})\\.apk",
                        java.util.regex.Pattern.CASE_INSENSITIVE);
                String best = null, bestName = null, bestUrl = null;
                for (int i = 0; i < arr.length(); i++) {
                    org.json.JSONObject f = arr.optJSONObject(i);
                    if (f == null) continue;
                    String n = f.optString("name", "");
                    java.util.regex.Matcher m = p.matcher(n);
                    if (!m.find()) continue;
                    String v = m.group(1);
                    if (best == null || cmpVer(v, best) > 0) {
                        best = v;
                        bestName = n;
                        String u = f.optString("download_url", "");
                        if (u.length() == 0) {
                            u = "https://gitee.com/guigui2016/nwpapp/raw/master/"
                                    + java.net.URLEncoder.encode(n, "UTF-8").replace("+", "%20");
                        }
                        bestUrl = u;
                    }
                }
                return best == null ? null : new String[]{best, bestName, bestUrl};
            } catch (Exception e) {
                return null;
            }
        }

        private String fetchPlain(String url, boolean conditional) throws Exception {
            java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setConnectTimeout(4000);
            c.setReadTimeout(6000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36");
            c.setRequestProperty("Accept", "*/*");
            if (conditional) {
                String et = getSharedPreferences("nwp", MODE_PRIVATE).getString("hotEtag", "");
                if (et.length() > 4) c.setRequestProperty("If-None-Match", et);
            }
            int code = c.getResponseCode();
            if (code == 304) return "NOTMOD";
            if (code < 200 || code >= 300) throw new java.io.IOException("HTTP " + code);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            java.io.InputStream in = c.getInputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            in.close();
            try {
                String ne = c.getHeaderField("ETag");
                if (ne != null && ne.length() > 4)
                    getSharedPreferences("nwp", MODE_PRIVATE).edit().putString("hotEtag", ne).commit();
            } catch (Exception e) { }
            return new String(bo.toByteArray(), "UTF-8");
        }

        private String hostOf(String u) {
            try {
                String h = new java.net.URL(u).getHost();
                if (h.startsWith("raw.githubusercontent")) return "github";
                if (h.contains("jsdelivr")) return "jsdelivr";
                if (h.contains("gitee")) return "gitee";
                return h.length() > 18 ? h.substring(0, 18) : h;
            } catch (Exception e) { return "?"; }
        }

        private String norm(String t) {
            if (t == null) return null;
            t = t.replace("\r\n", "\n").replace("\r", "\n");
            int e = t.length();
            while (e > 0 && Character.isWhitespace(t.charAt(e - 1))) e--;
            return t.substring(0, e) + "\n";
        }

        private String hotViaWebView(final String url) {
            final java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
            final String[] box = new String[1];
            final WebView[] holder = new WebView[1];
            runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        final WebView wv = new WebView(MainActivity.this);
                        holder[0] = wv;
                        WebSettings ws = wv.getSettings();
                        ws.setJavaScriptEnabled(true);
                        ws.setCacheMode(WebSettings.LOAD_NO_CACHE);
                        ws.setUserAgentString("Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36");
                        wv.addJavascriptInterface(new Object() {
                            @JavascriptInterface
                            public void done(String t) {
                                if (box[0] == null) box[0] = t;
                                latch.countDown();
                            }
                        }, "HOTGET");
                        wv.setWebViewClient(new WebViewClient() {
                            @Override
                            public void onPageFinished(WebView v, String u) {
                                v.evaluateJavascript(
                                        "(function(){try{HOTGET.done(document.body?document.body.innerText:'');}catch(e){HOTGET.done('');}})()", null);
                            }
                        });
                        if (rootView != null) {
                            rootView.addView(wv, new FrameLayout.LayoutParams(1, 1));
                            wv.setAlpha(0f);
                            wv.setTranslationX(-20000f);
                        }
                        wv.loadUrl(url);
                    } catch (Exception e) {
                        latch.countDown();
                    }
                }
            });
            try { latch.await(8, java.util.concurrent.TimeUnit.SECONDS); } catch (Exception e) { }
            final WebView v = holder[0];
            if (v != null) runOnUiThread(new Runnable() {
                public void run() {
                    try { if (rootView != null) rootView.removeView(v); v.destroy(); } catch (Exception e) { }
                }
            });
            return box[0];
        }

        private volatile int dbgCode = 0;
        private volatile String dbgErr = "";

        private volatile boolean dbgNotModified = false;

        private String httpGet(String url) {
            dbgCode = 0; dbgErr = ""; dbgNotModified = false;
            try {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                c.setConnectTimeout(4000);
                c.setReadTimeout(6000);
                c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36");
                c.setRequestProperty("Accept", "*/*");
                String et = getSharedPreferences("nwp", MODE_PRIVATE).getString("hotEtag", "");
                if (et.length() > 4) c.setRequestProperty("If-None-Match", et);
                c.setInstanceFollowRedirects(true);
                int code = c.getResponseCode();
                for (int hop = 0; hop < 3 && (code == 301 || code == 302 || code == 303 || code == 307); hop++) {
                    String loc = c.getHeaderField("Location");
                    if (loc == null) break;
                    c = (java.net.HttpURLConnection) new java.net.URL(loc).openConnection();
                    c.setConnectTimeout(6000);
                    c.setReadTimeout(10000);
                    c.setInstanceFollowRedirects(true);
                    c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36");
                    code = c.getResponseCode();
                }
                dbgCode = code;
                if (code == 304) { dbgNotModified = true; dbgErr = "not-modified"; return null; }
                if (code < 200 || code >= 300) { dbgErr = "HTTP " + code; return null; }
                long clen = -1;
                try { clen = Long.parseLong(c.getHeaderField("Content-Length")); } catch (Exception e) { clen = -1; }
                java.io.InputStream in = c.getInputStream();
                java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                in.close();
                try {
                    String ne = c.getHeaderField("ETag");
                    if (ne != null && ne.length() > 4)
                        getSharedPreferences("nwp", MODE_PRIVATE).edit().putString("hotEtag", ne).commit();
                } catch (Exception e) { }
                if (clen > 0 && bo.size() != clen) {
                    dbgErr = "truncated " + bo.size() + "/" + clen;
                    return null;
                }
                return new String(bo.toByteArray(), "UTF-8");
            } catch (Exception e) {
                dbgErr = e.getClass().getSimpleName() + ":" + e.getMessage();
                return null;
            }
        }

        private void finishUpdate(boolean ok, String msg, String latest, String name) {
            String res = ok
                    ? "{\"ok\":true,\"latest\":\"" + latest + "\",\"name\":" + quote(name)
                      + ",\"url\":\"" + SHARE_URL + "\",\"autoDl\":" + apkDownloading + "}"
                    : "{\"ok\":false,\"msg\":" + quote(msg) + "}";
            toWeb("window.__onUpdate&&window.__onUpdate(" + org.json.JSONObject.quote(res) + ");");
        }

        /* 用隐藏 WebView 打开分享页，读页面文字里的文件名，绕开接口签名 */
        private int probeTries;
        private String probeLastText = "";

        private void startProbe() {
            if (probeWeb != null) return;
            probeDone = false;
            probeFolderIdx = 0;
            probeFolderTried = false;
            probeTries = 0;
            probeLastText = "";
            apkDownloading = false;
            foundVer = null;
            foundName = null;
            tapApkDone = false;
            tapDlTries = 0;
            probeWeb = new WebView(MainActivity.this);
            WebSettings ps = probeWeb.getSettings();
            ps.setJavaScriptEnabled(true);
            ps.setDomStorageEnabled(true);
            ps.setCacheMode(WebSettings.LOAD_NO_CACHE);
            ps.setUseWideViewPort(true);
            ps.setLoadWithOverviewMode(true);
            ps.setSupportZoom(false);
            ps.setUserAgentString("Mozilla/5.0 (Linux; Android 10; AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36");
            probeWeb.setAlpha(0f);
            probeWeb.setClickable(false);
            probeWeb.setFocusable(false);
            if (rootView != null) {
                float d = getResources().getDisplayMetrics().density;
                rootView.addView(probeWeb, new FrameLayout.LayoutParams((int) (380 * d), (int) (760 * d)));
                probeWeb.setTranslationX(-20000f);
            }
            probeWeb.setWebViewClient(new WebViewClient() {
                @Override
                public void onPageFinished(WebView v, String url) {
                    scheduleTick(2600);
                }
            });
            probeWeb.setDownloadListener(new android.webkit.DownloadListener() {
                public void onDownloadStart(String url, String ua, String cd, String mime, long len) {
                    plog("onDownloadStart len=" + len + " mime=" + mime + " url=" + (url == null ? "null" : (url.length() > 100 ? url.substring(0, 100) : url)));
                    if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                        downloadApk(url);
                    } else {
                        plog("非 http 下载链接，忽略");
                    }
                }
            });
            probeWeb.loadUrl(SHARE_URL);
            if (rootView != null) {
                rootView.postDelayed(new Runnable() {
                    public void run() {
                        if (!probeDone) finishProbe(false, "读取超时，请检查网络后重试", null, null);
                    }
                }, 36000);
            }
        }

        private void scheduleTick(long ms) {
            if (probeWeb == null || probeDone) return;
            probeWeb.postDelayed(new Runnable() {
                public void run() { readProbeText(); }
            }, ms);
        }

        private void readProbeText() {
            if (probeDone || probeWeb == null) return;
            probeTries++;
            probeWeb.evaluateJavascript(
                    "(function(){try{return (document.body&&document.body.innerText)||''}catch(e){return ''}})()",
                    new ValueCallback<String>() {
                        public void onReceiveValue(String s) {
                            if (probeDone) return;
                            String text = "";
                            try {
                                Object o = new org.json.JSONTokener(s == null ? "" : s).nextValue();
                                if (o instanceof String) text = (String) o;
                            } catch (Exception e) { }
                            if (text != null) probeLastText = text;
                            plog("第" + probeTries + "轮 页面字数=" + (text == null ? 0 : text.length()) + " 有apk=" + (text != null && text.toLowerCase().contains(".apk")));
                            String[] found = parseApk(text);
                            if (found != null) {
                                foundVer = found[0];
                                foundName = found[1];
                                if (apkDownloading) { scheduleTick(1500); return; }
                                if (!tapApkDone) {
                                    tapApkDone = true;
                                    plog("找到文件：" + found[1] + "，开始点击该行");
                                    tapApkRow(found[1], found[1]);
                                    scheduleTick(2600);
                                    return;
                                }
                                if (tapDlTries < 4) {
                                    tapDlTries++;
                                    tapDownloadBtn();
                                    scheduleTick(2600);
                                    return;
                                }
                                finishProbe(true, null, found[0], found[1]);
                                plog("未触发下载，回退为手动更新");
                                return;
                            }
                            if (probeTries >= 20) {
                                finishProbe(false, shortText(text), null, null);
                                return;
                            }
                            if (!probeFolderTried) {
                                clickFirstFolder();
                                scheduleTick(1800);
                            } else {
                                scheduleTick(1500);
                            }
                        }
                    });
        }

        /* 每轮尝试点开第一个文件夹（只点一次），点不到也不报错，继续等 */
        private void clickFirstFolder() {
            if (probeWeb == null) return;
            String js = "(function(){try{var a=document.querySelectorAll('.row-container');"
                    + "if(!a||a.length===0)return 'none';var el=a[0];"
                    + "try{el.dispatchEvent(new TouchEvent('touchstart',{bubbles:true,cancelable:true}));}"
                    + "catch(e){}"
                    + "try{el.dispatchEvent(new MouseEvent('mousedown',{bubbles:true,cancelable:true,view:window}));}catch(e){}"
                    + "try{el.dispatchEvent(new MouseEvent('mouseup',{bubbles:true,cancelable:true,view:window}));}catch(e){}"
                    + "try{el.dispatchEvent(new MouseEvent('click',{bubbles:true,cancelable:true,view:window}));}catch(e){}"
                    + "try{el.click();}catch(e){}return 'ok';}catch(e){return 'err'}})()";
            probeWeb.evaluateJavascript(js, new ValueCallback<String>() {
                public void onReceiveValue(String r) {
                    if (r != null && r.indexOf("ok") >= 0) probeFolderTried = true;
                }
            });
        }

        /* 点一下包含 .apk 的那一行，尽量让页面自己发起下载 */
        private void tapApkRow(String name, final String disp) {
            if (probeWeb == null) return;
            String js = "(function(){try{var a=[].slice.call(document.querySelectorAll('div,span,a,li,p'));"
                    + "for(var i=0;i<a.length;i++){var t=(a[i].innerText||'').trim();"
                    + "if(t&&t.length<90&&t.toLowerCase().indexOf('.apk')>=0){"
                    + "try{a[i].click();}catch(e){}return 'ok';}}return 'none';}catch(e){return 'err'}})()";
            probeWeb.evaluateJavascript(js, new ValueCallback<String>() {
                public void onReceiveValue(String r) {
                    plog("点行结果=" + r);
                }
            });
        }

        /* 找「下载」按钮点 */
        private void tapDownloadBtn() {
            if (probeWeb == null) return;
            String js = "(function(){try{var a=[].slice.call(document.querySelectorAll('button,div,span,a'));"
                    + "for(var i=0;i<a.length;i++){var t=(a[i].innerText||'').trim();"
                    + "if(t==='下载'||t==='立即下载'||t==='下载文件'){try{a[i].click();}catch(e){}return 'ok';}}"
                    + "var d=document.querySelector('[class*=download],[class*=Download]');"
                    + "if(d){try{d.click();return 'ok';}catch(e){}}return 'none';}catch(e){return 'err'}})()";
            probeWeb.evaluateJavascript(js, new ValueCallback<String>() {
                public void onReceiveValue(String r) {
                    plog("点下载按钮结果=" + r);
                }
            });
        }

        /* 下载 APK 到应用私有目录，完成后自动拉起系统安装 */
        private void downloadApk(final String url) {
            if (apkDownloading) return;
            apkDownloading = true;
            toWeb("window.__onDl&&window.__onDl('start','');");
            toastOnUi("正在下载安装包…");
            plog("开始下载");
            new Thread(new Runnable() {
                public void run() {
                    File out = null;
                    try {
                        File dir = new File(getExternalFilesDir(null), "updates");
                        if (!dir.exists()) dir.mkdirs();
                        String ver = foundVer == null ? "new" : foundVer;
                        out = new File(dir, "实作数据管理_" + ver + ".apk");
                        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                        c.setConnectTimeout(20000);
                        c.setReadTimeout(60000);
                        c.setInstanceFollowRedirects(true);
                        c.setRequestProperty("User-Agent",
                                "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Mobile Safari/537.36");
                        c.setRequestProperty("Referer", SHARE_URL);
                        c.setRequestProperty("Accept", "*/*");
                        try {
                            String ck = android.webkit.CookieManager.getInstance().getCookie(url);
                            if (ck != null && ck.length() > 0) c.setRequestProperty("Cookie", ck);
                        } catch (Exception e) { }
                        c.connect();
                        int code = c.getResponseCode();
                        plog("HTTP " + code + " 类型=" + c.getContentType() + " 长度=" + c.getContentLength());
                        if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
                        long all = c.getContentLength();
                        java.io.InputStream in = c.getInputStream();
                        FileOutputStream fo = new FileOutputStream(out);
                        byte[] buf = new byte[16384];
                        long done = 0;
                        int n, last = 0;
                        while ((n = in.read(buf)) > 0) {
                            fo.write(buf, 0, n);
                            done += n;
                            int pc = all > 0 ? (int) (done * 100 / all) : (int) (done / 262144);
                            if (pc - last >= 5) {
                                last = pc;
                                final int p = pc;
                                final boolean hasAll = all > 0;
                                runOnUiThread(new Runnable() {
                                    public void run() {
                                        toWeb("window.__onDl&&window.__onDl('progress','" + (hasAll ? p + "%" : (p * 256 / 1024) + "KB") + "');");
                                    }
                                });
                            }
                        }
                        fo.flush();
                        fo.close();
                        in.close();
                        plog("下载字节=" + out.length());
                        if (out.length() < 100000) throw new IOException("文件不完整(" + out.length() + "字节)");
                        byte[] head = new byte[4];
                        java.io.FileInputStream fi = new java.io.FileInputStream(out);
                        fi.read(head);
                        fi.close();
                        plog("文件头=" + (char) head[0] + (char) head[1]);
                        if (head[0] != 'P' || head[1] != 'K') throw new IOException("不是有效安装包");
                        final File apk = out;
                        runOnUiThread(new Runnable() {
                            public void run() {
                                plog("下载完成，准备安装");
                                toWeb("window.__onDl&&window.__onDl('done','');");
                                installApk(apk);
                            }
                        });
                    } catch (final Exception e) {
                        apkDownloading = false;
                        if (out != null && out.exists()) out.delete();
                        runOnUiThread(new Runnable() {
                            public void run() {
                                plog("下载异常：" + e.getClass().getSimpleName() + " " + e.getMessage());
                                toWeb("window.__onDl&&window.__onDl('fail','" + (e.getMessage() == null ? "网络异常" : e.getMessage().replace("'", " ").replace("\"", " ")) + "');");
                                toastOnUi("自动下载失败：" + (e.getMessage() == null ? "网络异常" : e.getMessage()));
                            }
                        });
                    }
                }
            }).start();
        }

        private boolean isAccOn() {
            try {
                String s = android.provider.Settings.Secure.getString(getContentResolver(),
                        android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
                if (s == null) return false;
                String full = getPackageName() + "/" + AutoInstallService.class.getName();
                String shortName = getPackageName() + "/.AutoInstallService";
                return s.contains(full) || s.contains(shortName);
            } catch (Exception e) {
                return false;
            }
        }

        /* 有 root 时真正静默安装 */
        private boolean rootInstall(File apk) {
            try {
                Process p = Runtime.getRuntime().exec(new String[]{"su", "-c",
                        "pm install -r \"" + apk.getAbsolutePath() + "\""});
                java.io.BufferedReader r = new java.io.BufferedReader(
                        new java.io.InputStreamReader(p.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String l;
                while ((l = r.readLine()) != null) sb.append(l).append(' ');
                p.waitFor();
                plog("root安装：" + sb);
                if (sb.toString().toLowerCase().contains("success")) {
                    toastOnUi("已静默安装完成，重开应用生效");
                    toWeb("window.__onDl&&window.__onDl('installed','');");
                    return true;
                }
            } catch (Exception e) {
                plog("无 root 或安装失败：" + e.getMessage());
            }
            return false;
        }

        private void installApk(File apk) {
            if (rootInstall(apk)) return;
            try {
                if (android.os.Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                    toastOnUi("请允许「安装未知应用」，否则无法自动升级");
                    try {
                        Intent si = new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:" + getPackageName()));
                        si.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(si);
                    } catch (Exception e2) { }
                }
                if (!isAccOn()) {
                    boolean asked = getSharedPreferences("nwp", MODE_PRIVATE).getBoolean("accAsked", false);
                    if (!asked) {
                        getSharedPreferences("nwp", MODE_PRIVATE).edit().putBoolean("accAsked", true).commit();
                        toastOnUi("开启「实作数据管理 自动安装」后即可全自动升级");
                        try {
                            Intent ai = new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
                            ai.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(ai);
                        } catch (Exception e3) { }
                    }
                }
            } catch (Exception e) { }
            try {
                Uri uri = Uri.parse("content://com.nwp.datamanage.updates/apk/" + Uri.encode(apk.getName()));
                Intent it = new Intent(Intent.ACTION_VIEW);
                it.setDataAndType(uri, "application/vnd.android.package-archive");
                it.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(it);
                plog("已拉起系统安装界面");
                toWeb("window.__onDl&&window.__onDl('install','');");
            } catch (Exception e) {
                plog("拉起安装失败：" + e.getClass().getSimpleName() + " " + e.getMessage());
                toastOnUi("打开安装界面失败，请到 文件管理→Android/data/com.nwp.datamanage/files/updates 手动安装");
                toWeb("window.__onDl&&window.__onDl('fail','拉起安装失败 " + e.getClass().getSimpleName() + "');");
            }
        }

        private void toWeb(final String js) {
            if (web == null) return;
            runOnUiThread(new Runnable() {
                public void run() {
                    try { web.evaluateJavascript(js, null); } catch (Exception e) { }
                }
            });
        }

        /* 返回 {版本, 文件名} */
        private String[] parseApk(String text) {
            if (text == null || text.length() == 0) return null;
            java.util.regex.Pattern p1 = java.util.regex.Pattern.compile(
                    "([^\\s/\\\\]*?)(\\d+(?:\\.\\d+){1,2})\\.apk", java.util.regex.Pattern.CASE_INSENSITIVE);
            java.util.regex.Matcher m = p1.matcher(text);
            String best = null, bestName = null;
            while (m.find()) {
                String v = m.group(2);
                if (best == null || cmpVer(v, best) > 0) {
                    best = v;
                    bestName = m.group(1) + v + ".apk";
                }
            }
            return best == null ? null : new String[]{best, bestName};
        }

        private boolean hasFolder(String text) {
            return text != null && text.length() > 0 && !text.toLowerCase().contains(".apk");
        }

        private String shortText(String text) {
            if (text == null) return "网盘里没有找到 APK 文件";
            String t = text.replace('\n', ' ').replace('\r', ' ').trim();
            if (t.length() == 0) return "网盘页面未加载，请检查网络后重试";
            if (t.length() > 60) t = t.substring(0, 60);
            return "网盘里没有找到 APK 文件\n（页面内容：" + t + "）";
        }


        private void finishProbe(boolean ok, String msg, String latest, String name) {
            if (probeDone) return;
            probeDone = true;
            String res = ok
                    ? "{\"ok\":true,\"latest\":\"" + latest + "\",\"name\":" + quote(name) + ",\"url\":\"" + SHARE_URL + "\",\"autoDl\":" + apkDownloading + "}"
                    : "{\"ok\":false,\"msg\":" + quote(msg) + "}";
            final String js = "window.__onUpdate&&window.__onUpdate(" + quote(res) + ");";
            if (web != null) web.evaluateJavascript(js, null);
            final WebView v = probeWeb;
            probeWeb = null;
            if (v != null && rootView != null) {
                rootView.postDelayed(new Runnable() {
                    public void run() {
                        try {
                            if (v.getParent() != null) rootView.removeView(v);
                            v.stopLoading();
                            v.destroy();
                        } catch (Exception e) { }
                    }
                }, 300);
            }
        }

        @JavascriptInterface
        public void openUrl(final String url) {
            if (url == null || url.length() == 0) return;
            runOnUiThread(new Runnable() {
                public void run() {
                    try {
                        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                    } catch (Exception e) {
                        Toast.makeText(MainActivity.this, "没有可用的浏览器", Toast.LENGTH_LONG).show();
                    }
                }
            });
        }

        private String group(String s, String re) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile(re).matcher(s);
            return m.find() ? m.group(1) : null;
        }

        private int cmpVer(String a, String b) {
            String[] x = a.split("\\."), y = b.split("\\.");
            int n = Math.max(x.length, y.length);
            for (int i = 0; i < n; i++) {
                int u = i < x.length ? parseIntSafe(x[i]) : 0;
                int v = i < y.length ? parseIntSafe(y[i]) : 0;
                if (u != v) return u > v ? 1 : -1;
            }
            return 0;
        }

        private int parseIntSafe(String s) {
            try { return Integer.parseInt(s.trim()); } catch (Exception e) { return 0; }
        }

        private String quote(String s) {
            return org.json.JSONObject.quote(s == null ? "" : s);
        }

    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == REQ_PERM && pendingB64 != null) {
            try {
                String path = writeFile(pendingName, pendingMime, pendingB64);
                final String msg = "已保存到 " + path;
                toastOnUi(msg);
            } catch (Exception e) {
                toastOnUi("保存失败：" + e.getMessage());
            }
            pendingName = pendingMime = pendingB64 = null;
        }
    }

    private void toastOnUi(final String msg) {
        runOnUiThread(new Runnable() {
            public void run() {
                Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show();
            }
        });
    }

    private static String stamp() {
        return new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
    }

    private boolean needLegacyStoragePermission() {
        if (Build.VERSION.SDK_INT >= 29) return false;
        if (Build.VERSION.SDK_INT < 23) return false;
        return checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED;
    }

    private String writeFile(String name, String mime, String b64) throws IOException {
        byte[] data = Base64.decode(b64, Base64.DEFAULT);
        String safe = name.replaceAll("[\\\\/:*?\"<>|]", "_");
        if (Build.VERSION.SDK_INT >= 29) {
            return writeToDownloadsApi29(data, safe, mime);
        }
        return writeToDownloadsLegacy(data, safe);
    }

    private String writeToDownloadsApi29(byte[] data, String safe, String mime) throws IOException {
        {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.MediaColumns.DISPLAY_NAME, safe);
            cv.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            cv.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/NWP");
            cv.put(MediaStore.MediaColumns.IS_PENDING, 1);
            Uri item = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (item == null) throw new IOException("无法创建下载文件");
            OutputStream os = getContentResolver().openOutputStream(item);
            if (os == null) throw new IOException("无法写入下载文件");
            os.write(data);
            os.flush();
            os.close();
            cv.clear();
            cv.put(MediaStore.MediaColumns.IS_PENDING, 0);
            getContentResolver().update(item, cv, null, null);
            return "下载/NWP/" + safe;
        }
    }

    private String writeToDownloadsLegacy(byte[] data, String safe) throws IOException {
        {
            File dir = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS), "NWP");
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("无法创建目录");
            File f = new File(dir, safe);
            FileOutputStream fos = new FileOutputStream(f);
            fos.write(data);
            fos.flush();
            fos.close();
            return f.getAbsolutePath();
        }
    }
}
