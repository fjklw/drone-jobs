package io.github.fjklw.expo.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "expo_prefs")   // 채용 쪽 "prefs" 와 같은 파일을 두 번 열면 앱이 죽는다

/** 사용자가 고른 것 (화면에 보임) */
data class UserPrefs(
    val starred: Map<String, Snapshot> = emptyMap(),
    val cats: Set<String> = emptySet(),
    val lastCheck: String = "",
    val notifAsked: Boolean = false,
)

/** 알림 판정용 상태 (화면엔 안 보임) */
data class CheckState(
    val seeded: Boolean,             // 처음 본 목록을 '본 것'으로 채웠는지 (설치 직후 신규 알림 폭탄 방지)
    val seen: Set<String>,           // 이 폰이 이미 본 박람회 key
    val sent: Map<String, String>,   // 보낸 알림 id → 보낸 날짜
)

class PrefsStore(private val context: Context) {
    private object K {
        val starred = stringPreferencesKey("starred")
        val cats = stringSetPreferencesKey("cats")
        val seen = stringSetPreferencesKey("seen")
        val seeded = booleanPreferencesKey("seeded")
        val sent = stringPreferencesKey("sent")
        val lastCheck = stringPreferencesKey("lastCheck")
        val notifAsked = booleanPreferencesKey("notifAsked")
    }

    private val starredSer = MapSerializer(String.serializer(), Snapshot.serializer())
    private val sentSer = MapSerializer(String.serializer(), String.serializer())

    private fun Preferences.starredMap(): Map<String, Snapshot> =
        this[K.starred]?.let { runCatching { AppJson.decodeFromString(starredSer, it) }.getOrNull() } ?: emptyMap()

    val prefs: Flow<UserPrefs> = context.dataStore.data.map { p ->
        UserPrefs(
            starred = p.starredMap(),
            cats = p[K.cats] ?: emptySet(),
            lastCheck = p[K.lastCheck] ?: "",
            notifAsked = p[K.notifAsked] ?: false,
        )
    }

    suspend fun toggleStar(e: Event) {
        context.dataStore.edit { p ->
            val m = p.starredMap().toMutableMap()
            if (m.remove(e.key) == null) m[e.key] = e.snapshot()
            p[K.starred] = AppJson.encodeToString(starredSer, m)
        }
    }

    suspend fun removeStar(key: String) {
        context.dataStore.edit { p ->
            p[K.starred] = AppJson.encodeToString(starredSer, p.starredMap() - key)
        }
    }

    suspend fun setCats(cats: Set<String>) {
        context.dataStore.edit { it[K.cats] = cats }
    }

    suspend fun setNotifAsked() {
        context.dataStore.edit { it[K.notifAsked] = true }
    }

    suspend fun snapshot(): Pair<UserPrefs, CheckState> {
        val p = context.dataStore.data.first()
        val user = UserPrefs(p.starredMap(), p[K.cats] ?: emptySet(), p[K.lastCheck] ?: "", p[K.notifAsked] ?: false)
        val sent = p[K.sent]?.let { runCatching { AppJson.decodeFromString(sentSer, it) }.getOrNull() } ?: emptyMap()
        return user to CheckState(p[K.seeded] ?: false, p[K.seen] ?: emptySet(), sent)
    }

    suspend fun saveCheck(state: CheckState, lastCheck: String?) {
        context.dataStore.edit { p ->
            p[K.seeded] = state.seeded
            p[K.seen] = state.seen
            p[K.sent] = AppJson.encodeToString(sentSer, state.sent)
            if (lastCheck != null) p[K.lastCheck] = lastCheck
        }
    }

    /** 처음 받은 목록은 전부 '본 것'으로 — 이후 새로 생긴 것만 신규 알림 대상 */
    suspend fun seedIfNeeded(keys: Collection<String>) {
        context.dataStore.edit { p ->
            if (p[K.seeded] != true) {
                p[K.seen] = (p[K.seen] ?: emptySet()) + keys
                p[K.seeded] = true
            }
        }
    }

    /** 디버그용: '본 것' 기록에서 일부 지워 신규 알림을 시험 */
    suspend fun debugForget(keys: Collection<String>) {
        context.dataStore.edit { p ->
            p[K.seen] = (p[K.seen] ?: emptySet()) - keys.toSet()
            val sent = p[K.sent]?.let { runCatching { AppJson.decodeFromString(sentSer, it) }.getOrNull() } ?: emptyMap()
            p[K.sent] = AppJson.encodeToString(sentSer, sent.filterKeys { k -> keys.none { k.startsWith("$it|") } })
        }
    }
}
