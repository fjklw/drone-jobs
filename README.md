# 드론·방산 채용 알림 — 수집 매크로 + 휴대폰 앱

드론·방산·항공우주 업체와 국방·항공 공공기관의 공개 채용 공고를 매일 모아 휴대폰으로 알려 줍니다.
구조는 `박람회일정`과 같습니다 (GitHub Actions 수집 → `docs/jobs.json` → 웹앱·안드로이드 앱·ntfy 알림).

| 무엇 | 어디서 |
|---|---|
| 사람인·잡코리아 | `검색설정.txt`의 검색어·기업 이름으로 검색 (제목·회사명에 검색어가 있거나 기업 목록의 회사인 공고만) |
| 잡알리오 (공공기관) | 국방과학연구소·한국항공우주연구원·국방기술품질원 등 + 제목에 드론·국방 등이 들어간 공공기관 공고 |
| 회사 채용 사이트 | 한화인(한화에어로스페이스·한화시스템 방산·한화오션·㈜한화 글로벌부문), KAI·현대로템·LIG D&A·대한항공(잡플렉스) |

- **갱신**: GitHub Actions가 매일 08:40(KST) 무렵 수집 (`.github/workflows/update.yml`, 약 5분. GitHub 사정으로 1~3시간 늦을 때가 있음). 어느 사이트가 접속을 막으면 그날은 그 사이트를 건너뛰고 지난 목록을 유지
- **알림**
  - 안드로이드 앱: 앱이 매일 10시 무렵 직접 확인해 알림 (토큰·ntfy 불필요). ⚙에서 분야·직무·단어·신입 가능 조건
  - 웹앱 + ntfy: 새 공고 묶음 알림 + ☆ 공고 마감 3일 전 알림 (`prefs.json` 조건, 없으면 새 공고 전부)
- **첫 실행**은 지금 있는 공고를 모두 '본 것'으로 기록하고 알리지 않음. 다음 날부터 새로 올라온 것만 '신규'

## 검색 대상 바꾸기 — `검색설정.txt`
- `[분야: 이름]` 아래 `검색어:`, `기업:`, `기관:` (쉼표로 여러 개). 기업은 `정식이름 / 다른이름` 별칭 가능
- 기업 이름 끝에 `*` → 그 회사 공고 중 검색어가 들어간 것만 (예: `대한항공*` → 항공우주·무인기 관련만)
- `[무시]`: 검색어가 다른 낱말 속에 들어 있어 잘못 걸릴 때 (예: '한국방송'의 '국방', '트레이더'의 '레이더')
- `[제외]`: 제목·회사명에 있으면 버림 / `[직무]`: 직무 태그 규칙
- 고친 뒤 push 하면 다음 갱신부터 반영. 회사 채용 사이트를 늘리려면 `jobs/sources/recruiter.py`의 `SITES`(잡플렉스 사용 회사)에 한 줄 추가

## 처음 한 번 설정
1. **Pages**: 저장소 Settings → Pages → `Deploy from a branch`, `main` / `/docs` → 웹앱 주소 `https://<아이디>.github.io/<저장소>/`
2. **알림 토픽**: Secrets → `NTFY_TOPIC` (남이 추측하기 어려운 이름). 휴대폰 ntfy 앱에서 그 토픽 구독
3. **(웹앱에서 조건·☆ 저장 시) 토큰**: Fine-grained token, 이 저장소만, Contents 읽기·쓰기 → 웹앱 ⚙에 붙여넣기
4. **안드로이드 앱**: Releases 에서 `drone-jobs-vX.Y.Z.apk` 받아 설치 (설치 방법은 박람회 앱과 같음)

## 파일
| 경로 | 내용 |
|---|---|
| `jobs/main.py` | 전체 실행 (수집 → 분류 → 중복 합치기 → 신규 판정 → 저장 → 알림) |
| `jobs/sources/` | 수집기: `saramin`, `jobkorea`, `alio`, `hanwha`, `recruiter` |
| `jobs/config.py` | `검색설정.txt` 읽기 + 분야·직무 판정 |
| `jobs/notify.py` | ntfy 알림. `python -m jobs.notify --dry-run` 으로 미리보기 |
| `tests/` | 분류·날짜·알림 규칙 테스트 (`python -m unittest discover -s tests -t .`, push 때 Actions 가 실행) |
| `docs/` | 휴대폰 웹앱 (`jobs.json` 이 데이터) |
| `output/seen.json` | 공고별 처음 본 날 ('신규' 판정) |
| `output/notified.json` | 보낸 알림 기록 (중복 방지) |
| `android/` | 안드로이드 앱 (Kotlin + Compose, 박람회 앱과 같은 구조) |

PC에서는 `setup.bat` 한 번 → `run.bat` 으로 엑셀(`output/채용공고.xlsx`)을 만들 수 있습니다 (PC 실행은 알림을 보내지 않음).
같은 공고가 여러 곳에 있으면 회사 사이트 > 잡알리오 > 사람인 > 잡코리아 순으로 하나만 남기고, 나머지는 카드의 다른 링크로 보여 줍니다.

## 안드로이드 앱
- 개발: Android Studio 로 `android/` 열기. 명령줄은 `cd android` → `gradlew.bat testDebugUnitTest assembleDebug`
  (JAVA_HOME 이 없으면 `C:\Program Files\Android\Android Studio\jbr`)
- 알림 판단: `logic/NotificationPlanner.kt` (= `jobs/notify.py` 의 앱 버전), 단위 테스트 `app/src/test/`
- 데이터 저장소 주소는 `app/build.gradle.kts` 맨 위 `REPO`
- 배포: `git tag v0.1.0 && git push origin v0.1.0` → Actions 가 서명된 APK·AAB 를 Releases 에 올림
  (서명키 Secrets `KEYSTORE_BASE64`·`KEYSTORE_PASSWORD`·`KEY_ALIAS`·`KEY_PASSWORD` 필요 — `android/tools/make-keystore.ps1`)
- `jobs.json` 형식은 **필드 추가만** (구버전 앱 호환). 바꿀 땐 `schema` 를 올리고 앱도 같이 고칠 것

## 알아 둘 점
- 수집 사이트가 화면을 바꾸면 그 수집기만 실패하고 나머지는 계속 돕니다. 앱 ⚙ / 웹앱 하단 '수집 현황'에 실패가 표시됨
- 풍산은 자체 채용 사이트가 외부 접속을 막고 있어 사람인 공고로만 수집
- 잡코리아 검색 결과는 관련도순 40건까지라, 아주 넓은 검색어는 일부만 잡힐 수 있음
- 지원 전에는 항상 원문 공고에서 마감일·자격 요건을 확인
