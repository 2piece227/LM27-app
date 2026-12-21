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
