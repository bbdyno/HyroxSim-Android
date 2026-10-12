# HyroxSim-Android

HYROX 경기 시뮬레이터 안드로이드 앱. **가민 워치 전용** (Wear OS 미지원).

iOS 앱과 동일 기능 + 가민 Connect IQ 워치앱(`HyroxSim-Garmin`)과 페어링.

## 빌드

```bash
./gradlew assembleDebug
./gradlew installDebug
./gradlew test                # 단위 테스트
```

Android Studio Koala+ (2024.1+) 권장.

## 가민 연동

`libs/ConnectIQ-Android.aar`를 Garmin 개발자 포털에서 다운받아 드롭인 필요. 자세한 절차는 `libs/README.md` 참조.

## 모듈 구조

- `app` — Application, Activity, Navigation, DI. 구독이 필요한 화면은 내비게이션에서 한 번 걸러 페이월로 보낸다
- `core:domain` — 순수 Kotlin 도메인 (iOS HyroxCore 와 1:1)
  - `subscription/` 등급·기능 게이트(무료 한도), `pace/` v4 기록 표 모델·검증, `analysis/` 수준 판정·약점 진단·예상 기록·훈련 계획,
    `team/` 더블스·릴레이 전략 추천, `race/` 대회 기록과 결과 화면 글자 파서
  - `resources/pace/v4/<버전>/*.json` + `manifest.json` — iOS 와 같은 번들 스냅샷. `pace_planner.json` 은 목표 설정의 구간 분배에만 쓴다
- `core:design` — 디자인 토큰(`HyroxColors`, `HyroxType`)과 공용 컴포넌트(`HyroxScreen`, `LinkRow`, `SegmentStrip`, `FitText`, `DarkAlert` …), 공용 문자열
- `core:billing` — Play Billing 게이트웨이와 `SubscriptionRepository`
- `core:pacedata` — 기록 표 원격 갱신 (`PaceDataRepository`)
- `core:persistence` — Room 저장소 + 파일 저장소(`RaceResultStore`, `ProfileStore`, `WorkoutCheckpointStore`)
- `core:sensors` — FusedLocation + HealthConnect
- `core:sync-garmin` — Connect IQ SDK 래퍼
- `feature:home` / `active` / `summary` / `history` / `builder` / `goalsetup` / `settings`
- `feature:paywall` / `level`(내 수준) / `racearchive`(대회 기록·사진 읽기) / `plan`(훈련 계획·팀 전략)

## 구독 상품 (Play Console 에 만들어야 하는 것)

| 항목 | 값 |
|---|---|
| 구독 상품 ID | `hyroxsim_pro` |
| 기본 요금제 ID | `monthly` (1개월), `yearly` (1년) |
| 가격 | 콘솔에서 정한다 (월 4,900원 / 연 29,000원). **앱에는 가격을 적지 않는다** — 항상 Play 가 돌려준 가격을 보여 준다 |

- 값은 `core/billing/.../BillingGateway.kt` 의 `SubscriptionProducts` 에 있다. 콘솔과 다르면 페이월에 요금제가 뜨지 않는다
- 등급은 무료 / 구독 둘뿐이다 (안드로이드 앱은 유료로 나간 적이 없어서 iOS 의 "기존 구매자" 등급이 없다)
- 무료 한도: 기록 5개(나머지는 잠긴 줄 하나 — 기록은 지워지지 않는다), 커스텀 템플릿 1개, 훈련 세션 1종, 대회 기록 1건. 수치는 `FeatureGate` 한곳에만 있다
- `billing-ktx` 9.x 는 Kotlin 2.3 메타데이터라 이 프로젝트의 Kotlin 2.0 으로 읽지 못한다. 같은 버전의 `billing` 본체를 쓰고 코루틴 래핑은 `PlayBillingGateway` 가 한다. Kotlin 을 2.2 이상으로 올리면 ktx 로 바꿀 수 있다
- 실제 결제는 Play 에 올린 빌드(내부 테스트 트랙)와 라이선스 테스터 계정으로만 시험할 수 있다

### 디버그 빌드에서 등급 강제

```bash
adb shell am start -S -n com.bbdyno.app.HyroxSim/com.bbdyno.hyroxsim.MainActivity \
    --es debug_tier subscriber     # free | subscriber | real
    --ez debug_plans true          # Play 에 못 닿을 때 예시 요금제로 페이월 배치 확인
    --es debug_seed menOpenSingle  # 그 디비전의 예시 완주 기록 5건 (80~95분) — 진행 추이·시즌 리포트 확인용
```

설정 화면 맨 아래 `DEBUG · TIER OVERRIDE` 에서도 바꿀 수 있다. 릴리스 빌드는 둘 다 무시한다.

## 대회 기록 표 갱신

- 앱에 든 v4 스냅샷으로 시작하고, 하루 한 번 `https://bbdyno.github.io/HyroxSim-iOS/pace/manifest.json` (iOS 와 같은 주소)을 확인한다
- 더 새 버전이면 9개 파일을 받아 크기·SHA-256·표 불변식을 모두 확인한 뒤에만 바꾼다. 하나라도 어긋나면 쓰던 표를 그대로 쓴다. 오프라인이면 아무 일도 없다
- iOS 저장소의 `docs/pace/` 를 갱신해 푸시하면 두 앱이 같이 받는다. 번들 스냅샷을 올리려면 `core/domain/src/main/resources/pace/` 를 같은 내용으로 바꾼다

## 릴리스 빌드

```bash
./gradlew assembleRelease        # R8 + 리소스 축소. 서명 설정은 저장소에 없다 → app-release-unsigned.apk
./gradlew bundleRelease          # Play 업로드용 AAB (업로드 키로 서명)
```

- `versionName` 2.0.0 / `versionCode` 20000, `compileSdk`·`targetSdk` 35
- 에뮬레이터 저장 공간이 모자라면 `-Pandroid.injected.build.abi=arm64-v8a` 로 한 ABI 만 넣어 빌드한다 (ML Kit 네이티브 라이브러리가 ABI 마다 10 MB 쯤 된다)

## 목표 설정 (페이스 플래너)

- 완주 목표 → 그 기록의 순위(v4 기록 표, "내 수준" 과 같은 데이터)와 구간별 목표
- 구간 분배는 `PacePlanner` (`pace_planner.json`, 8랩 러닝 피로 곡선 + 스테이션 평균). 공식 코스가 아닌 구성은 기본 구간 목표를 비율로 늘린다
- 프리셋·훈련 세션은 저장하지 않고 고정 ID(`builtin:<division>`, `session:<kind>:<division>`)로 되살린다. 목표도 이 ID 로 저장된다

## 페어링 게이트

`GarminBridge.isPaired` — 워치가 연결되고 CIQ 앱이 트래킹 중일 때만 true.
`GarminGoalSyncService.sendGoal()` 은 `SyncResult.{Sent, NotPaired, Failed}` 반환.
GoalSetup UI는 저장 후 메시지로 동기화 결과를 알림 ("Saved + synced to Garmin" vs "Saved (watch not paired)").

## 문서

- [CLAUDE.md](CLAUDE.md) — Claude Code 작업 규칙
- 프로토콜 단일 진실 원본: `../HyroxSim-Garmin/docs/MESSAGE_PROTOCOL.md`
- 도메인 포팅 스펙: `../HyroxSim-Garmin/docs/SPEC.md`
