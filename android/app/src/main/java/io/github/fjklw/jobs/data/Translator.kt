package io.github.fjklw.jobs.data

import android.content.Context
import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import io.github.fjklw.jobs.logic.glossaryTitle
import io.github.fjklw.jobs.logic.sourceLang
import io.github.fjklw.jobs.logic.splitLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job as CJob
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * 해외 공고 한국어 번역 — Google ML Kit 기기 안 번역 (인터넷·API 키 없이 폰에서. 언어 모델만 처음 한 번 받음, 언어마다 약 30MB).
 * - 제목: 목록을 받으면 뒤에서 차례로 번역해 filesDir/translations.json 에 모아 둔다 (원문 → 한국어)
 * - 본문: 상세 화면을 열 때 줄마다 번역 (저장 안 함)
 * 기계 번역이라 어색할 수 있어 화면에는 원문을 같이 보인다.
 */
class Translator(context: Context) {
    private val app = context.applicationContext
    private val sp = app.getSharedPreferences("translate", Context.MODE_PRIVATE)
    private val file = File(app.filesDir, "translations.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val lock = Mutex()
    private val clients = HashMap<String, com.google.mlkit.nl.translate.Translator>()

    data class Status(
        val enabled: Boolean = true,
        val models: Set<String> = emptySet(),   // 받아 둔 언어 (ko·en·zh·de·fr)
        val downloading: Boolean = false,
        val waitingWifi: Boolean = false,       // 자동 받기는 Wi-Fi 에서만
        val done: Int = 0,                      // 이번 목록 제목 번역 진행
        val total: Int = 0,
        val error: String? = null,
    ) {
        val ready get() = "ko" in models && "en" in models
    }

    private val _status = MutableStateFlow(Status(enabled = sp.getBoolean("enabled", true)))
    val status: StateFlow<Status> = _status.asStateFlow()

    private val _titles = MutableStateFlow<Map<String, String>>(emptyMap())
    /** 원문 제목 → 한국어 */
    val titles: StateFlow<Map<String, String>> = _titles.asStateFlow()

    private val loaded = kotlinx.coroutines.CompletableDeferred<Unit>()
    private var titleJob: CJob? = null
    private var pending: List<String> = emptyList()

    init {
        scope.launch {
            _titles.value = load()
            loaded.complete(Unit)
            refreshModels()
        }
    }

    /** 저장된 제목 번역 (알림용 — 파일을 다 읽은 뒤). 꺼져 있으면 빈 것 */
    suspend fun savedTitles(): Map<String, String> {
        loaded.await()
        return if (_status.value.enabled) _titles.value else emptyMap()
    }

    fun setEnabled(on: Boolean) {
        sp.edit().putBoolean("enabled", on).apply()
        _status.update { it.copy(enabled = on) }
        if (on && pending.isNotEmpty()) translateTitles(pending)
    }

    /** 받아 둔 언어 모델 다시 확인 */
    suspend fun refreshModels() {
        val got = runCatching {
            RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java).await().map { it.language }.toSet()
        }.getOrDefault(emptySet())
        _status.update { it.copy(models = got) }
    }

    /**
     * 필요한 언어 모델 받기. wifiOnly 면 Wi-Fi 가 될 때까지 기다린다 (ML Kit 이 알아서).
     * @return 다 받았으면 true
     */
    suspend fun download(langs: Set<String>, wifiOnly: Boolean): Boolean {
        val need = langs + "ko" - _status.value.models
        if (need.isEmpty()) return true
        _status.update { it.copy(downloading = true, waitingWifi = wifiOnly, error = null) }
        return try {
            val cond = DownloadConditions.Builder().apply { if (wifiOnly) requireWifi() }.build()
            for (l in (langs - "ko").ifEmpty { setOf("en") }) client(l).downloadModelIfNeeded(cond).await()
            refreshModels()
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("Translator", "model download failed (wifiOnly=$wifiOnly)", e)
            // Wi-Fi 조건으로 받다가 실패한 것은 '기다리는 중'으로 둔다 (설정의 '지금 받기'로 바로 받을 수 있음)
            _status.update {
                if (wifiOnly) it.copy(waitingWifi = true)
                else it.copy(error = "번역 모델을 받지 못했습니다: ${e.message ?: e.javaClass.simpleName}")
            }
            false
        } finally {
            _status.update { it.copy(downloading = false, waitingWifi = it.waitingWifi && "ko" !in it.models) }
        }
    }

    /** 한 줄 번역. 꺼져 있거나 모델이 없거나 한국어면 null */
    suspend fun translate(text: String): String? {
        val st = _status.value
        if (!st.enabled) return null
        val lang = sourceLang(text) ?: return null
        if (lang !in st.models || "ko" !in st.models) return null
        return lock.withLock {
            runCatching { client(lang).translate(text).await() }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        }
    }

    /** 제목 하나: 용어집으로 되면 그것, 아니면 직급 낱말만 용어집 + 나머지 기계 번역. 못 하면 null */
    suspend fun translateTitle(title: String): String? {
        glossaryTitle(title)?.let { return it }
        val (level, rest) = splitLevel(title)
        val body = translate(rest) ?: return null
        return if (level != null) "$level $body" else body
    }

    /**
     * 이 목록에 필요한 언어 모델. 영어는 늘, 중국어는 한 건이라도 있으면, 독일어·프랑스어는 10건 이상일 때만
     * (몇 건 때문에 30MB 씩 더 받지 않게 — 그런 제목은 원문 그대로)
     */
    fun langsFor(texts: Collection<String>): Set<String> {
        val n = texts.mapNotNull { sourceLang(it) }.groupingBy { it }.eachCount()
        return buildSet {
            add("en")
            if ((n["zh"] ?: 0) > 0) add("zh")
            if ((n["de"] ?: 0) >= 10) add("de")
            if ((n["fr"] ?: 0) >= 10) add("fr")
        }
    }

    /**
     * 목록 제목을 뒤에서 차례로 번역 (이미 번역한 것은 건너뜀). 순서 = 화면에 먼저 보이는 순.
     * 모델이 없으면 Wi-Fi 에서 받은 뒤 시작한다.
     */
    fun translateTitles(order: List<String>) {
        pending = order
        if (!_status.value.enabled) return
        titleJob?.cancel()
        titleJob = scope.launch {
            // 1) 용어집으로 되는 제목은 모델 없이 바로 (전에 기계 번역해 둔 것도 용어집이 우선)
            val gl = order.distinct().mapNotNull { t -> glossaryTitle(t)?.let { t to it } }.toMap()
            if (gl.isNotEmpty()) _titles.update { it + gl }
            // 2) 나머지는 언어 모델을 받은 뒤 기계 번역
            val langs = langsFor(order.filter { it !in _titles.value })
            if (!download(langs, wifiOnly = true)) { save(order.toSet()); return@launch }
            val known = _titles.value
            val todo = order.distinct().filter { it !in known && sourceLang(it) in langs }
            _status.update { it.copy(done = 0, total = todo.size) }
            val fresh = HashMap<String, String>()
            todo.forEachIndexed { i, t ->
                if (!_status.value.enabled) return@launch
                translateTitle(t)?.let { fresh[t] = it }
                if ((i + 1) % 25 == 0 || i == todo.lastIndex) {
                    _titles.update { it + fresh }
                    fresh.clear()
                    _status.update { it.copy(done = i + 1) }
                }
                if ((i + 1) % 300 == 0) save(order.toSet())
            }
            save(order.toSet())
        }
    }

    /** 모델을 지금 받기 (모바일 데이터 포함). 받은 뒤 제목 번역 다시 시작 */
    fun downloadNow() {
        scope.launch {
            val langs = langsFor(pending.filter { it !in _titles.value })
            titleJob?.cancel()
            if (download(langs, wifiOnly = false) && pending.isNotEmpty()) translateTitles(pending)
        }
    }

    private fun client(lang: String) = clients.getOrPut(lang) {
        Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.fromLanguageTag(lang) ?: TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.KOREAN)
                .build()
        )
    }

    private val mapSer = MapSerializer(String.serializer(), String.serializer())

    private suspend fun load(): Map<String, String> = withContext(Dispatchers.IO) {
        runCatching { AppJson.decodeFromString(mapSer, file.readText()) }.getOrDefault(emptyMap())
    }

    /** 지금 목록에 없는 제목은 버리고 저장 (파일이 끝없이 커지지 않게) */
    private suspend fun save(keep: Set<String>) = withContext(Dispatchers.IO) {
        val m = _titles.value.filterKeys { it in keep }
        runCatching {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(AppJson.encodeToString(mapSer, m))
            tmp.renameTo(file) || run { file.delete(); tmp.renameTo(file) }
        }
    }
}

/** Google Task → 코루틴 */
suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
    addOnCanceledListener { c.cancel() }
}
