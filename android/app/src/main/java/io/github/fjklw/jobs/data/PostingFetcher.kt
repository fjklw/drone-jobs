package io.github.fjklw.jobs.data

import io.github.fjklw.jobs.logic.Posting
import io.github.fjklw.jobs.logic.htmlToText
import io.github.fjklw.jobs.logic.parsePosting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/**
 * 상세 화면을 열 때 공고 본문을 폰이 직접 받아 요점만 뽑는다. 결과는 메모리에만 두고 저장하지 않는다.
 * 사용자가 공고를 여는 것과 같은 1회 요청이라 수집 서버를 거치지 않는다.
 */
class PostingFetcher {
    private val memo = ConcurrentHashMap<String, Posting>()

    suspend fun fetch(source: String, id: String): Posting = withContext(Dispatchers.IO) {
        val k = "$source:$id"
        memo[k]?.let { return@withContext it }
        val text = when (source) {
            "사람인" -> htmlToText(get("https://www.saramin.co.kr/zf_user/jobs/relay/view-detail?rec_idx=${enc(id)}&rec_seq=0"))
            "잡알리오" -> htmlToText(get("https://job.alio.go.kr/recruitview.do?idx=${enc(id)}")).let { t ->
                val i = t.indexOf("상세요강")
                if (i > 0) t.substring(i) else t
            }
            "한화" -> hanwha(id)
            else -> throw IOException("지원하지 않는 사이트")
        }
        parsePosting(text).also { memo[k] = it }
    }

    private fun hanwha(id: String): String {
        val body = """{"rtSeq":${id.toLongOrNull() ?: throw IOException("번호 오류")},"hidnKey":null,"langCd":"ko"}"""
        val raw = post("https://hwadm.hanwhain.com/new-backend/portal/api/rcRecruit/get-rcrt", body)
        val item = AppJson.parseToJsonElement(raw).jsonObject["data"]!!.jsonObject["item"]!!.jsonObject
        fun s(o: JsonObject, f: String) = runCatching { o[f]!!.jsonPrimitive.content }.getOrDefault("")
        return buildString {
            (item["unitDt"] as? JsonArray)?.forEach { u ->
                val o = u.jsonObject
                appendLine("[모집 단위] ${s(o, "ruNm")}")
                appendLine(htmlToText(s(o, "ruDtlJob")))
            }
            htmlToText(s(item, "rtMdeCont")).takeIf { it.isNotBlank() }?.let { appendLine(it) }   // 본문 (이미지뿐이면 빈 글자)
            s(item, "rtExmProc").takeIf { it.isNotBlank() }?.let { appendLine("[전형 절차]"); appendLine(htmlToText(it)) }
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 10_000
        readTimeout = 15_000
        setRequestProperty("User-Agent", UA)
        setRequestProperty("Accept-Language", "ko-KR,ko;q=0.9")
    }

    private fun read(c: HttpURLConnection): String = try {
        if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode}")
        c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally { c.disconnect() }

    private fun get(url: String) = read(open(url))

    private fun post(url: String, json: String): String {
        val c = open(url)
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Origin", "https://www.hanwhain.com")
        c.setRequestProperty("Referer", "https://www.hanwhain.com/")
        c.outputStream.use { it.write(json.toByteArray()) }
        return read(c)
    }

    private companion object {
        const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
    }
}
