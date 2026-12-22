package io.github.fjklw.expo.data

import io.github.fjklw.jobs.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** 일정 데이터: 공개 저장소의 events.json 을 받아 filesDir 에 캐시. 네트워크가 안 되면 캐시를 씀. */
class EventRepository(filesDir: File) {
    private val cacheFile = File(filesDir, "events.json")

    suspend fun cached(): EventsFile? = withContext(Dispatchers.IO) {
        runCatching { AppJson.decodeFromString<EventsFile>(cacheFile.readText()) }.getOrNull()
    }

    /** 서버에서 새로 받아 캐시에 저장. 실패하면 예외. */
    suspend fun refresh(): EventsFile = withContext(Dispatchers.IO) {
        var last: Exception? = null
        for (url in listOf(BuildConfig.EXPO_DATA_URL, BuildConfig.EXPO_DATA_URL_FALLBACK)) {
            try {
                val text = httpGet(url)
                val data = AppJson.decodeFromString<EventsFile>(text)
                if (data.events.isEmpty()) throw IOException("빈 데이터")
                val tmp = File(cacheFile.parentFile, "events.json.tmp")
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
