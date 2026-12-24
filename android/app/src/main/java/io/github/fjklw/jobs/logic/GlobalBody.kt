package io.github.fjklw.jobs.logic

import io.github.fjklw.jobs.data.AppJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/*
 * 해외 공고 본문: 수집기가 적어 둔 Job.api("종류:회사:공고번호")로 회사 채용 페이지가 공개하는 JSON 을 폰이 받아
 * 줄 목록으로 만든다 (받는 일은 data/PostingFetcher.globalBody). 여기 함수들은 받은 글 → 줄 목록만 한다.
 */

/** "greenhouse:anduril:123" → ("greenhouse", "anduril", "123"). 회사 자리에 ':' 가 없다고 본다 */
data class ApiRef(val kind: String, val org: String, val id: String)

fun parseApi(api: String): ApiRef? {
    val p = api.split(':', limit = 3)
    return if (p.size == 3 && p.all { it.isNotBlank() }) ApiRef(p[0], p[1], p[2]) else null
}

const val MAX_BODY_LINES = 160

private fun JsonElement?.str(): String = (this as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
private fun JsonElement?.obj(): JsonObject? = this as? JsonObject

/** HTML 이 한 번 더 escape 된 경우(Greenhouse)까지 풀어서 줄 목록 */
fun htmlLines(html: String): List<String> {
    val once = if (html.contains("&lt;")) unescape(html) else html
    return htmlToText(once).lines().map { it.trim() }.filter { it.isNotEmpty() }
}

private fun unescape(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
    .replace("&#39;", "'").replace("&nbsp;", " ").replace("&amp;", "&")

private fun textLines(s: String) = s.lines().map { it.trim() }.filter { it.isNotEmpty() }

/** boards-api.greenhouse.io/v1/boards/{org}/jobs/{id} */
fun greenhouseBody(json: String): List<String> =
    htmlLines(AppJson.parseToJsonElement(json).jsonObject["content"].str())

/** api.lever.co/v0/postings/{org}/{id} */
fun leverBody(json: String): List<String> {
    val o = AppJson.parseToJsonElement(json).jsonObject
    return buildList {
        addAll(textLines(o["descriptionPlain"].str()))
        (o["lists"] as? JsonArray)?.forEach { l ->
            val lo = l.obj() ?: return@forEach
            lo["text"].str().trim().takeIf { it.isNotEmpty() }?.let { add(it) }
            addAll(htmlLines(lo["content"].str()).map { "• $it" })
        }
        addAll(textLines(o["additionalPlain"].str()))
    }
}

/** jobs.ashbyhq.com 공고 화면이 쓰는 ApiJobPosting 응답 */
fun ashbyBody(json: String): List<String> {
    val p = AppJson.parseToJsonElement(json).jsonObject["data"].obj()?.get("jobPosting").obj() ?: return emptyList()
    return htmlLines(p["descriptionHtml"].str())
}

/** {host}/api/v1/job/posts/{id} (飞书招聘) */
fun feishuBody(json: String): List<String> {
    val d = AppJson.parseToJsonElement(json).jsonObject["data"].obj()?.get("job_post_detail").obj() ?: return emptyList()
    return textLines(d["description"].str()) + textLines(d["requirement"].str())
}

/** {org}.zhiye.com 공고 목록 응답에서 Id 가 같은 것 (北森). 없으면 null */
fun zhiyeBody(json: String, id: String): List<String>? {
    val rows = AppJson.parseToJsonElement(json).jsonObject["Data"] as? JsonArray ?: return null
    val x = rows.firstOrNull { it.obj()?.get("Id").str() == id }?.obj() ?: return null
    return textLines(x["Duty"].str()) + textLines(x["Require"].str())
}

/** {org}.jobs.personio.de/xml 에서 id 가 같은 공고 */
fun personioBody(xml: String, id: String): List<String>? {
    val f = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false; setExpandEntityReferences(false) }
    val doc = f.newDocumentBuilder().parse(xml.byteInputStream(Charsets.UTF_8))
    val positions = doc.getElementsByTagName("position")
    for (i in 0 until positions.length) {
        val p = positions.item(i) as Element
        val pid = p.getElementsByTagName("id").item(0)?.textContent?.trim()
        if (pid != id) continue
        val descs = p.getElementsByTagName("jobDescription")
        return buildList {
            for (k in 0 until descs.length) {
                val d = descs.item(k) as Element
                d.getElementsByTagName("name").item(0)?.textContent?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
                addAll(htmlLines(d.getElementsByTagName("value").item(0)?.textContent.orEmpty()))
            }
        }
    }
    return null
}

// ---------------------------------------------------------------- 번역할 언어
/** ML Kit 언어 코드: 한자(한글 없음) → zh, 독일어 표시 → de, 프랑스어 표시 → fr, 그 밖은 en. 한글이 있으면 null (번역 안 함) */
fun sourceLang(text: String): String? {
    if (text.isBlank() || text.any { it in '가'..'힣' }) return null
    if (text.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }) return "zh"
    val low = text.lowercase()
    if (GERMAN.containsMatchIn(low)) return "de"
    if (FRENCH.containsMatchIn(low)) return "fr"
    return "en"
}

private val GERMAN = Regex("""[äöüß]|\(m/w/d\)|\(w/m/d\)|\(m/f/d\)|\b(und|für|mit|werkstudent|praktikum|ingenieur|entwickler|stellvertretende?r?|leiter(in)?)\b""")
private val FRENCH = Regex("""\b(ingénieur|stagiaire|responsable|chargée?|développeur|alternance|et des|pour la)\b|[éèêàç]""")

/** 상세 화면에 보일 본문 길이 제한 */
fun List<String>.capped(): List<String> = if (size > MAX_BODY_LINES) take(MAX_BODY_LINES) + "…(이하 생략 — 원문에서 확인)" else this
