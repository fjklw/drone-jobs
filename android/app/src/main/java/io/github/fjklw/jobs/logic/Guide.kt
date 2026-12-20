package io.github.fjklw.jobs.logic

import io.github.fjklw.jobs.data.Job

/** 요령집 마크다운의 한 덩어리. 지원요령 폴더의 md 파일은 '## 소제목', '- 목록', 일반 문장만 쓴다. */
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
