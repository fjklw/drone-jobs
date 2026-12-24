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

## 해외 채용 — `해외설정.txt` (앱 '해외' 탭)
해외 드론·방산·항공우주 회사의 **공식 채용 페이지**를 매일 읽어 `docs/jobs-global.json`을 만듭니다 (`python -m jobs.overseas`, 국내 수집 뒤 같은 Actions 에서 실행. 실패해도 국내 결과는 저장).
- 대상(2026-12 기준 25곳): Anduril·Helsing·Epirus·CHAOS·Mach·Alpine Eagle·Saronic·Picogrid(방산), Skydio·Zipline·Wing·Neros·Auterion·DroneShield·Unusual Machines·BRINC·Wingcopter·Elroy Air(드론), Hermeus·Vertical Aerospace·REGENT·Rocket Lab(항공우주), **중국** Autel Robotics(道通智能)·JOUAV(纵横股份)·AutoFlight(峰飞航空). Airbus(Workday)는 GitHub 서버에서 429로 막혀 꺼 둠
- 읽는 곳: Greenhouse·Lever·Ashby·Personio 공개 채용 API (Workday 회사는 검색어로 찾은 것만 — 수집기는 있으나 Actions 서버에서 막히는 경우가 많음). 중국은 飞书招聘(Feishu)·北森(zhiye.com) 채용 페이지 JSON — DJI·亿航·极飞가 쓰는 Moka 는 목록을 암호화해 두어 읽지 않음. 해외는 사람인 같은 검색 사이트가 없어 **목록에 적은 회사만** 나옵니다
- 회사 추가: 채용 페이지 주소를 보고 `[채용 사이트]`에 `회사 이름 = greenhouse:XXX` 식으로 한 줄 + `[분야]`의 `기업:`에 같은 이름. 큰 회사는 `이름*` (제목·부서에 검색어가 있는 공고만. 단 미국 밖 지사 공고는 모두)
- 공고마다 붙는 것: 근무 국가, **국적·보안인가 요건**(본문의 U.S. citizen/Person·security clearance·NV2·SC 등 문구를 찾아 `미국 국적·보안인가 필요` 식으로. `preferred`인 것은 뺌), 비자 후원 언급, 경력(제목의 Senior·Intern·资深·实习·校招 등). 중국 공고는 中国国籍 → 국적, 政审·涉密·保密资格 → 보안 요건(…优先 은 뺌). 제목은 중국어 그대로
- 앱 '해외' 탭: 기본은 **국적 요건 없음** 공고만, 나라 필터, 최신순부터(마감일이 없는 공고가 대부분이라 캘린더 없음). ☆·알림 조건은 국내 탭과 따로 저장. 새 공고 알림은 기본으로 요건 있는 공고를 뺌
- 요건 판정은 문구 자동 검색이라 틀릴 수 있음 → 지원 전 원문 확인. PC 바탕화면 달력(일정달력)에는 넣지 않음
- **자동 번역 (v0.4.2~)**: 해외 탭의 제목·본문을 휴대폰 안에서 한국어로 옮김 (Google ML Kit 기기 내 번역 — 키·요금 없음, 공고 내용이 번역 서버로 가지 않음)
  - 제목: 자주 쓰는 직무 낱말은 앱 안 용어집(`logic/TitleKo.kt`, 영어·중국어)으로 바로, 나머지는 기계 번역. 카드에 한국어 제목 + 아래 작게 원문. 검색·새 공고 알림도 한국어 제목으로
  - 본문: 공고를 누르면 각 채용 사이트 공개 API(`jobs-global.json` 의 `api` 값)에서 본문을 받아 번역. '원문 보기'로 전환
  - 언어 모델은 언어마다 약 30 MB, 처음 한 번 Wi-Fi 에서 자동으로 받음 (⚙ → 자동 번역 → '지금 받기'로 모바일 데이터도 가능). 영어·한국어는 항상, 중국어는 중국 공고가 있을 때, 독일어·프랑스어는 그 언어 제목이 10개 넘을 때만
  - 중국어는 영어를 거쳐 옮겨 어색할 수 있음 → 요건·조건은 원문으로 확인. ML Kit 때문에 release APK 가 약 30 MB (arm64·armv7 만 포함)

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
| `지원요령/` | 지원 요령집 원본 (마크다운). `공통_`·`분야_`·`직무_`·`회사_` 로 시작하는 파일 → `docs/guide.json` |
| `jobs/guide.py` | 요령집 변환 + 공고마다 맞는 회사 요령 찾기 (`jobs.json` 의 `guide`) |
| `jobs/advise.py` | 공고별 AI 준비 포인트 (Claude API) → `docs/advice.json` |
| `docs/` | 휴대폰 웹앱 (`jobs.json` 이 데이터) |
| `output/seen.json` | 공고별 처음 본 날 ('신규' 판정) |
| `output/notified.json` | 보낸 알림 기록 (중복 방지) |
| `android/` | 안드로이드 앱 (Kotlin + Compose, 박람회 앱과 같은 구조) |

PC에서는 `setup.bat` 한 번 → `run.bat` 으로 엑셀(`output/채용공고.xlsx`)을 만들 수 있습니다 (PC 실행은 알림을 보내지 않음).
같은 공고가 여러 곳에 있으면 회사 사이트 > 잡알리오 > 사람인 > 잡코리아 순으로 하나만 남기고, 나머지는 카드의 다른 링크로 보여 줍니다.

## 지원 요령 · AI 준비 포인트
- 앱에서 공고를 누르면 '지원 준비' 화면이 열린다: 원문 열기, 공고 요점, Claude에게 물어보기, 회사 전형·인재상, 직무·분야·경력 이직 공통 요령. 상단 📘 는 요령집 전체.
- **공고 요점** (API 키 필요 없음): 화면을 열 때 폰이 공고 본문을 받아 주요업무·자격요건·우대사항·전형절차와 공고에 나온 기술·규격(PX4, DO-178, CATIA …)만 뽑아 보여 준다. 저장하지 않는다. 사람인·한화·잡알리오 공고만(같은 공고가 그쪽에도 있으면 그걸 씀). 잡코리아는 본문 재가공 금지를 명시해 읽지 않는다. 규칙은 `android/.../logic/Extract.kt`.
- **Claude에게 맞춤 준비 물어보기** (API 키 필요 없음): 공고 요점과 '경력 이직 기준 스펙·포트폴리오·면접 정리' 질문을 Claude 앱으로 넘긴다(클립보드에도 복사, 앱이 없으면 claude.ai). 구독 안에서 쓰고, 이어서 내 경력을 적어 비교받는다.
- **요령집**은 `지원요령/` 의 마크다운을 고치면 다음 수집 때 반영된다. 형식은 `## 소제목`, `- 목록`, 문장만. 회사 파일 첫 줄은 `별칭: 이름1, 이름2`(공고의 회사명과 맞추는 데 씀), 둘째 줄은 `확인: 날짜`.
- **AI 준비 포인트** (선택, Claude API 키가 있을 때만)는 매일 수집 때 아직 분석하지 않은 공고를 신규 → 기업 목록 → 마감 임박 순으로 실행당 `ADVICE_MAX`건(기본 40)씩 분석한다.
  - 대상은 사람인·한화·잡알리오 공고. 잡코리아·잡플렉스(회사 채용 사이트)는 robots.txt 가 본문 수집을 막아 하지 않는다(요령집만 붙음).
  - 공고 원문은 저장하지 않고 요약만 `docs/advice.json` 에 남긴다. 목록에서 빠진 공고는 30일 뒤 지운다.
  - 켜기: Anthropic 콘솔(https://platform.claude.com)에서 API 키를 만들고 `gh secret set ANTHROPIC_API_KEY -R fjklw/drone-jobs` 로 등록. 키가 없으면 건너뛴다.
  - 모델·한도: 저장소 Settings → Secrets and variables → Actions → Variables 에 `ADVICE_MODEL`(기본 `claude-opus-5-5`, 저렴하게는 `claude-haiku-5-5`), `ADVICE_MAX`.
  - 비용 추정(공고 1건 입력 약 3천·출력 약 1.5천 토큰): Opus 5.5 약 $0.04/건, Haiku 5.5 약 $0.001/건. 실제 토큰·비용은 Actions 로그의 'AI 분석' 줄에 나온다.

## 안드로이드 앱
**v0.3.0 부터 박람회 일정과 합친 "일정달력"** 입니다. 위쪽 탭으로 `박람회 | 채용` 을 나눕니다. 앱 ID·서명키가 그대로라 기존 채용 앱에서 업데이트되고 ☆·알림 조건도 남습니다.
- 채용 탭: 마감일 캘린더가 기본 화면. 처음에는 관심 기업(`검색설정.txt` 의 기업·기관) 공고만 보이고 `전체` 로 바꾸면 기억함. 알림 조건에는 영향 없음
- 박람회 탭: `박람회일정` 앱의 코드를 `io.github.fjklw.expo` 패키지로 옮긴 것. 데이터는 `fjklw/exhibitation` 의 `docs/events.json`. 저장소(`expo_prefs`)·매일 확인 작업(`expo-daily-check`)은 채용과 따로
- 예전 박람회 앱의 ☆·관심 분야는 옮겨지지 않음 → 새 앱에서 다시 표시하고, 알림이 두 번 오지 않게 옛 앱은 삭제
- PC 바탕화면 달력은 `fjklw/schedule-calendar`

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
