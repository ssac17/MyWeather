# MyWeather

Kotlin과 Jetpack Compose로 만든 Android 날씨 앱입니다. 기상청 단기·중기예보와 에어코리아 측정 정보를 결합해 현재 날씨, 시간별 예보, 대기질을 보여주며 WorkManager와 Glance 홈 위젯으로 백그라운드에서도 정보를 갱신합니다.

## 주요 기능

- **현재 날씨:** 기상청 초단기실황으로 기온, 습도, 풍속, 강수 상태를 표시합니다.
- **48시간 단기예보:** 기상청 단기예보를 시간별 기온 그래프로 표시합니다.
- **7일 중기예보:** 기상청 중기기온·육상예보를 이용해 최저·최고기온, 날씨, 강수확률을 표시합니다.
- **대기질:** 에어코리아의 PM10·PM2.5 측정값과 농도 기준 등급(좋음·보통·나쁨·매우나쁨)을 표시합니다.
- **병렬 네트워크 요청:** `MainActivity`에서 Kotlin 코루틴 `async`로 기상청·에어코리아 요청을 병렬 처리합니다. 중기예보 발표 시각 후보도 함께 조회합니다.
- **위치 및 격자 폴백:** `LocationHelper`가 위치를 기상청 격자 `nx`, `ny`로 변환합니다. `nx`는 `1..149`, `ny`는 `1..253` 범위인지 확인하고, 범위를 벗어나거나 위치를 얻지 못하면 저장된 격자를 사용하며 없으면 서울 중랑구 기본 격자 `(61, 128)`를 사용합니다.
- **알림 및 위젯:** `WeatherWorker`가 네트워크 연결 시 1시간 간격으로 데이터를 확인하고 강수 시작·종료 및 대기질 등급 변화를 알립니다. Glance 위젯은 `WeatherWidgetReceiver`를 통해 홈 화면에 등록되며 캐시된 날씨를 표시합니다.

## 기술 및 주요 파일

- Kotlin, Jetpack Compose, Android Gradle Plugin 8.4.1, Gradle 8.6
- Retrofit/Gson: `KmaWeatherApi.kt`, `AirKoreamApi.kt`
- 위치·격자 변환: `LocationHelper.kt`
- 화면과 UI 상태: `MainActivity.kt` (`WeatherScreen`)
- 백그라운드 갱신·알림: `WeatherWorker.kt`, `WeatherNotifier.kt`
- 캐시 및 위젯: `WeatherCache.kt`, `WeatherWidget.kt`, `WeatherWidgetReceiver.kt`
- 앱 모듈 설정: `app/build.gradle.kts`; 패키지/네임스페이스: `com.myweather`

## API 키 및 보안 설정

프로젝트 루트의 `local.properties`에 아래 키를 로컬에서 설정하세요. 실제 키 값은 저장소에 커밋하거나 문서·로그에 기록하지 마세요. `local.properties`는 `.gitignore`에 포함되어 있습니다.

```properties
KMA_API_KEY=여기에_기상청_API_키
AIRKOREA_API_KEY=여기에_에어코리아_API_키
MID_KMA_API_KEY=여기에_기상청_중기예보_API_키
```

`app/build.gradle.kts`가 이 값을 읽어 `BuildConfig.KMA_API_KEY`, `BuildConfig.AIRKOREA_API_KEY`, `BuildConfig.MID_KMA_API_KEY`로 생성합니다. BuildConfig 주입은 소스 코드에 키를 직접 넣지 않게 해주지만 APK에서 키를 완전히 숨기지는 못하므로, 키 사용량 제한과 발급처의 키 관리 정책도 적용하세요.

`app/src/main/AndroidManifest.xml`은 `android:allowBackup="false"`와 `android:usesCleartextTraffic="false"`를 설정해 앱 백업과 평문 통신을 제한합니다. API 호출은 HTTPS를 사용합니다.

## 빌드 및 APK 생성

Android SDK와 Gradle Wrapper가 사용할 JDK를 준비한 뒤 프로젝트 루트에서 실행합니다.

```bash
# 디버그 APK 생성
./gradlew assembleDebug
```

디버그 APK 경로: `app/build/outputs/apk/debug/app-debug.apk`

릴리즈 APK를 배포하려면 Android Studio에서 **Build > Generate Signed Bundle / APK > APK**를 선택하고 서명 설정을 진행하세요. 이 저장소의 `app/build.gradle.kts`에는 릴리즈 서명 설정이 없으므로, `assembleRelease`만 실행하면 배포용 서명 APK가 생성되지 않습니다. 키스토어 파일과 비밀번호는 저장소에 추가하지 말고 안전한 별도 위치에 보관하세요.

## 추후 개선

- `LocationHelper`의 역지오코딩 결과에서 동 이름을 안정적으로 얻도록 동 단위 폴백을 보강합니다. 현재는 `subLocality`, `thoroughfare`, `locality` 순으로 확인하고 실패하면 `내 위치`를 표시합니다.
- 화면·UI 컴포넌트·유틸리티가 큰 `MainActivity.kt`를 화면, 컴포넌트, 유틸 파일로 분리합니다.
