package party.lm27.app;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class LiveStoreTest {

    static final String HTML = "<html><head><script src=\"js/beta.js?v=1\"></script></head><body>%s</body></html>";
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    /** 가짜 GitHub */
    final Map<String, String> repo = new TreeMap<>();
    String head = c('a');
    int raw;
    String broken;
    JSONObject base;
    File dir;

    static String c(char x) { return new String(new char[40]).replace('\0', x); }

    String sha(String s) throws IOException {
        File f = tmp.newFile();
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(s.getBytes(StandardCharsets.UTF_8)); }
        return LiveStore.gitSha(f);
    }

    synchronized InputStream http(String url, String accept) throws IOException {
        String out;
        try {
            if (url.contains("/commits/")) out = head;
            else if (url.contains("/git/trees/" + head)) {
                JSONArray t = new JSONArray();
                for (Map.Entry<String, String> e : repo.entrySet())
                    t.put(new JSONObject().put("path", e.getKey()).put("type", "blob").put("sha", sha(e.getValue())).put("size", e.getValue().length()));
                out = new JSONObject().put("tree", t).put("truncated", false).toString();
            } else {
                raw++;
                String p = java.net.URLDecoder.decode(url.substring(url.indexOf(head) + 41), "UTF-8");
                out = p.equals(broken) ? "깨짐" : repo.get(p);
                if (out == null) throw new IOException("404 " + p);
            }
        } catch (org.json.JSONException e) { throw new IOException(e); }
        return new ByteArrayInputStream(out.getBytes(StandardCharsets.UTF_8));
    }

    @Before public void setUp() throws Exception {
        repo.put("index.html", String.format(HTML, "1"));
        repo.put("js/a.js", "a1");
        repo.put("assets/I'm Alive (한글) 100%.mp3", "m1");
        repo.put("docs/x.html", "d");
        repo.put("README.md", "r");
        repo.put(".github/w.yml", "w");
        JSONObject f = new JSONObject();
        for (String k : new String[] { "index.html", "js/a.js", "assets/I'm Alive (한글) 100%.mp3" }) f.put(k, sha(repo.get(k)));
        base = new JSONObject().put("repo", "o/r").put("branch", "main").put("commit", head).put("exclude", new JSONArray().put("docs")).put("files", f);
        dir = tmp.newFolder("live");
    }

    LiveStore open(String v) throws IOException { return new LiveStore(dir, base, v, this::http); }

    String read(LiveStore s, String p) throws IOException {
        File f = s.lookup(p);
        if (f == null) return null;
        try (InputStream in = new FileInputStream(f)) { return LiveStore.text(in); }
    }

    void update(LiveStore s) throws IOException { s.download(s.check(), (d, t) -> {}); }

    @Test public void 바뀐_것만_받고_다음에_켤_때_적용() throws Exception {
        LiveStore s = open("1"); s.boot();
        assertNull(s.check());
        head = c('b'); repo.put("js/a.js", "a2"); repo.put("js/new.js", "n"); repo.put("docs/x.html", "d2"); repo.put("README.md", "r2");
        update(s);
        assertEquals(2, raw);
        assertNull(s.lookup("/js/a.js"));
        assertNull(s.check());
        s = open("1"); s.boot();
        assertEquals("a2", read(s, "/js/a.js"));
        assertEquals("n", read(s, "/js/new.js"));
        assertNull(s.lookup("/index.html"));
        assertEquals(c('b'), s.commit());
        s.ready();
        assertEquals("a2", read(open("1"), "/js/a.js"));
        // 다시 바뀌면 새로 바뀐 것만 받는다
        head = c('c'); repo.put("assets/I'm Alive (한글) 100%.mp3", "m2"); raw = 0;
        update(s);
        assertEquals(1, raw);
        s.boot(); s.ready();
        assertEquals("m2", read(s, "/assets/I'm Alive (한글) 100%.mp3"));
        assertEquals("a2", read(s, "/js/a.js"));
    }

    @Test public void index에_앱_스크립트를_끼운다() throws Exception {
        LiveStore s = open("1"); s.boot();
        head = c('b'); repo.put("index.html", String.format(HTML, "2"));
        update(s); s.boot();
        String h = read(s, "/index.html");
        assertTrue(h, h.contains("beta.js?v=1\"></script>\n<script src=\"js/lm27app-guard.js\">"));
        assertTrue(h, h.contains("2<script src=\"js/lm27app-live.js\"></script>\n<script src=\"js/lm27app.js\"></script>\n</body>"));
        assertTrue(LiveStore.patchIndex("<head></head><body></body>").startsWith("<head>\n<script src=\"js/lm27app-guard.js\">"));
    }

    @Test public void 오류가_나면_이전_버전으로_되돌리고_다시_받지_않는다() throws Exception {
        LiveStore s = open("1"); s.boot();
        head = c('b'); repo.put("js/a.js", "a2"); update(s); s.boot(); s.ready();
        head = c('c'); repo.put("js/a.js", "bad"); update(s); s.boot();
        assertEquals("bad", read(s, "/js/a.js"));
        assertTrue(s.failed());
        assertEquals("a2", read(s, "/js/a.js"));
        assertNull(s.check());
        assertFalse(s.failed());
        head = c('d'); repo.put("js/a.js", "a3"); update(s); s.boot();
        assertEquals("a3", read(s, "/js/a.js"));
    }

    @Test public void 연달아_켜지지_못하면_APK에_든_게임으로() throws Exception {
        LiveStore s = open("1"); s.boot();
        head = c('b'); repo.put("js/a.js", "bad"); update(s);
        for (int i = 0; i < 3; i++) { s = open("1"); s.boot(); assertEquals("bad", read(s, "/js/a.js")); }
        s = open("1"); s.boot();
        assertNull(s.lookup("/js/a.js"));
        assertEquals(c('a'), s.commit());
    }

    @Test public void 깨진_파일은_적용하지_않는다() throws Exception {
        LiveStore s = open("1"); s.boot();
        head = c('b'); repo.put("js/a.js", "a2"); broken = "js/a.js";
        try { update(s); fail(); } catch (IOException e) { assertTrue(e.getMessage(), e.getMessage().contains("깨짐")); }
        assertFalse(s.hasPending());
        broken = null; update(s); s.boot();
        assertEquals("a2", read(s, "/js/a.js"));
    }

    @Test public void 새_APK를_깔면_받은_것을_버린다() throws Exception {
        LiveStore s = open("1"); s.boot();
        head = c('b'); repo.put("js/a.js", "a2"); update(s); s.boot(); s.ready();
        assertNull(open("2").lookup("/js/a.js"));
    }

    @Test public void 다른_파일을_첫_화면으로() throws Exception {
        base.put("page", "next.html");
        repo.put("next.html", String.format(HTML, "베타"));
        LiveStore s = open("1"); s.boot();
        head = c('b'); update(s); s.boot(); s.ready();
        assertTrue(read(s, "/index.html").contains("베타"));
        assertTrue(read(s, "/index.html").contains("lm27app-live.js"));
        assertNull(s.lookup("/next.html"));
        assertNull(s.check()); // 다시 받지 않는다
        repo.remove("next.html"); head = c('d');
        try { s.check(); fail(); } catch (IOException e) { assertTrue(e.getMessage().contains("next.html")); }
    }

    @Test public void 첫_확인_뒤_30분마다() throws Exception {
        LiveStore s = open("1");
        long min = 60000L, first = java.time.OffsetDateTime.parse("2026-12-22T10:50:00+09:00").toInstant().toEpochMilli();
        assertFalse(s.due(first - 1));
        s.checked(first - 5 * min); // 그 전에 직접 확인했어도 10:50에 다시 확인한다
        assertTrue(s.due(first));
        s.checked(first + min); // 늦게 확인해도 다음은 11:20
        assertFalse(open("1").due(first + 30 * min - 1));
        assertTrue(s.due(first + 30 * min));
        s.checked(first + 500 * min); // 꺼져 있던 동안 밀린 확인은 한 번만
        assertFalse(s.due(first + 501 * min));
        assertTrue(s.due(first + 499 * min)); // 기기 시계를 뒤로 돌렸을 때
    }
}
