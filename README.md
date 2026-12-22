# LM27 안드로이드 앱 (서버 없이 실행)

LM27 웹 게임을 Capacitor로 감싸 안드로이드 APK로 만드는 프로젝트입니다. 게임 레포는 읽기만 하고 고치지 않습니다.

## 하는 일
- **라이브 서버 차단 · 정식 사이트 설정** (`app-src/lm27app-guard.js`): 정식 사이트(lm27.party)처럼 판타지 모드 · v3 경기 엔진을 켜고(`LM_BETA` · `LM_SITE`), 앱 안에서만 lm27.party · workers.dev · Supabase로 가는 연결(fetch · WebSocket · XHR · sendBeacon)을 모두 막습니다.
- **서버 기능 끄기 + 기기 저장** (`app-src/lm27app.js`): 로그인 · 클라우드 세이브 · 온라인 대련 · 접속자 수를 끄고 로그인 버튼 · 로그인 공지 · 랭킹 버튼을 숨기며, 설정 › 데이터에 **기기에 저장** · **기기에서 불러오기**를 더합니다. 저장 파일은 앱 전용 공간(`DATA/saves/*.lm27`)에 남고, 앱을 지우면 함께 지워집니다. 형식은 게임의 세이브 백업(`LM27B1:`)과 같습니다.
- **게임 자동 업데이트** (`app-src/lm27app-live.js` · `LiveStore.java`): 아래 참고.
- 웹사이트에서 열면 이 스크립트들은 아무것도 하지 않습니다(Capacitor 앱 안에서만 켜짐).

## 빌드
필요한 것: Node.js, JDK 21, Android SDK (Platform 36, Build-Tools 35/36).

```bash
npm install
./prepare.sh /path/to/League-maneger-27     # 게임 파일을 www/로 복사하고 앱 스크립트 3개를 index.html에 끼움
npx cap sync android
echo "sdk.dir=/path/to/android-sdk" > android/local.properties
(cd android && ./gradlew assembleDebug)     # → android/app/build/outputs/apk/debug/app-debug.apk
```

- 앱 ID `party.lm27.app`, 화면 가로 고정(`sensorLandscape`).
- `@capacitor/filesystem`은 8.x를 씁니다. 9.x는 이 프로젝트의 Android Gradle Plugin 8.13과 맞지 않아 빌드가 실패합니다.
- 만든 APK는 테스트용(디버그)입니다. 스토어에는 서명된 AAB가 필요합니다.

## 앱 아이콘 · 시작 화면 바꾸기

`images/icon.png` 한 장만 넣으면 APK를 만들 때 26장이 저절로 만들어집니다 (`make-images.py`). 자세한 것은 `images/README.md`.

## 게임 자동 업데이트

2026-12-22 10:50(한국 시간)부터 30분마다(10:50 · 11:20 · 11:50 …), 앱을 켜 둔 동안 게임 레포(`2piece227/League-maneger-27`)를 확인해, **APK에 든 것과 다른 파일만** 받습니다. 받은 버전은 다음에 앱을 켤 때 적용됩니다. 설정 › 데이터 › **게임 업데이트**로 바로 확인할 수도 있습니다. 앱이 꺼져 있던 동안 밀린 확인은 다음에 켤 때 한 번 합니다.

- **배포용은 `main`, 제작용은 베타(`claude/fervent-planck-qsjvs4`)** 를 받습니다. `main`에 올리면 곧 모든 배포용 앱에 배포됩니다.
- 제작용은 베타 사이트처럼 `next.html`을 첫 화면으로 씁니다(`LM27_PAGE`). 베타 브랜치 이름이 바뀌면 `release-apk.yml`의 `DEV_BRANCH`를 고치고 APK를 새로 만들어야 합니다.
- 30MB가 넘으면 저절로 받지 않고 알려 주기만 합니다.
- 새 버전이 켜지는 동안 스크립트 오류가 나거나 3번 연달아 켜지지 못하면 이전 버전으로 되돌리고, 그 커밋은 다시 받지 않습니다. 켜진 뒤에 생기는 버그는 되돌리지 못합니다.
- 게임 레포는 공개여야 하고, `index.html`은 맨 위 폴더에 있어야 합니다.
- 앱 이름 · 아이콘 · 이 레포의 코드(`app-src` · `android`)를 바꿨을 때는 APK를 새로 만들어 설치해야 합니다.
- 받는 레포 · 브랜치: `release-apk.yml`의 `GAME_REPO` · `SHARE_BRANCH` · `DEV_BRANCH` (로컬 빌드는 `prepare.sh`의 `LM27_REPO` · `LM27_BRANCH`). 첫 확인 · 주기: `LiveStore.FIRST_MS` · `INTERVAL_MS`. 시험: `(cd android && ./gradlew :app:testShareDebugUnitTest)`

## 배포용 · 제작용 두 앱

같은 앱 코드로 두 앱을 만들고, 게임은 서로 다른 브랜치에서 받는다. 패키지가 달라 한 기기에 나란히 설치되고, 기기 저장 데이터도 따로다.

| | 배포용 (share) | 제작용 (dev) |
|---|---|---|
| 판타지 서버 (Supabase) | 막음 | 연결 (`LM27_ONLINE=1`) |
| 로그인 · 랭킹 · 계정 세이브 | 없음 | 있음 (세이브 칸은 관리자 빌드와 같은 `dev`) |
| 게임 브랜치 | `main` | `claude/fervent-planck-qsjvs4` (베타) |
| 패키지 | `party.lm27.app` | `party.lm27.app.dev` |
| 앱 이름 | `android/app/src/main/res/values/strings.xml` | `android/app/src/dev/res/values/strings.xml` |
| 아이콘 | `android/app/src/main/res/mipmap-*` | `android/app/src/dev/res/mipmap-*` (DEV 띠) |
| 시작 화면 | `android/app/src/main/res/drawable*/splash.png` | `android/app/src/dev/res/drawable*/splash.png` |
| 릴리스 파일 | `LM27-<버전>.apk` | `LM27-dev-<버전>.apk` |

제작용 패키지 이름은 `android/app/build.gradle`의 `productFlavors › dev`에서 정한다. 로컬 빌드: `./gradlew assembleShareRelease assembleDevRelease`

## 제작용 로그인

브라우저에서 로그인한 뒤 `lm27dev://login`으로 앱에 돌아옵니다. Supabase › Authentication › URL Configuration › **Redirect URLs**에 `lm27dev://login`을 넣어야 합니다. 계정 세이브는 `SaveHttp.java`가 `lm27.party/api/save`와 직접 주고받습니다. 온라인 대련은 막혀 있습니다.

## 늘 최신인 배포용 APK

**https://github.com/2piece227/LM27-app/releases/download/latest/LM27.apk**

게임 `main`이나 앱 코드가 바뀌면 `auto-apk.yml`이 배포용 APK를 새로 만들어 이 주소의 파일을 바꿉니다(매시 20분 · 50분에 확인). 처음 설치하는 사람은 최신판을 받고, 이미 설치한 사람은 앱 안의 자동 업데이트로 받습니다. Secret `LM27_KEY_PASS`가 있으면 고정 키로, 없으면 시험용 키로 서명합니다. 제작용은 저절로 만들지 않습니다.

## 릴리스 자동 빌드 (GitHub Actions)
Actions 탭 › **APK 빌드 · 릴리스** › **Run workflow**에서 버전(예: `0.1.1-test`)를 넣고 실행합니다. 게임 레포(`2piece227/League-maneger-27`)를 읽어 APK를 빌드하고, 고정 키로 서명해 `v<버전>` 릴리스로 올립니다. 버튼을 누를 때만 실행됩니다.

**서명**: 기본은 `test`(시험용)로, 비밀번호 없이 바로 빌드됩니다. 대신 빌드마다 키가 달라 새 APK로 덮어 설치할 수 없고, 앱을 지우고 다시 설치해야 합니다. 다른 사람에게 나눠 줄 때는 아래 키를 준비하고 `release`를 고르세요.

### 서명 키 처음 한 번 준비 (태블릿 · 폰에서도 됨)
같은 키로 서명해야 기존 앱 위에 업데이트됩니다. 키는 GitHub 서버에서 만들고, 비밀번호로 암호화해 `signing/lm27-release.jks.enc`에 넣습니다. 사람은 비밀번호 하나만 정하면 됩니다.

1. **긴 비밀번호 정하기**: 16자 이상, 영문 대소문자 · 숫자 · 기호를 섞어 길게(20자 이상 권장). 레포가 공개라 암호화된 키 파일은 누구나 받을 수 있으므로, 비밀번호가 짧으면 위험합니다. 비밀번호 관리자(구글 · 삼성 패스 등)에 저장해 두세요. **잃어버리면 이후 버전은 업데이트가 안 됩니다.**
2. 레포 **Settings › Secrets and variables › Actions › New repository secret**: Name `LM27_KEY_PASS`, Secret에 1번 비밀번호.
3. **Actions › 서명 키 만들기 (처음 한 번) › Run workflow**. 1분쯤 뒤 `signing/lm27-release.jks.enc`가 레포에 추가됩니다. 이미 키가 있으면 새로 만들지 않습니다.
4. 이제 **APK 빌드 · 릴리스**를 실행하면 이 키로 서명합니다.

컴퓨터에서 직접 만든 키를 쓰려면 대신 Secrets `LM27_KEYSTORE_B64` · `LM27_KEYSTORE_PASSWORD` · `LM27_KEY_ALIAS` · `LM27_KEY_PASSWORD`를 넣으세요(이 4개가 있으면 그쪽을 먼저 씁니다).

- 버전 코드는 만든 시각(분)이라 만들 때마다 커집니다.
- `v0.1.0-test`는 다른 임시 키로 서명됐으므로, 이 워크플로로 만든 버전으로 넘어갈 때 한 번은 앱을 지우고 다시 설치해야 합니다(기기 저장도 지워지니 먼저 세이브 백업 › 코드 복사로 옮겨 두기).
