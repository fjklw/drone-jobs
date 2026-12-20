package io.github.fjklw.jobs.logic

import io.github.fjklw.jobs.data.Job

/** AI 분석에 쓰는 수집처 — jobs/advise.py DETAIL 과 같아야 함. 잡코리아·잡플렉스는 robots 가 본문 수집을 막음 */
val ANALYZABLE_SOURCES = setOf("사람인", "한화", "잡알리오")

/** 이 공고가 AI 준비 포인트를 받을 수 있는지 (대표 수집처 또는 같은 공고의 다른 수집처 중 하나라도) */
fun Job.canAnalyze(): Boolean = source in ANALYZABLE_SOURCES || alt.any { it.source in ANALYZABLE_SOURCES }

/** 요령집 마크다운의 한 덩어리. 지원요령 폴더의 md 파일 는 '## 소제목', '- 목록', 일반 문장만 쓴다. */
sealed interface MdBlock {
    data class Heading(val text: String) : MdBlock
    data class Bullet(val text: String) : MdBlock
    data class Para(val text: String) : MdBlock
}

fun parseMd(text: String): List<MdBlock> = text.lines().mapNotNull { raw ->
    val l = raw.trim()
    when {
        l.isEmpty() -> null
        l.startsWith("#") -> MdBlock.Heading(l.trimStart('#').trim())
        l.startsWith("- ") || l.startsWith("* ") || l.startsWith("• ") -> MdBlock.Bullet(l.substring(2).trim())
        else -> MdBlock.Para(l)
    }
}

private val URL_RE = Regex("""https?://\S+""")

/** 줄 안의 첫 주소 (출처 줄을 누르면 열기) */
fun firstUrl(text: String): String? = URL_RE.find(text)?.value?.trimEnd(')', '.', ',')
