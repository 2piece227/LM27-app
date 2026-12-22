#!/bin/sh
# 레포(읽기만 함)의 게임 파일을 www/로 복사하고, 앱 전용 스크립트 3개를 index.html에 끼워 넣는다
#   사용: ./prepare.sh /path/to/League-maneger-27   → 그다음 npx cap sync android && (cd android && ./gradlew assembleDebug)
#   LM27_REPO · LM27_BRANCH: 앱이 자동 업데이트를 받을 GitHub 레포 · 브랜치
#   LM27_ONLINE=1: 판타지 서버(Supabase) 접속을 연다 (제작용). 없으면 오프라인 전용
#   LM27_PAGE: 첫 화면으로 쓸 파일 (기본 index.html). 다른 파일이면 앱 안에서 index.html 자리에 넣는다
set -e
SRC="${1:?레포 경로}"; HERE="$(cd "$(dirname "$0")" && pwd)"
export LM27_REPO="${LM27_REPO:-2piece227/League-maneger-27}" LM27_BRANCH="${LM27_BRANCH:-main}" LM27_PAGE="${LM27_PAGE:-index.html}"
# 앱에 넣지 않는 맨 위 파일 · 폴더 (자동 업데이트도 이 목록을 따른다). *.md와 점으로 시작하는 파일도 빠진다
export EXCLUDE="dist node_modules tools supabase site worker.js wrangler.jsonc build.sh mockup docs"
rm -rf "$HERE/www"; mkdir -p "$HERE/www"
set --; for x in $EXCLUDE; do set -- "$@" "--exclude=./$x"; done
(cd "$SRC" && tar -cf - "$@" --exclude='./.*' --exclude='*.md' ./*) | tar -xf - -C "$HERE/www"
[ "$LM27_PAGE" = index.html ] || mv "$HERE/www/$LM27_PAGE" "$HERE/www/index.html"
cp "$HERE"/app-src/*.js "$HERE/www/js/"
[ "${LM27_ONLINE:-}" != 1 ] || { echo 'window.LM_APP_ONLINE = 1;'; cat "$HERE/app-src/lm27app-guard.js"; } > "$HERE/www/js/lm27app-guard.js"
LM27_COMMIT="$(git -C "$SRC" rev-parse HEAD)" python3 - "$HERE/www" <<'PY'
import hashlib,json,os,re,sys
www=sys.argv[1]; files={}
# APK에 든 파일 목록 (git blob sha): 앱이 레포와 견주어 바뀐 파일만 받는다. index.html을 고치기 전에 만든다
for d,ds,fs in os.walk(www):
    ds[:]=[x for x in ds if not x.startswith('.')]
    for f in fs:
        p=os.path.join(d,f); r=os.path.relpath(p,www).replace(os.sep,'/')
        if f.startswith('.') or r.startswith('js/lm27app'): continue
        b=open(p,'rb').read(); files[r]=hashlib.sha1(b'blob %d\0'%len(b)+b).hexdigest()
E=os.environ
json.dump({'repo':E['LM27_REPO'],'branch':E['LM27_BRANCH'],'page':E['LM27_PAGE'],'commit':E['LM27_COMMIT'],'exclude':E['EXCLUDE'].split(),'files':files},
          open(www+'/lm27-base.json','w',encoding='utf-8'),ensure_ascii=False)
# LiveStore.patchIndex와 같은 규칙 (둘을 함께 고칠 것)
p=www+'/index.html'; s=open(p,encoding='utf-8',newline='').read()
m=re.search(r'<script src="js/beta\.js[^"]*"></script>',s) or re.search(r'<head[^>]*>',s,re.I)
assert m, 'index.html에 <head>가 없음'
s=s[:m.end()]+'\n<script src="js/lm27app-guard.js"></script>'+s[m.end():]
i=s.rindex('</body>'); s=s[:i]+'<script src="js/lm27app-live.js"></script>\n<script src="js/lm27app.js"></script>\n'+s[i:]
open(p,'w',encoding='utf-8',newline='').write(s)
PY
echo "www 준비 완료"
