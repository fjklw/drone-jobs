package io.github.fjklw.expo.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** docs/events.json — expo/export_json.py 가 만듦. 필드는 추가만 하고 지우지 않는다(구버전 앱 호환). */
@Serializable
data class EventsFile(
    val schema: Int = 1,
    val updated: String = "",
    val today: String = "",
    val cats: List<String> = emptyList(),
    val status: Map<String, String> = emptyMap(),
    val events: List<Event> = emptyList(),
)

@Serializable
data class Event(
    val key: String,
    val name: String,
    val start: String,            // yyyy-MM-dd
    val end: String,
    val venue: String,
    val region: String = "",
    val hall: String = "",
    val category: String = "",
    val url: String = "",
    val isNew: Boolean = false,
    val tags: List<String> = emptyList(),
)

/** ☆ 할 때 저장해 두는 사본 — 나중에 목록에서 사라져도 ★ 화면·D-7 알림에 쓰임 (docs/app.js snap() 과 같음) */
@Serializable
data class Snapshot(
    val name: String,
    val start: String,
    val end: String,
    val venue: String,
    val hall: String = "",
    val url: String = "",
) {
    fun toEvent(key: String) = Event(key = key, name = name, start = start, end = end, venue = venue, hall = hall, url = url)
}

fun Event.snapshot() = Snapshot(name, start, end, venue, hall, url)

val AppJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}
