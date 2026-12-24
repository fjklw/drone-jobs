package io.github.fjklw.jobs.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** docs/jobs.json — jobs/export_json.py 가 만듦. 필드는 추가만 하고 지우지 않는다(구버전 앱 호환). */
@Serializable
data class JobsFile(
    val schema: Int = 1,
    val updated: String = "",
    val today: String = "",
    val groups: List<String> = emptyList(),
    val roles: List<String> = emptyList(),
    val status: Map<String, String> = emptyMap(),
    val jobs: List<Job> = emptyList(),
)

@Serializable
data class Alt(val source: String = "", val url: String = "", val key: String = "")

@Serializable
data class Job(
    val key: String,
    val title: String,
    val company: String,
    val url: String = "",
    val source: String = "",
    val end: String = "",          // yyyy-MM-dd, "" = 상시·채용 시 마감
    val endText: String = "",
    val posted: String = "",
    val first: String = "",        // 수집기가 처음 본 날
    val isNew: Boolean = false,
    val career: String = "",
    val edu: String = "",
    val location: String = "",
    val empType: String = "",
    val groups: List<String> = emptyList(),
    val roles: List<String> = emptyList(),
    val matchedBy: String = "",
    val alt: List<Alt> = emptyList(),
    val guide: String = "",        // 회사 지원 요령 이름 (GuideFile.companies[].name), "" = 없음
    // 해외 공고만 (docs/jobs-global.json, jobs/overseas.py)
    val countries: List<String> = emptyList(),   // 근무 국가 (한글). '원격' 포함 가능
    val restrict: String = "",     // 국적·보안인가 요건 (예: "미국 국적·보안인가 필요"), "" = 본문에 없음
    val visa: String = "",         // 비자 후원: "지원" / "안 함" / "" (언급 없음)
    val api: String = "",          // 본문을 받을 곳 "종류:회사:공고번호" (상세 화면 번역용)
)

/** 국내 채용 / 해외 채용 — 데이터 파일·저장 설정·화면 문구가 다름 */
enum class Market(val file: String, val prefix: String, val title: String) {
    DOMESTIC("jobs.json", "", "드론·방산 채용"),
    GLOBAL("jobs-global.json", "g.", "해외 드론·방산 채용");

    val global get() = this == GLOBAL
}

/** docs/guide.json — jobs/guide.py 가 지원요령 폴더의 md 파일 로 만듦 */
@Serializable
data class GuideFile(
    val schema: Int = 1,
    val common: List<GuideSection> = emptyList(),
    val groups: Map<String, String> = emptyMap(),
    val roles: Map<String, String> = emptyMap(),
    val companies: List<CompanyGuide> = emptyList(),
) {
    fun company(name: String): CompanyGuide? = companies.firstOrNull { it.name == name }

    /** 수집기가 붙인 guide 이름으로 찾고, 없으면(★ 사본 등) 회사 이름이 별칭과 정확히 같은지로 찾는다 */
    fun companyFor(j: Job): CompanyGuide? = company(j.guide) ?: normCompany(j.company).let { c ->
        if (c.isEmpty()) null else companies.firstOrNull { g -> g.names.any { normCompany(it) == c } }
    }
}

@Serializable
data class GuideSection(val title: String = "", val text: String = "")

@Serializable
data class CompanyGuide(
    val name: String = "",
    val names: List<String> = emptyList(),
    val checked: String = "",
    val text: String = "",
)

/** docs/advice.json 의 값 — jobs/advise.py 가 공고 본문을 AI 로 요약한 '준비 포인트' */
@Serializable
data class Advice(
    val summary: String = "",
    val must: List<String> = emptyList(),
    val plus: List<String> = emptyList(),
    val pitch: List<String> = emptyList(),
    val portfolio: List<String> = emptyList(),
    val interview: List<String> = emptyList(),
    val caution: List<String> = emptyList(),
    val note: String = "",          // 분석하지 못한 이유 (이미지 공고 등)
    val model: String = "",
    val date: String = "",
)

/** 회사 이름 비교용: (주)·주식회사·공백 제거, 소문자 (jobs/config.py norm_company 의 간단판) */
fun normCompany(s: String): String =
    s.replace(Regex("""\(주\)|㈜|주식회사|\(유\)|\(재\)|재단법인|사단법인|\s+"""), "").lowercase()

/** ☆ 할 때 저장해 두는 사본 — 나중에 목록에서 사라져도 ★ 화면·마감 알림에 쓰임 (docs/app.js snap() 과 같음) */
@Serializable
data class Snapshot(
    val title: String,
    val company: String,
    val end: String = "",
    val endText: String = "",
    val url: String = "",
) {
    fun toJob(key: String) = Job(key = key, title = title, company = company, end = end, endText = endText, url = url)
}

fun Job.snapshot() = Snapshot(title, company, end, endText, url)

val AppJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}
