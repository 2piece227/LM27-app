// [앱 전용] 오프라인 모드: 라이브 서버(lm27.party · workers.dev)와 Supabase에 절대 접속하지 않는다
//   index.html <head>의 beta.js 바로 뒤에 들어간다. 안드로이드 앱(Capacitor) 안에서만 켜진다
(() => {
  const C = window.Capacitor;
  if (!(C && C.isNativePlatform && C.isNativePlatform())) return;
  window.LM_APP = 1;
  const BAD = /(^|\.)lm27\.party$|\.workers\.dev$|\.supabase\.co$|\.supabase\.in$/i;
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
