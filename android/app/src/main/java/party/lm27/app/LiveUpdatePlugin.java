package party.lm27.app;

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
    private LiveStore.Plan plan;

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

    @Override
    protected void handleOnDestroy() {
        worker.shutdownNow();
    }
}
