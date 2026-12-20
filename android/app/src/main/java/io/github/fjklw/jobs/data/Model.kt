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
)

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
