package io.github.fjklw.jobs.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.fjklw.jobs.logic.AlertRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "prefs")

/** 사용자가 고른 것 (화면에 보임) */
data class UserPrefs(
    val starred: Map<String, Snapshot> = emptyMap(),
    val alert: AlertRule = AlertRule(),
    val lastCheck: String = "",
    val notifAsked: Boolean = false,
)

/** 알림 판정용 상태 (화면엔 안 보임) */
data class CheckState(
    val seeded: Boolean,             // 처음 본 목록을 '본 것'으로 채웠는지 (설치 직후 신규 알림 폭탄 방지)
    val seen: Map<String, String>,   // 이 폰이 이미 본 공고 key → 처음 본 날
    val sent: Map<String, String>,   // 보낸 알림 id → 보낸 날짜
)

/** 업데이트 확인 결과 캐시 */
data class UpdateCache(val checkedAt: Long, val tag: String, val pageUrl: String, val apkUrl: String)

class PrefsStore(private val context: Context) {
    private object K {
        val starred = stringPreferencesKey("starred")
        val newOn = booleanPreferencesKey("alert.new")
        val groups = stringSetPreferencesKey("alert.groups")
        val roles = stringSetPreferencesKey("alert.roles")
        val words = stringPreferencesKey("alert.words")
        val juniorOnly = booleanPreferencesKey("alert.junior")
        val interestOnly = booleanPreferencesKey("view.interestOnly")
        val tab = stringPreferencesKey("view.tab")
        val seen = stringPreferencesKey("seen")
        val seeded = booleanPreferencesKey("seeded")
        val sent = stringPreferencesKey("sent")
        val lastCheck = stringPreferencesKey("lastCheck")
        val notifAsked = booleanPreferencesKey("notifAsked")
        val updCheckedAt = longPreferencesKey("upd.checkedAt")
        val updTag = stringPreferencesKey("upd.tag")
        val updPage = stringPreferencesKey("upd.page")
        val updApk = stringPreferencesKey("upd.apk")
    }

    private val starredSer = MapSerializer(String.serializer(), Snapshot.serializer())
    private val strMapSer = MapSerializer(String.serializer(), String.serializer())

    private fun Preferences.starredMap(): Map<String, Snapshot> =
        this[K.starred]?.let { runCatching { AppJson.decodeFromString(starredSer, it) }.getOrNull() } ?: emptyMap()

    private fun Preferences.strMap(key: Preferences.Key<String>): Map<String, String> =
        this[key]?.let { runCatching { AppJson.decodeFromString(strMapSer, it) }.getOrNull() } ?: emptyMap()

    private fun Preferences.user() = UserPrefs(
        starred = starredMap(),
        alert = AlertRule(
            enabled = this[K.newOn] ?: true,
            groups = this[K.groups] ?: emptySet(),
            roles = this[K.roles] ?: emptySet(),
            words = this[K.words] ?: "",
            juniorOnly = this[K.juniorOnly] ?: false,
        ),
        lastCheck = this[K.lastCheck] ?: "",
        notifAsked = this[K.notifAsked] ?: false,
    )

    val prefs: Flow<UserPrefs> = context.dataStore.data.map { it.user() }

    val update: Flow<UpdateCache> = context.dataStore.data.map { p ->
        UpdateCache(p[K.updCheckedAt] ?: 0L, p[K.updTag] ?: "", p[K.updPage] ?: "", p[K.updApk] ?: "")
    }

    suspend fun toggleStar(j: Job) {
        context.dataStore.edit { p ->
            val m = p.starredMap().toMutableMap()
            if (m.remove(j.key) == null) m[j.key] = j.snapshot()
            p[K.starred] = AppJson.encodeToString(starredSer, m)
        }
    }

    suspend fun removeStar(key: String) {
        context.dataStore.edit { p -> p[K.starred] = AppJson.encodeToString(starredSer, p.starredMap() - key) }
    }

    suspend fun setAlert(a: AlertRule) {
        context.dataStore.edit { p ->
            p[K.newOn] = a.enabled
            p[K.groups] = a.groups
            p[K.roles] = a.roles
            p[K.words] = a.words
            p[K.juniorOnly] = a.juniorOnly
        }
    }

    /** 화면 선택: 관심 기업만 보기(기본 켜짐), 마지막 탭 */
    suspend fun interestOnly(): Boolean = context.dataStore.data.first()[K.interestOnly] ?: true
    suspend fun setInterestOnly(on: Boolean) { context.dataStore.edit { it[K.interestOnly] = on } }
    suspend fun tab(): String = context.dataStore.data.first()[K.tab] ?: ""
    suspend fun setTab(name: String) { context.dataStore.edit { it[K.tab] = name } }

    suspend fun setNotifAsked() {
        context.dataStore.edit { it[K.notifAsked] = true }
    }

    suspend fun snapshot(): Pair<UserPrefs, CheckState> {
        val p = context.dataStore.data.first()
        return p.user() to CheckState(p[K.seeded] ?: false, p.strMap(K.seen), p.strMap(K.sent))
    }

    suspend fun saveCheck(state: CheckState, lastCheck: String?) {
        context.dataStore.edit { p ->
            p[K.seeded] = state.seeded
            p[K.seen] = AppJson.encodeToString(strMapSer, state.seen)
            p[K.sent] = AppJson.encodeToString(strMapSer, state.sent)
            if (lastCheck != null) p[K.lastCheck] = lastCheck
        }
    }

    /** 처음 받은 목록은 전부 '본 것'으로 — 이후 새로 생긴 것만 신규 알림 대상 */
    suspend fun seedIfNeeded(keys: Collection<String>, today: String) {
        context.dataStore.edit { p ->
            if (p[K.seeded] != true) {
                p[K.seen] = AppJson.encodeToString(strMapSer, p.strMap(K.seen) + keys.associateWith { today })
                p[K.seeded] = true
            }
        }
    }

    suspend fun saveUpdate(u: UpdateCache) {
        context.dataStore.edit { p ->
            p[K.updCheckedAt] = u.checkedAt
            p[K.updTag] = u.tag
            p[K.updPage] = u.pageUrl
            p[K.updApk] = u.apkUrl
        }
    }

    /** 디버그용: '본 것' 기록에서 일부 지워 신규 알림을 시험 */
    suspend fun debugForget(keys: Collection<String>) {
        context.dataStore.edit { p ->
            p[K.seen] = AppJson.encodeToString(strMapSer, p.strMap(K.seen) - keys.toSet())
            p[K.sent] = AppJson.encodeToString(strMapSer, p.strMap(K.sent).filterKeys { k -> keys.none { k.startsWith("$it|") } })
        }
    }
}
