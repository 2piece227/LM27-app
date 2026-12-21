# LM27 안드로이드 앱 (오프라인 전용)

LM27 웹 게임을 Capacitor로 감싸 안드로이드 APK로 만드는 프로젝트입니다. 게임 레포는 읽기만 하고 고치지 않습니다.

## 하는 일
- **라이브 서버 차단** (`app-src/lm27app-guard.js`): 앱 안에서만 lm27.party · workers.dev · Supabase로 가는 연결(fetch · WebSocket · XHR · sendBeacon)을 모두 막습니다.
- **서버 기능 끄기 + 기기 저장** (`app-src/lm27app.js`): 로그인 · 클라우드 세이브 · 온라인 대련 · 접속자 수를 끄고, 설정 › 데이터에 **기기에 저장** · **기기에서 불러오기**를 더합니다. 저장 파일은 앱 전용 공간(`DATA/saves/*.lm27`)에 남고, 앱을 지우면 함께 지워집니다. 형식은 게임의 세이브 백업(`LM27B1:`)과 같습니다.
- 웹사이트에서 열면 두 스크립트는 아무것도 하지 않습니다(Capacitor 앱 안에서만 켜짐).

## 빌드
필요한 것: Node.js, JDK 21, Android SDK (Platform 36, Build-Tools 35/36).

```bash
npm install
./prepare.sh /path/to/League-maneger-27     # 게임 파일을 www/로 복사하고 앱 스크립트 2개를 index.html에 끼움
npx cap sync android
echo "sdk.dir=/path/to/android-sdk" > android/local.properties
(cd android && ./gradlew assembleDebug)     # → android/app/build/outputs/apk/debug/app-debug.apk
```

- 앱 ID `party.lm27.app`, 화면 가로 고정(`sensorLandscape`).
- `@capacitor/filesystem`은 8.x를 씁니다. 9.x는 이 프로젝트의 Android Gradle Plugin 8.13과 맞지 않아 빌드가 실패합니다.
- 만든 APK는 테스트용(디버그)입니다. 스토어에는 서명된 AAB가 필요합니다.

## 릴리스 자동 빌드 (GitHub Actions)
Actions 탭 › **APK 빌드 · 릴리스** › **Run workflow**에서 버전(예: `0.1.1-test`)과 게임 레포 브랜치(기본 `main`)를 넣고 실행합니다. 게임 레포(`kimjaeyun091018-spec/League-maneger-27`)를 읽어 APK를 빌드하고, 고정 키로 서명해 `v<버전>` 릴리스로 올립니다. 버튼을 누를 때만 실행됩니다.

### 서명 키 처음 한 번 준비
같은 키로 서명해야 기존 앱 위에 업데이트됩니다. **키 파일과 비밀번호는 잃어버리지 않게 따로 보관하고, 레포 · 채팅에 올리지 마세요.** 잃어버리면 이후 버전은 앱을 지우고 다시 설치해야 합니다.

1. 키 만들기 (JDK 또는 Android Studio에 든 `keytool`):
   ```bash
   keytool -genkeypair -v -keystore lm27-release.jks -alias lm27 -keyalg RSA -keysize 2048 -validity 10000
   ```
   비밀번호를 두 번 묻고, 이름 등은 아무 값이나 넣어도 됩니다.
2. 키 파일을 base64 글자로 바꾸기:
   - Windows PowerShell: `[Convert]::ToBase64String([IO.File]::ReadAllBytes("lm27-release.jks")) | Set-Clipboard`
   - macOS: `base64 -i lm27-release.jks | pbcopy`
3. 레포 Settings › Secrets and variables › Actions › **New repository secret**으로 4개를 넣습니다.
   | 이름 | 값 |
   |---|---|
   | `LM27_KEYSTORE_B64` | 2단계에서 복사한 글자 |
   | `LM27_KEYSTORE_PASSWORD` | 1단계 비밀번호 |
   | `LM27_KEY_ALIAS` | `lm27` |
   | `LM27_KEY_PASSWORD` | 1단계 비밀번호 (따로 묻지 않았으면 같은 값) |

- 버전 코드는 `100 + 실행 번호`라 실행할 때마다 커집니다.
- `v0.1.0-test`는 다른 임시 키로 서명됐으므로, 이 워크플로로 만든 버전으로 넘어갈 때 한 번은 앱을 지우고 다시 설치해야 합니다(기기 저장도 지워지니 먼저 세이브 백업 › 코드 복사로 옮겨 두기).
