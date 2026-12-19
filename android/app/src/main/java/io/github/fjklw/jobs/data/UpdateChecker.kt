package io.github.fjklw.jobs.data

import io.github.fjklw.jobs.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/** GitHub Releases 최신 버전 확인 — APK 로 배포하므로 앱이 직접 새 버전을 알려 준다 */
object UpdateChecker {
    @Serializable
    private data class Asset(val name: String = "", val browser_download_url: String = "")

    @Serializable
    private data class Release(val tag_name: String = "", val html_url: String = "", val assets: List<Asset> = emptyList())

    suspend fun fetch(): UpdateCache = withContext(Dispatchers.IO) {
        val r = AppJson.decodeFromString<Release>(httpGet(BuildConfig.RELEASES_API, "application/vnd.github+json"))
        val apk = r.assets.firstOrNull { it.name.endsWith(".apk") }?.browser_download_url ?: ""
        UpdateCache(System.currentTimeMillis(), r.tag_name, r.html_url, apk)
    }

    /** "v1.2.10" > "1.2.9" 같은 비교. 숫자가 아닌 부분은 무시 */
    fun isNewer(tag: String, current: String): Boolean {
        fun parts(s: String) = s.removePrefix("v").substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
        val a = parts(tag)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
