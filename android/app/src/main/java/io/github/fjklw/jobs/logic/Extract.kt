package io.github.fjklw.jobs.logic

import io.github.fjklw.jobs.data.Job

/**
 * 공고 본문에서 '요점'(주요업무·자격요건·우대사항·전형절차)을 뽑는다.
 * 본문은 상세 화면을 열 때 폰이 직접 받아 오고(PostingFetcher), 어디에도 저장하지 않는다.
 */
data class Section(val title: String, val lines: List<String>)

data class Posting(val sections: List<Section>, val terms: List<String>) {
    val empty get() = sections.isEmpty()
}

/** 앱이 요점을 뽑는 수집처 — 잡코리아는 본문 재가공 금지를 명시, 잡플렉스는 robots 가 본문 주소를 막음 */
val EXTRACT_SOURCES = setOf("사람인", "한화", "잡알리오")

/** 요점을 뽑을 (수집처, 공고 번호). 대표 수집처가 안 되면 같은 공고의 다른 수집처에서 */
fun Job.extractTarget(): Pair<String, String>? {
    // ★ 사본(목록에서 사라진 공고)은 source 가 비어 있어 key 앞부분("사람인:123")으로 판단
    val src = source.ifEmpty { key.substringBefore(':', "") }
    if (src in EXTRACT_SOURCES) return src to key.substringAfter(':')
    for (a in alt) {
        if (a.source in EXTRACT_SOURCES && a.key.contains(':')) return a.source to a.key.substringAfter(':')
    }
    return null
}

private val TAG_BREAK = Regex("""(?i)<br\s*/?>|</(p|div|li|tr|h[1-6]|dt|dd|table|ul|ol)>""")
private val TAG = Regex("""<[^>]+>""")
private val DROP = Regex("""(?is)<(script|style|head|nav|header|footer)[^>]*>.*?</\1>""")

private val INNER_TABLE = Regex("""(?is)<table[^>]*>((?:(?!<table).)*?)</table>""")
private val ROW = Regex("""(?is)<tr[^>]*>(.*?)</tr>""")
private val CELL = Regex("""(?is)<t[hd][^>]*>(.*?)</t[hd]>""")

/**
 * 표로 된 공고(머리 줄: 모집부문 | 주요 업무 | 자격요건 | 우대사항)를 열마다 '제목 줄 + 내용'으로 풀어 쓴다.
 * 머리 줄에 섹션 제목이 두 개 이상 있는 가장 안쪽 표만 바꾼다.
 */
private fun unrollTables(html: String): String = INNER_TABLE.replace(html) { m ->
    val rows = ROW.findAll(m.groupValues[1]).map { r -> CELL.findAll(r.groupValues[1]).map { it.groupValues[1] }.toList() }
        .filter { it.isNotEmpty() }.toList()
    val headIdx = rows.indexOfFirst { cells -> cells.count { headOf(plain(it)).name != null } >= 2 }
    if (headIdx < 0) return@replace m.value
    val head = rows[headIdx]
    buildString {
        append("<div>")
        head.forEachIndexed { c, h ->
            append("<p>").append(plain(h)).append("</p>")
            rows.drop(headIdx + 1).forEach { r -> r.getOrNull(c)?.let { append("<div>").append(it).append("</div>") } }
        }
        append("</div>")
    }
}

private fun plain(html: String) = TAG.replace(html, " ").replace("&nbsp;", " ").replace(Regex("""\s+"""), " ").trim()

fun htmlToText(html: String): String {
    var t = DROP.replace(html, " ")
    t = unrollTables(t)
    t = TAG_BREAK.replace(t, "\n")
    t = TAG.replace(t, " ")
    t = t.replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&amp;", "&")
    return t.lines().map { it.replace(Regex("""\s+"""), " ").trim() }.filter { it.isNotEmpty() }.joinToString("\n")
}

/** 제목 줄 → 섹션 이름. 순서대로 앞의 것이 먼저 맞음 */
private val HEADS = listOf(
    "주요 업무" to Regex("^(주요\\s*업무|담당\\s*업무|업무\\s*내용|직무\\s*내용|수행\\s*업무|하는\\s*일)"),
    "자격 요건" to Regex("^(자격\\s*요건|자격\\s*사항|필수\\s*자격|필수\\s*요건|필수\\s*사항|지원\\s*자격|지원\\s*요건|응시\\s*자격|자격\\s*조건|필요\\s*역량)"),
    "우대 사항" to Regex("^(우대\\s*사항|우대\\s*요건|우대\\s*조건|우대)"),
    "전형 절차" to Regex("^(전형\\s*절차|전형\\s*방법|채용\\s*절차|채용\\s*전형|전형\\s*일정)"),
)

/** 이 말로 시작하는 짧은 줄을 만나면 섹션이 끝남 */
private val STOP = Regex("^(복리\\s*후생|근무\\s*조건|근무\\s*환경|근무\\s*형태|근무지|접수\\s*기간|접수\\s*방법|제출\\s*서류|서류\\s*접수\\s*기간|구분$|공고문$|첨부|유의\\s*사항|기타\\s*사항|기타|기업\\s*정보|회사\\s*소개|모집\\s*분야|모집\\s*부문|모집\\s*인원|급여|연봉|문의|결격\\s*사유|첨부\\s*파일|채용\\s*기간|등록일)")

private val DECOR = Regex("""^[\s\p{So}\p{Sk}•‧∙■□●○◆◇▶▷►▣※#*$\[\]<>【】〈〉()·ㆍ:：\-]+|[\s\p{So}■□●○◆◇▶▷\[\]<>【】〈〉:：$]+$""")
private val BULLET = Regex("""^[\s•·ㆍ\-*○●■□◆◇▶▷►ㅇ✔✓√]+|^\d+[.)]\s+""")

/** stop: 섹션 끝, skip: 이 줄만 버림 ("연봉: 면접 후 결정" 처럼 섹션 안에 끼인 다른 항목) */
private data class Head(val name: String?, val stop: Boolean, val rest: String = "", val skip: Boolean = false)

/** 제목 줄인지 본다. "담당업무 : 생산" 처럼 한 줄에 제목과 내용이 같이 오면 rest 에 내용 */
private fun headOf(line: String): Head {
    val colon = line.indexOfAny(charArrayOf(':', '：'))
    val (left, rest) = if (colon in 1..14) line.substring(0, colon) to line.substring(colon + 1).trim() else line to ""
    // "주요 업무 (이런 업무를 수행합니다)" 처럼 뒤에 붙은 설명은 떼고 본다
    val t = DECOR.replace(left, "").trim().replace(Regex("""\s*[(（].*[)）]$"""), "").trim()
    if (t.isEmpty() || t.length > 16) return Head(null, false)       // 제목 줄은 짧다
    HEADS.firstOrNull { it.second.containsMatchIn(t) }?.let { return Head(it.first, false, rest) }
    val other = STOP.containsMatchIn(t)
    return if (colon in 1..14) Head(null, false, skip = other) else Head(null, other)
}

fun extractSections(text: String, maxLines: Int = 12): List<Section> {
    val out = linkedMapOf<String, MutableList<String>>()
    var cur: String? = null
    for (raw in text.lines()) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        val h = headOf(line)
        val body = when {
            h.name != null -> { cur = h.name; out.getOrPut(h.name) { mutableListOf() }; h.rest }
            h.stop -> { cur = null; "" }
            h.skip -> ""
            else -> line
        }
        val c = cur ?: continue
        val l = BULLET.replace(body, "").trim()
        val list = out.getValue(c)
        if (l.length >= 2 && list.size < maxLines && l !in list) list += l.take(200)
    }
    return out.filterValues { it.isNotEmpty() }.map { (k, v) -> Section(k, v) }
}

/** 공고에 나온 기술·규격·자격 (요령 연결용). 대소문자 무시, 영문은 낱말 경계 */
private val TERMS = listOf(
    "PX4", "ArduPilot", "ROS", "MAVLink", "MATLAB", "Simulink", "C++", "C#", "Python", "Linux", "RTOS", "VxWorks",
    "FPGA", "VHDL", "Verilog", "Qt", "OpenCV", "CUDA", "딥러닝", "칼만", "HILS", "SILS", "GNC", "INS", "GPS",
    "CATIA", "NX", "Creo", "SolidWorks", "ANSYS", "Abaqus", "NASTRAN", "LabVIEW", "OrCAD", "Altium",
    "DO-178", "DO-254", "AS9100", "MIL-STD", "KDS", "EMI", "EMC", "RF", "CAN", "1553",
    "ILS", "IPS", "RAM", "FMEA", "형상관리", "초경량비행장치", "조종자", "정보처리기사", "기사 자격", "TOEIC", "OPIc", "영어",
)

fun findTerms(text: String): List<String> = TERMS.filter { t ->
    if (t.all { it.code < 128 }) Regex("""(?i)(?<![A-Za-z0-9])${Regex.escape(t)}(?![A-Za-z0-9])""").containsMatchIn(text)
    else text.contains(t)
}

fun parsePosting(text: String): Posting = Posting(extractSections(text), findTerms(text))

/** 'Claude에게 물어보기'로 넘길 질문. 요점이 있으면 함께 붙여 Claude 가 링크를 못 읽어도 답할 수 있게 */
fun claudePrompt(j: Job, p: Posting?, global: Boolean = false): String = if (global) globalPrompt(j) else buildString {
    appendLine("아래 채용 공고에 경력으로 이직 지원하려고 합니다. 공고 기준으로 정리해 주세요.")
    appendLine("1) 필수 스펙과 우대 사항  2) 서류·면접에서 강조할 경험  3) 이 공고에 맞춘 경력기술서·포트폴리오 작성 팁")
    appendLine("4) 예상 면접 질문 5개와 답변 방향  5) 지원 전에 확인할 점")
    appendLine("방산 공고라면 전 직장 기밀·도면·수치를 쓰지 않고 경험을 보여 주는 방법도 알려 주세요. 제 경력은 이어서 말씀드릴게요.")
    appendLine()
    appendLine("회사: ${j.company}")
    appendLine("공고: ${j.title}")
    val meta = listOf(j.career, j.edu, j.location, j.empType, j.endText.ifEmpty { j.end }).filter { it.isNotBlank() }
    if (meta.isNotEmpty()) appendLine("조건: ${meta.joinToString(" / ")}")
    if (j.url.isNotEmpty()) appendLine("링크: ${j.url}")
    if (p != null && !p.empty) {
        appendLine()
        appendLine("[공고 요점]")
        p.sections.forEach { s ->
            appendLine("■ ${s.title}")
            s.lines.forEach { appendLine("- $it") }
        }
    } else {
        appendLine()
        appendLine("(링크를 읽을 수 없으면 말씀해 주세요. 공고 본문을 붙여 넣겠습니다.)")
    }
}.trim()

/** 해외 공고: 영문 원문을 읽고 한국 국적 지원자 기준으로 정리해 달라는 질문 */
private fun globalPrompt(j: Job): String = buildString {
    if ("중국" in j.countries) {
        appendLine("아래 중국 회사 채용 공고에 한국 국적의 경력자로 지원하려고 합니다. 링크의 중국어 공고를 읽고 한국어로 번역·정리해 주세요.")
        appendLine("1) 공고 제목·주요 업무·필수 자격·우대 사항 번역 요약  2) 외국인 채용 가능성 (중국 국적·政审·보안 요건, 취업 허가(Z 비자), 필요한 중국어 수준)")
        appendLine("3) 이 공고에 맞춘 중국어 이력서(简历)에서 강조할 경험과 쓰는 법  4) 예상 면접 질문 5개와 답변 방향")
        appendLine("5) 지원 전에 확인할 점 (연봉·사회보험·거주 조건, 한국 방산·국가핵심기술 경력이라면 기술 유출 관련 법과 이후 경력 영향)")
        appendLine("전 직장 기밀·도면·수치를 쓰지 않고 경험을 보여 주는 방법도 알려 주세요. 제 경력은 이어서 말씀드릴게요.")
    } else {
        appendLine("아래 해외 채용 공고에 한국 국적의 경력자로 지원하려고 합니다. 링크의 영문 공고를 읽고 한국어로 정리해 주세요.")
        appendLine("1) 주요 업무·필수 자격·우대 사항 요약  2) 국적·보안인가(ITAR 등)·비자 후원 요건과 한국 국적자가 지원할 수 있는지")
        appendLine("3) 이 공고에 맞춘 영문 이력서(Resume/CV)에서 강조할 경험과 쓰는 법  4) 예상 면접 질문 5개와 답변 방향")
        appendLine("5) 지원 전에 확인할 점 (근무지 취업 자격, 이주·연봉 조건 등)")
        appendLine("방산 공고라면 전 직장 기밀·도면·수치를 쓰지 않고 경험을 보여 주는 방법도 알려 주세요. 제 경력은 이어서 말씀드릴게요.")
    }
    appendLine()
    appendLine("회사: ${j.company}")
    appendLine("공고: ${j.title}")
    val meta = listOf(j.location, j.career, j.empType).filter { it.isNotBlank() }
    if (meta.isNotEmpty()) appendLine("조건: ${meta.joinToString(" / ")}")
    if (j.restrict.isNotEmpty()) appendLine("자동 확인된 요건: ${j.restrict}")
    if (j.visa.isNotEmpty()) appendLine("비자 후원: ${j.visa}")
    if (j.url.isNotEmpty()) appendLine("링크: ${j.url}")
    appendLine()
    appendLine("(링크를 읽을 수 없으면 말씀해 주세요. 공고 본문을 붙여 넣겠습니다.)")
}.trim()
