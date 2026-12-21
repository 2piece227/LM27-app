#!/bin/sh
# 레포(읽기만 함)의 게임 파일을 www/로 복사하고, 앱 전용 스크립트 2개를 index.html에 끼워 넣는다
#   사용: ./prepare.sh /path/to/League-maneger-27   → 그다음 npx cap sync android && (cd android && ./gradlew assembleDebug)
set -e
SRC="${1:?레포 경로}"; HERE="$(cd "$(dirname "$0")" && pwd)"
rm -rf "$HERE/www"; mkdir -p "$HERE/www"
(cd "$SRC" && tar -cf - --exclude=./dist --exclude=./.git --exclude=./.github --exclude=./.claude --exclude=./.wrangler --exclude=./node_modules \
  --exclude=./tools --exclude=./supabase --exclude=./site --exclude='*.md' --exclude=./worker.js --exclude=./wrangler.jsonc \
  --exclude=./.assetsignore --exclude=./build.sh --exclude=./.gitignore --exclude=./mockup --exclude=./docs .) | tar -xf - -C "$HERE/www"
cp "$HERE/app-src/lm27app-guard.js" "$HERE/app-src/lm27app.js" "$HERE/www/js/"
python3 - "$HERE/www/index.html" <<'PY'
import re,sys
p=sys.argv[1]; s=open(p,encoding='utf-8').read()
s,n1=re.subn(r'(<script src="js/beta\.js[^"]*"></script>)', r'\1\n<script src="js/lm27app-guard.js"></script>', s, count=1)
i=s.rindex('</body>'); s=s[:i]+'<script src="js/lm27app.js"></script>\n'+s[i:]
assert n1==1, 'beta.js 태그를 찾지 못함'
open(p,'w',encoding='utf-8').write(s)
PY
echo "www 준비 완료"
