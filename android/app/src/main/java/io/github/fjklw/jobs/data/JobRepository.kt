package io.github.fjklw.jobs.data

import io.github.fjklw.jobs.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** 공고 데이터: 공개 저장소의 jobs.json(해외는 jobs-global.json) 을 받아 filesDir 에 캐시. 네트워크가 안 되면 캐시를 씀. */
class JobRepository(filesDir: File, private val market: Market = Market.DOMESTIC) {
    private val cacheFile = File(filesDir, market.file)
    private val urls = listOf(BuildConfig.DATA_URL, BuildConfig.DATA_URL_FALLBACK)
        .map { it.substringBeforeLast('/') + "/" + market.file }

    suspend fun cached(): JobsFile? = withContext(Dispatchers.IO) {
        runCatching { AppJson.decodeFromString<JobsFile>(cacheFile.readText()) }.getOrNull()
    }

    /** 서버에서 새로 받아 캐시에 저장. 실패하면 예외. */
    suspend fun refresh(): JobsFile = withContext(Dispatchers.IO) {
        var last: Exception? = null
        for (url in urls) {
            try {
                val text = httpGet(url)
                val data = AppJson.decodeFromString<JobsFile>(text)
                if (data.jobs.isEmpty()) throw IOException("빈 데이터")
                val tmp = File(cacheFile.parentFile, "${market.file}.tmp")
                tmp.writeText(text)
                if (!tmp.renameTo(cacheFile)) { cacheFile.delete(); tmp.renameTo(cacheFile) }
                return@withContext data
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: IOException("데이터를 받지 못함")
    }
}

/**
 * 지원 요령집(guide.json)·AI 준비 포인트(advice.json): jobs.json 과 같은 곳에서 받아 캐시.
 * 둘 다 없어도 공고 목록은 동작해야 하므로 실패하면 캐시나 빈 값을 돌려준다.
 */
class GuideRepository(private val filesDir: File) {
    private fun urlOf(name: String) = BuildConfig.DATA_URL.substringBeforeLast('/') + "/" + name

    private suspend fun <T> load(name: String, network: Boolean, decode: (String) -> T): T? = withContext(Dispatchers.IO) {
        val cache = File(filesDir, name)
        if (network) {
            runCatching {
                val text = httpGet(urlOf(name))
                val v = decode(text)
                val tmp = File(filesDir, "$name.tmp")
                tmp.writeText(text)
                if (!tmp.renameTo(cache)) { cache.delete(); tmp.renameTo(cache) }
                return@withContext v
            }
        }
        runCatching { decode(cache.readText()) }.getOrNull()
    }

    suspend fun guide(network: Boolean): GuideFile? =
        load("guide.json", network) { AppJson.decodeFromString<GuideFile>(it) }

    suspend fun advice(network: Boolean): Map<String, Advice>? =
        load("advice.json", network) { AppJson.decodeFromString<Map<String, Advice>>(it) }
}

/** 짧은 GET 요청 (외부 라이브러리 없이). 200 이 아니면 IOException. */
internal fun httpGet(url: String, accept: String? = null): String {
    val conn = URL(url).openConnection() as HttpURLConnection
    try {
        conn.connectTimeout = 15_000
        conn.readTimeout = 20_000
        conn.useCaches = false
        conn.setRequestProperty("Cache-Control", "no-cache")
        if (accept != null) conn.setRequestProperty("Accept", accept)
        val code = conn.responseCode
        if (code != 200) throw IOException("HTTP $code")
        return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
        conn.disconnect()
    }
}
