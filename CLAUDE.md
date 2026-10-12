# HyroxSim-Android — Claude Code 규칙

## 프로젝트 개요

HYROX 경기 시뮬레이터 안드로이드 앱. **가민 워치 전용** — Wear OS 미지원.
형제 프로젝트:
- `../HyroxSim-iOS` — iOS 메인 앱 (Apple Watch + Garmin)
- `../HyroxSim-Garmin` — Connect IQ 워치 앱 (Monkey C)

## 언어 / 툴체인

- **Kotlin 2.0+**
- **Jetpack Compose** (Material 3)
- **Android Gradle Plugin 8.5+**
- **minSdk 26 (Android 8.0)**, **compileSdk / targetSdk 35 (Android 15)**
- **Hilt** for DI, **Room** for persistence, **Coroutines + Flow**
- **KSP** for Room/Hilt compile

## 모듈 구조

```
app/                            # Application entry + navigation + DI
core/
├── domain/                     # 순수 Kotlin — 도메인 모델, WorkoutEngine, 2.0 분석 로직
├── design/                     # 디자인 토큰 + 공용 Compose 컴포넌트 + 공용 문자열
├── billing/                    # Play Billing 게이트웨이, SubscriptionRepository
├── pacedata/                   # 대회 기록 표 원격 갱신
├── persistence/                # Room + 파일 저장소 (대회 기록, 프로필, 체크포인트)
├── sensors/                    # 위치, Health Connect 심박
└── sync-garmin/                # Connect IQ Android SDK 래퍼
feature/
├── home/ active/ summary/ history/ builder/ goalsetup/ settings/
└── paywall/ level/ racearchive/ plan/
```

## 디자인 시스템 (iOS 2.0 과 같다)

- 색·서체는 `core/design/Tokens.kt` 의 `HyroxColors` / `HyroxType` 에서만 가져온다. 화면에 색 값을 직접 적지 않는다
- 순수 블랙 배경, 골드 액센트 `#FFD700`. 목표보다 앞서면 골드, 뒤지면 오렌지 `HyroxColors.OverGoal`
- 런 블루 / 록스존 오렌지 / 스테이션 골드는 **작은 라벨에만**. 운동 중 화면 배경은 항상 블랙
- 둥근 카드·배지·그림자 금지. 각진 면과 1dp `Hairline` 으로 나눈다
- 제목·캡션은 `HyroxType.wide` (가로 배율로 넓힌 서체), 캡션은 대문자 + 자간(`Caption`), 큰 숫자는 `HyroxType.bigNumber` (굵은 이탤릭)
- 한 줄에 꼭 들어가야 하는 글자(큰 숫자, 버튼, 제목)는 `FitText` — 번역이 길어져도 잘리지 않게 크기를 줄인다
- 화면 틀은 `HyroxScreen`, 목록 줄은 `LinkRow`, 얼럿은 `DarkAlert` / `DarkPicker` (Material 기본 다이얼로그·카드 쓰지 않음)
- 홈·운동 중·요약의 띠는 `SegmentStrip` + `planBlocks` / `resultBlocks` (런 블록과 스테이션이 한 칸씩)

## 문자열

- 모든 사용자 문구는 `values`(영어), `values-ko`, `values-ja`, `values-zh-rCN`, `values-zh-rTW` 다섯 곳에 둔다. 하나라도 빠지면 lint(`MissingTranslation`)가 실패한다
- 여러 화면이 쓰는 문구(뒤로, 저장, 세션 이름 …)는 `core/design` 에 있고 `com.bbdyno.hyroxsim.core.design.R` 로 참조한다
- iOS 와 같은 뜻의 문구는 iOS `Localizable.strings` 의 번역을 그대로 옮긴다

## 구독

- 등급 판단은 `SubscriptionRepository.tier` / `.gate` 로만. 화면에서 등급을 직접 비교하지 않고 `FeatureGate` 에 묻는다
- 상품 ID `hyroxsim_pro`, 기본 요금제 `monthly` / `yearly`. 가격은 코드에 적지 않는다
- 페이월에는 안드로이드에 실제로 있는 기능만 올린다
- 디버그 등급 강제: `--es debug_tier free|subscriber|real` (README 참조)

## 파일 헤더

Kotlin 파일은 헤더 주석을 **생략**합니다 (Kotlin 관례). 라이선스 고지는 LICENSE 파일로.

## 커밋 규칙

- **커밋 메시지: 한국어**
- author/committer: `bbdyno <della.kimko@gmail.com>`
- `Co-Authored-By: Claude` 붙이지 않음
- 작업 단위별 분리

## 가민 통합 원칙

- **Connect IQ Android SDK (AAR)** 는 `libs/` 아래에 수동 드롭인 (gitignore됨)
- Garmin Connect Mobile 앱이 폰에 설치·워치 페어링되어 있어야 작동
- 메시지 프로토콜: `../HyroxSim-Garmin/docs/MESSAGE_PROTOCOL.md` 가 단일 진실 원본
- enum raw value는 iOS Swift enum 자동 camelCase 값과 **동일 문자열** 유지 (`menOpenSingle` 등)

## 도메인 원칙

- `core/domain`은 **AndroidX / 플랫폼 API 의존 금지** (순수 Kotlin)
- `WorkoutEngine`은 시간을 외부 주입 (`Instant` 파라미터), 내부에서 `Clock.systemUTC()` 직접 호출 금지
- 값 타입은 `data class`, `@JvmInline value class`, sealed class 적극 사용

## Wear OS 미지원

iOS의 `HyroxSimWatch`에 해당하는 안드로이드 워치 앱은 **만들지 않음**. 유일한 워치 통합 경로는 Garmin.

## 주의사항

- HealthConnect는 **기기/OS 지원 확인 필수** — 미지원 기기 fallback 처리
- GPS는 `FusedLocationProviderClient`. 백그라운드 위치는 현재 미사용 (배터리)
- Compose Navigation으로 단일 Activity + 다중 Composable 구조
- 로컬 DB 스키마를 바꾸면 반드시 Migration 을 같이 넣는다 (destructive fallback 은 일부러 뺐다 — 사용자 기록을 지우지 않는다)
- 글자 인식(ML Kit) 결과는 로그에 남기지 않는다 — 결과 화면에는 선수 이름이 있다
