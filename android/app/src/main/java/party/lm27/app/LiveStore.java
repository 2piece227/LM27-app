package party.lm27.app;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * 게임 자동 업데이트의 저장소. APK에 든 게임(base)은 그대로 두고, 게임 레포에서 바뀐 파일만 받아 그 위에 덮어 보여 준다.
 *   blobs/<git blob sha>  받은 파일 (내용이 같으면 한 번만 받음)
 *   state.json            지금 쓰는 버전(active) · 다음에 켤 버전(pending) · 되돌아갈 버전(previous)
 * 안드로이드 클래스를 쓰지 않아 일반 JUnit으로 시험할 수 있다.
 */
class LiveStore {

    /** 주소를 열어 내용을 돌려준다. 200이 아니면 IOException */
    interface Http {
        InputStream open(String url, String accept) throws IOException;
    }

    interface Progress {
        void on(long done, long total);
    }

    static class Plan {
        String commit;
        /** APK에 든 것과 다른 파일: 경로 → blob sha */
        final Map<String, String> files = new LinkedHashMap<>();
        /** 아직 받지 않은 blob sha → 경로 */
        final Map<String, String> need = new LinkedHashMap<>();
        long bytes;
    }

    static final long FIRST_MS = 1797904200000L; // 첫 자동 확인: 2026-12-22 10:50 (한국 시간)
    static final long INTERVAL_MS = 30L * 60 * 1000; // 그 뒤 자동 확인 주기: 30분 (10:50 · 11:20 · 11:50 …)
    static final int MAX_TRIES = 3; // 새 버전이 이만큼 연달아 켜지지 못하면 되돌린다
    static final String INDEX = "index.html";

    private final File blobs;
    private final File stateFile;
    private final JSONObject base;
    private final String page; // 게임 레포에서 첫 화면으로 쓰는 파일. 앱 안에서는 늘 index.html이 된다 (제작용은 next.html)
    private final Http http;
    private JSONObject state;
    private volatile Map<String, String> active = new HashMap<>();

    LiveStore(File dir, JSONObject base, String appVersion, Http http) throws IOException {
        this.base = base;
        this.page = base.optString("page", INDEX);
        this.http = http;
        this.blobs = new File(dir, "blobs");
        this.stateFile = new File(dir, "state.json");
        if (!blobs.isDirectory() && !blobs.mkdirs()) throw new IOException("폴더를 만들지 못함: " + blobs);
        JSONObject s = null;
        try (InputStream in = new FileInputStream(stateFile)) {
            s = new JSONObject(text(in));
        } catch (IOException | JSONException e) {
            // 처음 켰거나 파일이 깨짐 → APK에 든 게임으로 시작
        }
        // APK가 바뀌면 받아 둔 것을 버리고 새 APK에 든 게임으로 시작한다
        String id = appVersion + "@" + base.optString("commit");
        if (s == null || !id.equals(s.optString("base"))) {
            s = new JSONObject();
            put(s, "base", id);
            state = s;
            save();
        }
        state = s;
        loadActive();
    }

    // ---------- 켤 때 ----------

    /** 화면을 띄우기 직전에 부른다: 받아 둔 새 버전으로 바꾸고, 계속 켜지지 않는 버전은 되돌린다 */
    synchronized void boot() throws IOException {
        JSONObject p = state.optJSONObject("pending");
        if (p != null) {
            // 아직 확인되지 않은 버전은 되돌아갈 곳으로 쓰지 않는다
            if (state.optInt("tries") == 0) put(state, "previous", state.optJSONObject("active"));
            put(state, "active", p);
            state.remove("pending");
            put(state, "tries", 1);
        } else if (state.optInt("tries") >= MAX_TRIES) {
            rollback();
        } else if (state.optInt("tries") > 0) {
            put(state, "tries", state.optInt("tries") + 1);
        }
        save();
        loadActive();
    }

    /** 게임이 정상으로 켜졌다 */
    synchronized void ready() throws IOException {
        if (state.optInt("tries") > 0) {
            state.remove("tries");
            state.remove("previous");
            save();
        }
        gc();
    }

    /** 게임이 켜지지 않았다. 되돌렸으면 true (확인이 끝난 버전이면 아무것도 하지 않음) */
    synchronized boolean failed() throws IOException {
        if (state.optInt("tries") == 0) return false;
        rollback();
        save();
        loadActive();
        return true;
    }

    private void rollback() {
        JSONObject a = state.optJSONObject("active");
        if (a != null) put(state, "bad", a.optString("commit")); // 같은 버전을 다시 받지 않는다
        put(state, "active", state.optJSONObject("previous"));
        state.remove("previous");
        state.remove("tries");
    }

    /** 받아 둔 파일이 있으면 돌려주고, 없으면 null (APK에 든 파일을 쓴다) */
    File lookup(String path) {
        if (path == null) return null;
        if (path.startsWith("/")) path = path.substring(1);
        String sha = active.get(path);
        return sha == null ? null : blob(path, sha);
    }

    // ---------- 확인 · 내려받기 ----------

    /** 마지막 확인 뒤로 확인 시각(FIRST_MS + 30분 × n)이 지났는가. 꺼져 있던 동안 지난 것은 한 번으로 친다 */
    synchronized boolean due(long now) {
        if (now < FIRST_MS) return false;
        long last = state.optLong("lastCheck", 0);
        return now < last || last < now - (now - FIRST_MS) % INTERVAL_MS;
    }

    synchronized void checked(long now) throws IOException {
        put(state, "lastCheck", now);
        save();
    }

    String commit() {
        JSONObject a = state.optJSONObject("active");
        return a != null ? a.optString("commit") : base.optString("commit");
    }

    boolean hasPending() {
        return state.optJSONObject("pending") != null;
    }

    /** 새 버전이 있으면 받을 목록을, 없으면 null */
    Plan check() throws IOException {
        String api = "https://api.github.com/repos/" + base.optString("repo");
        String commit;
        try (InputStream in = http.open(api + "/commits/" + enc(base.optString("branch")), "application/vnd.github.sha")) {
            commit = text(in).trim();
        }
        if (!commit.matches("[0-9a-f]{40}")) throw new IOException("커밋 번호를 읽지 못함");
        JSONObject p = state.optJSONObject("pending");
        if (commit.equals(p != null ? p.optString("commit") : commit()) || commit.equals(state.optString("bad"))) return null;

        Plan plan = new Plan();
        plan.commit = commit;
        try (InputStream in = http.open(api + "/git/trees/" + commit + "?recursive=1", "application/vnd.github+json")) {
            JSONObject t = new JSONObject(text(in));
            if (t.optBoolean("truncated")) throw new IOException("파일 목록이 너무 큼");
            JSONObject baseFiles = base.getJSONObject("files");
            JSONArray tree = t.getJSONArray("tree");
            boolean index = false;
            for (int i = 0; i < tree.length(); i++) {
                JSONObject f = tree.getJSONObject(i);
                String path = f.getString("path"), sha = f.getString("sha");
                if (!"blob".equals(f.optString("type")) || skip(path)) continue;
                if (!sha.matches("[0-9a-f]{40}")) throw new IOException("파일 목록이 이상함");
                if (!page.equals(INDEX)) {
                    if (path.equals(INDEX)) continue;
                    if (path.equals(page)) path = INDEX;
                }
                if (path.equals(INDEX)) index = true;
                if (sha.equals(baseFiles.optString(path))) continue;
                plan.files.put(path, sha);
                String key = blob(path, sha).getName();
                if (!blob(path, sha).isFile() && !plan.need.containsKey(key)) {
                    plan.need.put(key, path);
                    plan.bytes += f.optLong("size");
                }
            }
            if (!index) throw new IOException("게임 레포에 " + page + "이 없음");
        } catch (JSONException e) {
            throw new IOException("파일 목록을 읽지 못함", e);
        }
        return plan;
    }

    /** 모두 받아 검사까지 끝나야 다음에 켤 버전으로 정한다. 도중에 끊기면 받은 것은 남아 다음에 이어 받는다 */
    void download(final Plan plan, final Progress progress) throws IOException {
        final AtomicLong done = new AtomicLong();
        ExecutorService pool = Executors.newFixedThreadPool(6);
        try {
            List<Future<?>> jobs = new ArrayList<>();
            for (final String path : plan.need.values()) {
                jobs.add(pool.submit(() -> {
                    fetch(plan.commit, path, plan.files.get(path), n -> progress.on(done.addAndGet(n), plan.bytes));
                    return null;
                }));
            }
            for (Future<?> j : jobs) j.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("중단됨", e);
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IOException("내려받지 못함: " + e.getCause().getMessage(), e.getCause());
        } finally {
            pool.shutdownNow();
        }
        synchronized (this) {
            JSONObject v = new JSONObject();
            put(v, "commit", plan.commit);
            put(v, "files", new JSONObject(plan.files));
            put(state, "pending", v);
            save();
        }
    }

    private interface Count {
        void add(long n);
    }

    private void fetch(String commit, String path, String sha, Count count) throws IOException {
        String url = "https://raw.githubusercontent.com/" + base.optString("repo") + "/" + commit + "/" + encPath(path.equals(INDEX) ? page : path);
        IOException last = null;
        for (int i = 0; i < 3; i++) {
            if (Thread.currentThread().isInterrupted()) throw new IOException("중단됨");
            File raw = File.createTempFile("part", ".tmp", blobs);
            try {
                try (InputStream in = http.open(url, "*/*"); OutputStream out = new FileOutputStream(raw)) {
                    copy(in, out);
                }
                if (!sha.equals(gitSha(raw))) throw new IOException("파일이 깨짐: " + path);
                long size = raw.length();
                if (path.equals(INDEX)) {
                    String html;
                    try (InputStream in = new FileInputStream(raw)) {
                        html = text(in);
                    }
                    write(raw, patchIndex(html));
                }
                if (!raw.renameTo(blob(path, sha))) throw new IOException("저장하지 못함: " + path);
                count.add(size);
                return;
            } catch (IOException e) {
                last = e;
            } finally {
                raw.delete();
            }
        }
        throw last;
    }

    /** prepare.sh와 같은 규칙으로 앱 스크립트를 끼운다 (둘을 함께 고칠 것) */
    static String patchIndex(String s) throws IOException {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<script src=\"js/beta\\.js[^\"]*\"></script>").matcher(s);
        if (!m.find()) {
            m = java.util.regex.Pattern.compile("<head[^>]*>", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(s);
            if (!m.find()) throw new IOException("index.html에 <head>가 없음");
        }
        s = s.substring(0, m.end()) + "\n<script src=\"js/lm27app-guard.js\"></script>" + s.substring(m.end());
        int i = s.lastIndexOf("</body>");
        if (i < 0) throw new IOException("index.html에 </body>가 없음");
        return s.substring(0, i) + "<script src=\"js/lm27app-live.js\"></script>\n<script src=\"js/lm27app.js\"></script>\n" + s.substring(i);
    }

    // ---------- 도구 ----------

    /** APK에 넣지 않는 파일은 받지도 않는다 (목록은 prepare.sh가 lm27-base.json에 적어 둔다) */
    private boolean skip(String path) {
        if (path.endsWith(".md") || path.startsWith("js/lm27app")) return true;
        for (String seg : path.split("/")) if (seg.startsWith(".")) return true;
        JSONArray ex = base.optJSONArray("exclude");
        String top = path.split("/")[0];
        for (int i = 0; ex != null && i < ex.length(); i++) if (top.equals(ex.optString(i))) return true;
        return false;
    }

    private File blob(String path, String sha) {
        return new File(blobs, path.equals(INDEX) ? sha + "-index" : sha); // index.html은 앱 스크립트를 끼운 것이라 이름을 나눈다
    }

    private void loadActive() {
        Map<String, String> m = new HashMap<>();
        JSONObject a = state.optJSONObject("active");
        JSONObject f = a == null ? null : a.optJSONObject("files");
        if (f != null) {
            for (Iterator<String> it = f.keys(); it.hasNext(); ) {
                String k = it.next();
                m.put(k, f.optString(k));
            }
        }
        active = m;
    }

    private void gc() {
        if (hasPending()) return;
        Set<String> keep = new HashSet<>();
        for (Map.Entry<String, String> e : active.entrySet()) keep.add(blob(e.getKey(), e.getValue()).getName());
        File[] all = blobs.listFiles();
        if (all != null) for (File f : all) if (!keep.contains(f.getName())) f.delete();
    }

    private void save() throws IOException {
        File tmp = new File(stateFile.getPath() + ".tmp");
        write(tmp, state.toString());
        if (!tmp.renameTo(stateFile)) throw new IOException("상태를 저장하지 못함");
    }

    private static void put(JSONObject o, String k, Object v) {
        try {
            o.put(k, v); // v가 null이면 지운다
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void write(File f, String s) throws IOException {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(s.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[65536];
        for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
    }

    static String text(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        copy(in, o);
        return new String(o.toByteArray(), StandardCharsets.UTF_8);
    }

    static String gitSha(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest d = MessageDigest.getInstance("SHA-1");
            d.update(("blob " + f.length() + "\0").getBytes(StandardCharsets.UTF_8));
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) d.update(b, 0, n);
            StringBuilder s = new StringBuilder();
            for (byte x : d.digest()) s.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
            return s.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    private static String enc(String s) throws IOException {
        return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
    }

    static String encPath(String p) throws IOException {
        return enc(p).replace("%2F", "/");
    }
}
