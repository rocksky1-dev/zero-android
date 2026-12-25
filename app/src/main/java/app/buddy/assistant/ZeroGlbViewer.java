package app.buddy.assistant;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.Uri;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Shared offline WebGL 3D viewer loader for .glb, .gltf, and .obj files.
 * Streams the HTML asset and local model file directly via shouldInterceptRequest
 * so models of any size load instantly with zero CDN calls and zero base64 IPC limits.
 */
final class ZeroGlbViewer {

    private static final String HOST = "zero-glb.local";
    private static final String BASE_URL = "https://" + HOST;

    private ZeroGlbViewer() {
    }

    static boolean isSupported3d(String name) {
        if (name == null) return false;
        String low = name.toLowerCase(Locale.ROOT);
        return low.endsWith(".glb") || low.endsWith(".gltf") || low.endsWith(".obj");
    }

    static String extOf(File f) {
        if (f == null) return "glb";
        String n = f.getName().toLowerCase(Locale.ROOT);
        if (n.endsWith(".obj")) return "obj";
        if (n.endsWith(".gltf")) return "gltf";
        return "glb";
    }

    @SuppressLint("SetJavaScriptEnabled")
    static void loadModel(Context c, WebView web, final File modelFile) {
        if (web == null || modelFile == null || !modelFile.isFile()) return;
        final String ext = extOf(modelFile);
        final String mime = "obj".equals(ext) ? "text/plain"
                : ("gltf".equals(ext) ? "application/json" : "model/gltf-binary");
        final String modelPath = "/model." + ext;

        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setAllowContentAccess(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setCacheMode(WebSettings.LOAD_NO_CACHE);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri == null || !HOST.equalsIgnoreCase(uri.getHost())) {
                    return super.shouldInterceptRequest(view, request);
                }
                String path = uri.getPath();
                Map<String, String> headers = new HashMap<>();
                headers.put("Access-Control-Allow-Origin", "*");
                headers.put("Cache-Control", "no-store");

                if ("/viewer.html".equals(path) || "/".equals(path)) {
                    try {
                        InputStream is = c.getAssets().open("zero_glb_viewer.html");
                        return new WebResourceResponse("text/html", "utf-8", 200, "OK", headers, is);
                    } catch (Throwable e) {
                        byte[] msg = ("Viewer asset missing: " + e.getMessage()).getBytes(StandardCharsets.UTF_8);
                        return new WebResourceResponse("text/plain", "utf-8", 500, "Error", headers, new ByteArrayInputStream(msg));
                    }
                }
                if (modelPath.equals(path) || "/model.glb".equals(path)) {
                    try {
                        FileInputStream fis = new FileInputStream(modelFile);
                        return new WebResourceResponse(mime, "obj".equals(ext) || "gltf".equals(ext) ? "utf-8" : null, 200, "OK", headers, fis);
                    } catch (Throwable e) {
                        byte[] msg = ("Model read error: " + e.getMessage()).getBytes(StandardCharsets.UTF_8);
                        return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", headers, new ByteArrayInputStream(msg));
                    }
                }
                return super.shouldInterceptRequest(view, request);
            }
        });

        String url = BASE_URL + "/viewer.html?model=" + Uri.encode(modelPath) + "&ext=" + ext + "&t=" + modelFile.lastModified();
        web.loadUrl(url);
    }
}
