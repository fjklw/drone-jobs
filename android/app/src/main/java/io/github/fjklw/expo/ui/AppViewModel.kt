package io.github.fjklw.expo.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.fjklw.jobs.JobsApp
import io.github.fjklw.expo.data.Event
import io.github.fjklw.expo.data.EventsFile
import io.github.fjklw.expo.data.UserPrefs
import io.github.fjklw.expo.logic.Filter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

enum class View(val label: String) { CAL("캘린더"), LIST("목록"), CAT("분야별"), STAR("★ 관심") }

data class DataState(
    val file: EventsFile? = null,
    val all: Map<String, Event> = emptyMap(),   // 지난 것 포함 (★ 화면용)
    val live: List<Event> = emptyList(),        // 오늘 이후 끝나는 것
    val venues: List<String> = emptyList(),     // 색 배정 순서 (가나다)
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val error: String? = null,
)

data class UiState(
    val view: View = View.CAL,
    val filter: Filter = Filter(),
    val month: YearMonth = YearMonth.now(),
    val selected: LocalDate = LocalDate.now(),
    val settings: Boolean = false,
    val detail: String? = null,     // 열어 본 박람회 key
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val c = (app as JobsApp).expo
    val today: String = LocalDate.now().toString()

    private val _data = MutableStateFlow(DataState())
    val data: StateFlow<DataState> = _data.asStateFlow()

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    val prefs: StateFlow<UserPrefs> = c.prefs.prefs.stateIn(viewModelScope, SharingStarted.Eagerly, UserPrefs())

    init {
        viewModelScope.launch {
            c.events.cached()?.let { setFile(it) }
            refresh()
        }
    }

    private fun setFile(f: EventsFile) {
        val live = f.events.filter { it.end >= today }
        _data.update {
            it.copy(file = f, all = f.events.associateBy { e -> e.key }, live = live,
                venues = live.map { e -> e.venue }.distinct().sorted(), loading = false)
        }
    }

    fun refresh() {
        viewModelScope.launch {
            _data.update { it.copy(refreshing = true) }
            try {
                val f = c.events.refresh()
                setFile(f)
                c.prefs.seedIfNeeded(f.events.map { it.key })
                _data.update { it.copy(error = null) }
            } catch (e: Exception) {
                _data.update {
                    it.copy(error = if (it.file == null) "일정을 불러오지 못했습니다. 인터넷 연결을 확인하세요."
                                    else "새 일정을 받지 못해 저장된 일정을 보여 줍니다.")
                }
            } finally {
                _data.update { it.copy(refreshing = false, loading = false) }
            }
        }
    }

    fun toggleStar(e: Event) = viewModelScope.launch { c.prefs.toggleStar(e) }
    fun removeStar(key: String) = viewModelScope.launch { c.prefs.removeStar(key) }
    fun setCats(cats: Set<String>) = viewModelScope.launch { c.prefs.setCats(cats) }
    fun setNotifAsked() = viewModelScope.launch { c.prefs.setNotifAsked() }
    fun debugForget(n: Int) = viewModelScope.launch {
        val cats = prefs.value.cats
        c.prefs.debugForget(_data.value.live.filter { e -> e.tags.any { it in cats } }.take(n).map { it.key })
    }

    fun openDetail(key: String?) = _ui.update { it.copy(detail = key) }
    fun setView(v: View) = _ui.update { it.copy(view = v) }
    fun showSettings(show: Boolean) = _ui.update { it.copy(settings = show) }
    fun setFilter(f: Filter) = _ui.update {
        // 검색어를 입력하면 ★ 화면에서 목록으로 (웹앱과 같음)
        it.copy(filter = f, view = if (it.view == View.STAR && f.query != it.filter.query) View.LIST else it.view)
    }
    fun shiftMonth(n: Int) = _ui.update {
        val m = if (n == 0) YearMonth.now() else it.month.plusMonths(n.toLong())
        it.copy(month = m, selected = if (m == YearMonth.now()) LocalDate.now() else m.atDay(1))
    }
    fun select(d: LocalDate) = _ui.update { it.copy(selected = d) }

    /** 알림을 눌러 들어온 경우 */
    fun openFrom(target: String?) {
        when (target) {
            "expo-star" -> _ui.update { it.copy(view = View.STAR, settings = false, detail = null) }
            "expo-new" -> viewModelScope.launch {
                val cats = c.prefs.prefs.first().cats   // 앱이 막 켜진 경우에도 저장값을 기다려 읽음
                _ui.update { it.copy(view = View.LIST, filter = Filter(cats = cats), settings = false, detail = null) }
            }
        }
    }
}
