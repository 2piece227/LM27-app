package party.lm27.app;

import android.content.Intent;
import android.net.Uri;
import android.util.Base64;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** app-src/lm27app-live.js가 부르는 창구. 실제 일은 LiveStore가 한다 */
@CapacitorPlugin(name = "LiveUpdate")
public class LiveUpdatePlugin extends Plugin {

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService net = Executors.newSingleThreadExecutor(); // 계정 세이브 (게임을 받는 동안에도 저장되게 따로)
    private LiveStore.Plan plan;
    private String loginUrl;

    private interface Job {
        JSObject run(LiveStore s) throws Exception;
    }

    private void run(PluginCall call, Job job) {
        worker.execute(() -> {
            LiveStore s = ((MainActivity) getActivity()).live;
            if (s == null) {
                call.reject("자동 업데이트를 쓸 수 없음");
                return;
            }
            try {
                call.resolve(job.run(s));
            } catch (Exception e) {
                call.reject(e.getMessage(), e);
            }
        });
    }

    @PluginMethod
    public void ready(PluginCall call) {
        run(call, s -> {
            s.ready();
            return new JSObject().put("due", s.due(System.currentTimeMillis())).put("commit", s.commit()).put("pending", s.hasPending());
        });
    }

    /** 자동으로 확인할 때가 됐는지 (앱을 켜 둔 동안 1분마다 물어본다) */
    @PluginMethod
    public void due(PluginCall call) {
        run(call, s -> new JSObject().put("due", s.due(System.currentTimeMillis())));
    }

    /** 새 버전이 켜지지 않았을 때: 이전 버전으로 되돌리고 다시 연다 */
    @PluginMethod
    public void failed(PluginCall call) {
        run(call, s -> {
            boolean back = s.failed();
            if (back) getBridge().reload();
            return new JSObject().put("back", back);
        });
    }

    @PluginMethod
    public void check(PluginCall call) {
        run(call, s -> {
            plan = s.check();
            s.checked(System.currentTimeMillis());
            return new JSObject().put("found", plan != null).put("bytes", plan == null ? 0 : plan.bytes).put("pending", s.hasPending());
        });
    }

    @PluginMethod
    public void download(PluginCall call) {
        run(call, s -> {
            if (plan == null) throw new IllegalStateException("먼저 확인해야 함");
            s.download(plan, (done, total) -> notifyListeners("progress", new JSObject().put("done", done).put("total", total)));
            plan = null;
            return new JSObject();
        });
    }

    /** 받아 둔 버전을 지금 적용한다 */
    @PluginMethod
    public void apply(PluginCall call) {
        run(call, s -> {
            s.boot();
            getBridge().reload();
            return new JSObject();
        });
    }

    // ---------- 로그인 · 계정 세이브 (제작용) ----------

    /** 로그인 화면을 기본 브라우저로 연다 (구글은 앱 속 WebView 로그인을 막는다) */
    @PluginMethod
    public void openLogin(PluginCall call) {
        String url = call.getString("url", "");
        if (!url.startsWith("https://")) {
            call.reject("잘못된 주소");
            return;
        }
        try {
            getActivity().startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE));
            call.resolve();
        } catch (android.content.ActivityNotFoundException e) {
            call.reject("브라우저를 찾지 못했습니다");
        }
    }

    /** 브라우저에서 lm27dev://login?code=… 로 돌아왔을 때 */
    @Override
    protected void handleOnNewIntent(Intent intent) {
        Uri u = intent == null ? null : intent.getData();
        if (u == null || !"lm27dev".equals(u.getScheme()) || (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return;
        synchronized (this) {
            loginUrl = u.toString();
        }
        notifyListeners("login", new JSObject());
    }

    /** 돌아온 주소를 한 번만 돌려준다 */
    @PluginMethod
    public synchronized void loginUrl(PluginCall call) {
        call.resolve(new JSObject().put("url", loginUrl == null ? "" : loginUrl));
        loginUrl = null;
    }

    @PluginMethod
    public void save(PluginCall call) {
        net.execute(() -> {
            try {
                String b = call.getString("body");
                SaveHttp.Reply r = SaveHttp.send(SaveHttp.BASE, call.getString("method", "GET"), call.getString("path", ""), call.getString("token", ""),
                    call.getString("meta"), b == null ? null : Base64.decode(b, Base64.DEFAULT));
                call.resolve(new JSObject().put("status", r.status).put("body", Base64.encodeToString(r.body, Base64.NO_WRAP)));
            } catch (Exception e) {
                call.reject(e.getMessage(), e);
            }
        });
    }

    @Override
    protected void handleOnDestroy() {
        net.shutdown(); // 올리던 저장은 끝까지 보낸다
        worker.shutdownNow();
    }
}
