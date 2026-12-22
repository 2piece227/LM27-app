package party.lm27.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** 계정 세이브 서버(lm27.party/api/save)와 주고받기. 안드로이드 클래스를 쓰지 않아 일반 JUnit으로 시험할 수 있다 */
class SaveHttp {

    static final String BASE = "https://lm27.party/api/save";

    static class Reply {
        int status;
        byte[] body;
    }

    static Reply send(String base, String method, String path, String token, String meta, byte[] body) throws IOException {
        if (!method.matches("GET|PUT|DELETE")) throw new IOException("잘못된 요청");
        if (!path.matches("(\\?ns=[a-z]+|/[a-z]+/[\\w.-]+)")) throw new IOException("잘못된 주소");
        HttpURLConnection c = (HttpURLConnection) new URL(base + path).openConnection();
        try {
            c.setInstanceFollowRedirects(false); // 로그인 토큰이 다른 주소로 가지 않게
            c.setConnectTimeout(15000);
            c.setReadTimeout(60000);
            c.setRequestMethod(method);
            c.setRequestProperty("Authorization", "Bearer " + token);
            c.setRequestProperty("User-Agent", "lm27-app");
            if (body != null) {
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(body.length);
                c.setRequestProperty("Content-Type", "application/octet-stream");
                if (meta != null) c.setRequestProperty("X-Save-Meta", meta);
                try (OutputStream o = c.getOutputStream()) {
                    o.write(body);
                }
            }
            Reply r = new Reply();
            r.status = c.getResponseCode();
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            try (InputStream in = r.status < 400 ? c.getInputStream() : c.getErrorStream()) {
                byte[] buf = new byte[16384];
                for (int n; in != null && (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            }
            r.body = b.toByteArray();
            return r;
        } finally {
            c.disconnect();
        }
    }
}
