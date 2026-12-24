package io.github.fjklw.jobs.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.fjklw.jobs.BuildConfig
import io.github.fjklw.jobs.JobsApp
import io.github.fjklw.jobs.data.Advice
import io.github.fjklw.jobs.data.GuideFile
import io.github.fjklw.jobs.data.Job
import io.github.fjklw.jobs.logic.Posting
import io.github.fjklw.jobs.logic.extractTarget
import io.github.fjklw.jobs.data.JobsFile
import io.github.fjklw.jobs.data.Market
import io.github.fjklw.jobs.data.UpdateCache
import io.github.fjklw.jobs.data.UpdateChecker
import io.github.fjklw.jobs.data.Translator
import io.github.fjklw.jobs.data.UserPrefs
import io.github.fjklw.jobs.logic.latestFirst
import io.github.fjklw.jobs.logic.AlertRule
import io.github.fjklw.jobs.logic.Filter
import io.github.fjklw.jobs.logic.isPast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

/** 앱 위쪽 탭 */
enum class Tab(val label: String) { EXPO("박람회"), JOBS("채용"), GLOBAL("해외") }

enum class View(val label: String, val icon: String) {
    CAL("캘린더", "📅"), LATEST("최신순", "☰"), DEADLINE("마감순", "⏳"), GROUP("분야별", "🏷"), STAR("관심", "★")
}

data class DataState(
    val file: JobsFile? = null,
    val all: Map<String, Job> = emptyMap(),   // 지난 것 포함 (★ 화면용)
    val live: List<Job> = emptyList(),        // 마감 안 지난 것
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
)

data class UiState(
    val view: View = View.CAL,
    val filter: Filter = Filter(interestOnly = true),
    val month: YearMonth = YearMonth.now(),
    val selected: LocalDate = LocalDate.now(),
    val settings: Boolean = false,
    val detail: String? = null,     // 열어 본 공고 key (상세 화면)
    val guide: Boolean = false,     // 요령집 화면
)

/**
 * 채용 탭 화면 상태. 국내(DOMESTIC)와 해외(GLOBAL) 탭이 각자 하나씩 쓴다 — 데이터 파일·☆·알림 조건이 따로.
 * 위쪽 탭 선택과 업데이트 확인은 국내 쪽 하나만 맡는다.
 */
open class AppViewModel(app: Application, val market: Market) : AndroidViewModel(app) {
    constructor(app: Application) : this(app, Market.DOMESTIC)

    private val c = (app as JobsApp).container
    private val store = c.prefs(market)
    private val repo = c.jobs(market)
    val today: String = LocalDate.now().toString()

    /** 아래쪽 보기 단추. 해외 공고는 대부분 마감일이 없어 캘린더를 빼고 최신순부터 */
    val views: List<View> = if (market.global) View.entries - View.CAL else View.entries.toList()

    private val _data = MutableStateFlow(DataState())
    val data: StateFlow<DataState> = _data.asStateFlow()

    private val _ui = MutableStateFlow(
        if (market.global) UiState(view = View.LATEST, filter = Filter(openOnly = true)) else UiState()
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val _guide = MutableStateFlow<GuideFile?>(null)
    val guide: StateFlow<GuideFile?> = _guide.asStateFlow()
    private val _advice = MutableStateFlow<Map<String, Advice>>(emptyMap())
    val advice: StateFlow<Map<String, Advice>> = _advice.asStateFlow()

    val prefs: StateFlow<UserPrefs> = store.prefs.stateIn(viewModelScope, SharingStarted.Eagerly, UserPrefs())

    /** 새 버전이 있으면 그 정보, 없으면 null */
    val update: StateFlow<UpdateCache?> = c.prefs.update
        .map { u -> u.takeIf { it.tag.isNotEmpty() && UpdateChecker.isNewer(it.tag, BuildConfig.VERSION_NAME) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** 저장된 탭을 읽기 전에는 null (다른 탭이 잠깐 비치지 않게) */
    private val _tab = MutableStateFlow<Tab?>(null)
    val tab: StateFlow<Tab?> = _tab.asStateFlow()
    private var fromNotice = false     // 알림으로 열었으면 저장된 '관심 기업만'을 덮어쓰지 않는다

    init {
        viewModelScope.launch {
            if (market.global) {
                val open = store.openOnly()
                if (!fromNotice) _ui.update { it.copy(filter = it.filter.copy(openOnly = open)) }
                return@launch
            }
            val on = store.interestOnly()
            if (!fromNotice) _ui.update { it.copy(filter = it.filter.copy(interestOnly = on)) }
            val saved = Tab.entries.firstOrNull { it.name == store.tab() } ?: Tab.JOBS
            _tab.compareAndSet(null, saved)
        }
        viewModelScope.launch {
            repo.cached()?.let { setFile(it) }
            c.guide.guide(network = false)?.let { _guide.value = it }
            if (!market.global) c.guide.advice(network = false)?.let { _advice.value = it }
            refresh()
        }
        if (!market.global) viewModelScope.launch { checkUpdate(force = false) }
    }

    private fun setFile(f: JobsFile) {
        _data.update {
            it.copy(file = f, all = f.jobs.associateBy { j -> j.key }, live = f.jobs.filter { j -> !j.isPast(today) },
                loading = false)
        }
        // 해외: 제목을 화면 순서(최신순)대로 뒤에서 번역
        if (market.global) c.translator.translateTitles(_data.value.live.latestFirst().map { it.title })
    }

    // ---------------------------------------------------------------- 번역 (해외 탭만)
    /** 원문 제목 → 한국어. 국내 탭은 늘 빈 것 */
    val titlesKo: StateFlow<Map<String, String>> =
        if (market.global) c.translator.titles.combine(c.translator.status) { m, s -> if (s.enabled) m else emptyMap() }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
        else MutableStateFlow(emptyMap())
    val translateStatus: StateFlow<Translator.Status> = c.translator.status

    /** 해외 공고 본문 줄 목록 (회사 채용 페이지에서). 받을 곳을 모르면 null, 실패하면 예외 */
    suspend fun globalBody(j: Job): List<String>? = if (j.api.isEmpty()) null else c.posting.globalBody(j.api)
    suspend fun translate(text: String): String? = c.translator.translate(text)
    fun setTranslate(on: Boolean) = c.translator.setEnabled(on)
    fun downloadModels() = c.translator.downloadNow()

    fun refresh() {
        viewModelScope.launch {
            _data.update { it.copy(refreshing = true) }
            try {
                val f = repo.refresh()
                setFile(f)
                store.seedIfNeeded(f.jobs.map { it.key }, today)
                _data.update { it.copy(error = null) }
                // 요령집·AI 분석은 없어도 목록은 보이도록 따로, 실패는 조용히
                c.guide.guide(network = true)?.let { _guide.value = it }
                if (!market.global) c.guide.advice(network = true)?.let { _advice.value = it }
            } catch (e: Exception) {
                _data.update {
                    it.copy(error = if (it.file == null) "공고를 불러오지 못했습니다. 인터넷 연결을 확인하세요."
                                    else "새 공고를 받지 못해 저장된 목록을 보여 줍니다.")
                }
            } finally {
                _data.update { it.copy(refreshing = false, loading = false) }
            }
        }
    }

    /** 최신 릴리스 정보 (하루 한 번만 실제 조회). 실패하면 null */
    suspend fun checkUpdate(force: Boolean): UpdateCache? {
        val last = c.prefs.update.first()
        if (!force && System.currentTimeMillis() - last.checkedAt < 24 * 3600_000L) return last
        return runCatching { UpdateChecker.fetch().also { c.prefs.saveUpdate(it) } }.getOrNull()
    }

    fun toggleStar(j: Job) = viewModelScope.launch { store.toggleStar(j) }
    fun removeStar(key: String) = viewModelScope.launch { store.removeStar(key) }
    fun setAlert(a: AlertRule) = viewModelScope.launch { store.setAlert(a) }
    fun setNotifAsked() = viewModelScope.launch { store.setNotifAsked() }
    fun debugForget(n: Int) = viewModelScope.launch {
        val rule = prefs.value.alert
        store.debugForget(_data.value.live.filter { rule.matches(it) }.take(n).map { it.key })
    }

    fun setView(v: View) = _ui.update { it.copy(view = v) }
    fun showSettings(show: Boolean) = _ui.update { it.copy(settings = show) }
    fun openDetail(key: String?) = _ui.update { it.copy(detail = key) }

    /** 상세 화면의 '공고 요점': 폰이 본문을 받아 뽑는다. 앱이 읽지 않는 사이트면 null, 실패하면 예외 */
    suspend fun posting(j: Job): Posting? {
        val (src, id) = j.extractTarget() ?: return null
        return c.posting.fetch(src, id)
    }
    fun showGuide(show: Boolean) = _ui.update { it.copy(guide = show) }
    fun setFilter(f: Filter) {
        if (f.interestOnly != _ui.value.filter.interestOnly) viewModelScope.launch { store.setInterestOnly(f.interestOnly) }
        if (f.openOnly != _ui.value.filter.openOnly) viewModelScope.launch { store.setOpenOnly(f.openOnly) }
        _ui.update {
            // 검색어를 입력하면 ★ 화면에서 최신순으로 (웹앱과 같음)
            it.copy(filter = f, view = if (it.view == View.STAR && f.query != it.filter.query) View.LATEST else it.view)
        }
    }
    fun setTab(t: Tab) {
        _tab.value = t
        viewModelScope.launch { store.setTab(t.name) }
    }
    fun shiftMonth(n: Int) = _ui.update {
        val m = if (n == 0) YearMonth.now() else it.month.plusMonths(n.toLong())
        it.copy(month = m, selected = if (m == YearMonth.now()) LocalDate.now() else m.atDay(1))
    }
    fun select(d: LocalDate) = _ui.update { it.copy(selected = d) }

    /** 알림을 눌러 들어온 경우. target: "star"·"new" (국내), "global-star"·"global-new" (해외), "expo-…" (박람회) */
    fun openFrom(target: String?) {
        if (target == null) return
        _tab.value = when {
            target.startsWith("expo-") -> Tab.EXPO
            target.startsWith("global-") -> Tab.GLOBAL
            else -> Tab.JOBS
        }
        val mine = if (market.global) target.removePrefix("global-").takeIf { target.startsWith("global-") }
                   else target.takeUnless { it.startsWith("global-") || it.startsWith("expo-") }
        if (mine == "new") fromNotice = true
        when (mine) {
            "star" -> _ui.update { it.copy(view = View.STAR, settings = false, detail = null, guide = false) }
            // 폰이 며칠 꺼져 있었으면 알림에 서버의 '오늘 신규'가 아닌 공고도 섞이므로 필터 없이 최신순으로
            // (해외는 알림 조건이 '요건 없는 공고만'이 기본이라 그 칩은 켜 둠)
            "new" -> _ui.update {
                it.copy(view = View.LATEST, filter = Filter(openOnly = market.global && prefs.value.alert.openOnly),
                    settings = false, detail = null, guide = false)
            }
        }
    }
}

/** 해외 탭 (MainActivity 가 viewModels() 로 따로 만든다) */
class GlobalViewModel(app: Application) : AppViewModel(app, Market.GLOBAL)
