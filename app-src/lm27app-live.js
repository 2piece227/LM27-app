// [앱 전용] 게임 자동 업데이트: 30분마다 게임 레포의 새 코드를 받아 두고, 다음에 앱을 켤 때 적용한다
//   index.html 맨 끝, lm27app.js 바로 앞에 들어간다. 실제 내려받기 · 되돌리기는 안드로이드 쪽 LiveStore.java가 한다
(() => {
  if (!window.LM_APP) return;
  const C = window.Capacitor;
  const N = (m, o) => C.nativePromise('LiveUpdate', m, o || {});
  const AUTO_MAX = 30 * 1024 * 1024;   // 이보다 크면 저절로 받지 않고 물어본다 (데이터 요금)
  const mb = b => b < 1048576 ? Math.max(1, Math.round(b / 1024)) + 'KB' : (b / 1048576).toFixed(1) + 'MB';
  const toast = (t, ms) => { try { UI.toast(t, ms || 3500); } catch (e) {} };
  let busy = false, told = 0, retryAt = 0;

  const Live = window.LMLive = {
    async get() {
      toast('새 버전을 받는 중입니다…');
      await N('download');
    },
    askApply() {
      UI.modal({ title: '새 버전 준비 완료', body: '<p class="bk-p">지금 적용하면 게임이 다시 시작됩니다. <b>저장하지 않은 진행은 사라집니다.</b> 나중에를 고르면 다음에 앱을 켤 때 적용됩니다.</p>',
        actions: [{ label: '나중에' }, { label: '지금 적용', primary: true, onClick: () => { N('apply').catch(e => toast('적용하지 못했습니다: ' + e.message)); } }] });
    },
    askGet(bytes) {
      UI.modal({ title: '새 버전이 있습니다', body: `<p class="bk-p">내려받을 크기: <b>${mb(bytes)}</b>. 와이파이에서 받는 것을 권합니다.</p>`,
        actions: [{ label: '나중에' }, { label: '받기', primary: true, onClick: () => { this.guard(async () => { await this.get(); this.askApply(); }); } }] });
    },
    async guard(f) {
      if (busy) return toast('이미 업데이트를 확인하고 있습니다');
      busy = true;
      try { await f(); } catch (e) { toast('업데이트하지 못했습니다: ' + (e && e.message || e), 4500); } finally { busy = false; }
    },
    // 설정 버튼
    manual() {
      return this.guard(async () => {
        toast('새 버전을 확인하는 중입니다…');
        const r = await N('check');
        if (r.found) this.askGet(r.bytes);
        else if (r.pending) this.askApply();
        else toast('최신 버전입니다');
      });
    },
    // 30분마다 (시각은 LiveStore.FIRST_MS · INTERVAL_MS). 인터넷이 없으면 조용히 넘어가고 5분 뒤 다시 확인한다
    async auto() {
      if (busy) return;
      busy = true;
      try {
        const r = await N('check');
        if (r.found && r.bytes <= AUTO_MAX) { await N('download'); toast('새 버전을 받았습니다. 다음에 앱을 켤 때 적용됩니다', 4500); }
        else if (r.found && told !== r.bytes) { told = r.bytes; toast(`새 버전이 있습니다 (${mb(r.bytes)}). 설정 › 데이터 › 게임 업데이트에서 받으세요`, 6000); }
      } catch (e) { retryAt = Date.now() + 5 * 60000; console.info('[앱] 업데이트 확인 실패', e); } finally { busy = false; }
    },
  };

  // 켜지는 동안 스크립트 오류가 나면 이전 버전으로 되돌린다 (방금 바뀐 버전일 때만 실제로 되돌림)
  addEventListener('load', () => setTimeout(async () => {
    const errs = window.LM_BOOT_ERRS || [];
    try {
      if (errs.length) {
        console.warn('[앱] 시작 오류', errs);
        if ((await N('failed')).back) return;
      }
      window.LM_BOOTED = 1;
      const s = await N('ready');
      if (s.due) Live.auto();
      // 켜 둔 동안에도 확인한다. 화면이 꺼져 있으면 쉬고, 돌아오면 1분 안에 밀린 확인을 한다
      setInterval(async () => {
        if (busy || document.hidden || Date.now() < retryAt) return;
        try { if ((await N('due')).due) Live.auto(); } catch (e) { console.info('[앱] 업데이트 확인 실패', e); }
      }, 60000);
    } catch (e) { console.info('[앱] 자동 업데이트 꺼짐', e); }
  }, 2500));
})();
