package party.lm27.app;

import android.os.Bundle;
import android.util.Log;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import com.getcapacitor.Bridge;
import com.getcapacitor.BridgeActivity;
import com.getcapacitor.BridgeWebViewClient;
import com.getcapacitor.ProcessedRoute;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONObject;

public class MainActivity extends BridgeActivity {

    /** null이면 자동 업데이트 없이 APK에 든 게임만 쓴다 */
    LiveStore live;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        try (InputStream in = getAssets().open("public/lm27-base.json")) {
            JSONObject base = new JSONObject(LiveStore.text(in));
            String version = String.valueOf(getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime);
            LiveStore s = new LiveStore(new File(getFilesDir(), "live"), base, version, MainActivity::open);
            s.boot();
            live = s;
        } catch (Exception e) {
            Log.e("LM27", "자동 업데이트 준비 실패", e);
        }
        registerPlugin(LiveUpdatePlugin.class);
        // index.html은 Capacitor가 자기 스크립트를 끼워야 하므로 경로만 바꿔 준다. 나머지 파일은 아래 LiveClient가 직접 준다
        bridgeBuilder.setRouteProcessor((basePath, path) -> {
            ProcessedRoute r = new ProcessedRoute();
            File f = "/index.html".equals(path) && live != null ? live.lookup(path) : null;
            boolean own = f != null && f.isFile();
            r.setAsset(!own);
            r.setPath(own ? f.getPath() : basePath + path);
            return r;
        });
        super.onCreate(savedInstanceState);
        if (bridge != null) bridge.setWebViewClient(new LiveClient(bridge));
    }

    private static InputStream open(String url, String accept) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setRequestProperty("Accept", accept);
        c.setRequestProperty("User-Agent", "lm27-app");
        int code = c.getResponseCode();
        if (code != 200) {
            c.disconnect();
            throw new IOException("서버 응답 " + code);
        }
        return c.getInputStream();
    }

    private class LiveClient extends BridgeWebViewClient {

        private final String host;

        LiveClient(Bridge bridge) {
            super(bridge);
            host = bridge.getHost();
        }

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            String path = request.getUrl().getPath();
            if (live != null && host.equals(request.getUrl().getHost()) && !"/index.html".equals(path)) {
                File f = live.lookup(path);
                if (f != null && f.isFile()) {
                    try {
                        return serve(f, path, request.getRequestHeaders());
                    } catch (IOException e) {
                        Log.e("LM27", "받은 파일을 열지 못함: " + path, e);
                    }
                }
            }
            return super.shouldInterceptRequest(view, request);
        }

        private WebResourceResponse serve(File f, String path, Map<String, String> req) throws IOException {
            Map<String, String> h = new HashMap<>();
            h.put("Cache-Control", "no-cache");
            String range = req.get("Range") != null ? req.get("Range") : req.get("range");
            int code = 200;
            if (range != null && range.matches("bytes=\\d+-\\d*")) { // 음악: 건너뛰기는 WebView가 스트림에서 한다 (Capacitor와 같은 방식)
                String[] p = range.substring(6).split("-");
                long end = p.length > 1 ? Long.parseLong(p[1]) : f.length() - 1;
                h.put("Accept-Ranges", "bytes");
                h.put("Content-Range", "bytes " + p[0] + "-" + end + "/" + f.length());
                code = 206;
            }
            return new WebResourceResponse(mime(path), null, code, code == 206 ? "Partial Content" : "OK", h, new FileInputStream(f));
        }
    }

    private static String mime(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        if (p.endsWith(".js") || p.endsWith(".mjs")) return "application/javascript";
        if (p.endsWith(".css")) return "text/css";
        if (p.endsWith(".json")) return "application/json";
        if (p.endsWith(".svg")) return "image/svg+xml";
        if (p.endsWith(".webp")) return "image/webp";
        if (p.endsWith(".avif")) return "image/avif";
        if (p.endsWith(".wasm")) return "application/wasm";
        if (p.endsWith(".woff2")) return "font/woff2";
        if (p.endsWith(".mp3")) return "audio/mpeg";
        String m = URLConnection.guessContentTypeFromName(p);
        return m != null ? m : "application/octet-stream";
    }
}
