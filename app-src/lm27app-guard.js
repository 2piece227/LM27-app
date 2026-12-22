// [앱 전용] 오프라인 모드: 라이브 서버(lm27.party · workers.dev)와 Supabase에 절대 접속하지 않는다
//   index.html <head>의 beta.js 바로 뒤에 들어간다. 안드로이드 앱(Capacitor) 안에서만 켜진다
//   제작용(window.LM_APP_ONLINE = 1, prepare.sh가 이 파일 맨 위에 넣음)은 Supabase(판타지 · 로그인 · 랭킹)만 열고 나머지는 똑같이 막는다. 계정 세이브는 네이티브(SaveHttp.java)로 간다
(() => {
  const C = window.Capacitor;
  if (!(C && C.isNativePlatform && C.isNativePlatform())) return;
  window.LM_APP = 1;
  // 켜지는 동안 난 스크립트 오류를 모아 둔다 → lm27app-live.js가 보고 새 버전이 깨졌으면 되돌린다
  window.LM_BOOT_ERRS = [];
  addEventListener('error', e => {
    if (window.LM_BOOTED) return;
    const t = e.target;
    if (t && t.tagName === 'SCRIPT') { if (new URL(t.src, location.href).origin === location.origin) LM_BOOT_ERRS.push('불러오지 못함: ' + t.src); }
    else if (e.message) LM_BOOT_ERRS.push(e.message + ' @ ' + e.filename + ':' + e.lineno);
  }, true);
  // 정식 사이트(lm27.party)와 같은 빌드로: 판타지 모드 · v3 경기 엔진 · 'BETA' 표시 없음 (js/beta.js가 lm27.party에서 켜는 것과 같은 값)
  //   이 파일은 beta.js 바로 뒤라 다른 스크립트가 읽기 전에 켜진다. 저장소 키는 바꾸지 않는다 (beta.js도 lm27.party에서는 그대로 둠)
  window.LM_BETA = true; if (!window.LM_APP_ONLINE) window.LM_SITE = true;   // 제작용은 베타 사이트처럼 (베타 표시 · 경기 엔진 선택)
  const BAD = window.LM_APP_ONLINE ? /(^|\.)lm27\.party$|\.workers\.dev$/i : /(^|\.)lm27\.party$|\.workers\.dev$|\.supabase\.co$|\.supabase\.in$/i;
  const bad = u => { try { return BAD.test(new URL(String(u), location.href).hostname); } catch (e) { return false; } };
  const no = u => { console.info('[앱 오프라인] 접속 막음:', String(u)); };
  const WS = window.WebSocket;
  function SafeWS(u, p) { if (bad(u)) { no(u); throw new Error('offline app'); } return p === undefined ? new WS(u) : new WS(u, p); }
  SafeWS.prototype = WS.prototype; ['CONNECTING', 'OPEN', 'CLOSING', 'CLOSED'].forEach(k => { SafeWS[k] = WS[k]; });
  window.WebSocket = SafeWS;
  const f = window.fetch.bind(window);
  window.fetch = (i, o) => { const u = typeof i === 'string' || i instanceof URL ? i : i && i.url; if (bad(u)) { no(u); return Promise.reject(new TypeError('offline app')); } return f(i, o); };
  const open = XMLHttpRequest.prototype.open;
  XMLHttpRequest.prototype.open = function (m, u, ...r) { if (bad(u)) { no(u); throw new Error('offline app'); } return open.call(this, m, u, ...r); };
  if (navigator.sendBeacon) { const sb = navigator.sendBeacon.bind(navigator); navigator.sendBeacon = (u, d) => bad(u) ? (no(u), false) : sb(u, d); }
  try { localStorage.removeItem('lm27.oserver'); } catch (e) {}
})();
