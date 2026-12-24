package io.github.fjklw.jobs.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.fjklw.jobs.data.Advice
import io.github.fjklw.jobs.data.GuideFile
import io.github.fjklw.jobs.data.Job
import io.github.fjklw.jobs.data.Translator
import io.github.fjklw.jobs.logic.Posting
import io.github.fjklw.jobs.logic.claudePrompt
import io.github.fjklw.jobs.logic.md
import io.github.fjklw.jobs.ui.theme.X

/** 공고 상세: 원문 열기 + AI 준비 포인트 + 회사·직무·분야·공통 요령 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    j: Job, today: String, starred: Boolean, advice: Advice?, guide: GuideFile?,
    loadPosting: suspend (Job) -> Posting?,
    onStar: () -> Unit, onBack: () -> Unit,
    global: Boolean = false,
    translation: DetailTranslation? = null,
) {
    val ctx = LocalContext.current
    val posting by produceState<PostingState>(PostingState.Loading, j.key) {
        value = try {
            loadPosting(j)?.let { PostingState.Done(it) } ?: PostingState.NotSupported
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            PostingState.Failed
        }
    }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("지원 준비", fontWeight = FontWeight.Bold) },
            navigationIcon = { TextButton(onClick = onBack) { Text("◀ 닫기") } },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
    }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            // 공고 요약
            Text(j.company, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = X.c.muted)
            val koTitle = translation?.title?.takeIf { it != j.title }
            Text(koTitle ?: j.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp, modifier = Modifier.padding(top = 2.dp))
            if (koTitle != null) Text(j.title, fontSize = 13.sp, color = X.c.muted, lineHeight = 18.sp)
            val meta = listOf(if (j.countries.isNotEmpty()) j.countries.joinToString("·") else "", j.location, j.career, j.edu, j.empType,
                if (j.end.isNotEmpty()) "~${md(j.end)}" else j.endText, j.source.takeIf { it != j.company }.orEmpty())
                .filter { it.isNotBlank() }.distinct().joinToString(" · ")
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Text(meta, fontSize = 13.sp, color = X.c.muted, modifier = Modifier.weight(1f))
                DeadlineBadge(j, today)
            }
            FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                j.groups.forEach { Tag(it, true) }
                j.roles.filter { it != "기타" }.forEach { Tag(it) }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { openUrl(ctx, j.url) }, enabled = j.url.isNotEmpty(), modifier = Modifier.weight(1f)) { Text("공고 원문 열기") }
                OutlinedButton(onClick = onStar) { Text(if (starred) "★ 관심" else "☆ 관심") }
            }
            if (j.alt.isNotEmpty()) {
                FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (global) "다른 근무지:" else "같은 공고:", fontSize = 12.sp, color = X.c.muted)
                    j.alt.forEach { a ->
                        TextButton(onClick = { openUrl(ctx, a.url) }) { Text("${a.source.substringBefore(',').take(24)} ↗", fontSize = 12.sp) }
                    }
                }
            }
            if (global) GlobalNotice(j)

            Text("이 공고 준비 포인트", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            if (advice != null) AdviceCard(advice)
            if (translation != null) GlobalBodyCard(j, translation)
            else if (global) Note("이 공고는 앱이 본문을 받지 못합니다. 원문에서 업무·자격 요건을 확인하거나 아래 'Claude에게 물어보기'로 한국어 요약을 받으세요.")
            else PostingCard(posting)
            OutlinedButton(
                onClick = { askClaude(ctx, claudePrompt(j, (posting as? PostingState.Done)?.p, global)) },
                enabled = posting != PostingState.Loading,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) { Text("Claude에게 맞춤 준비 물어보기") }
            Text(if (global) "공고 링크와 '한국 국적 경력자 기준 요건·영문 이력서·면접 정리' 질문을 Claude 앱으로 넘깁니다(클립보드에도 복사). 이어서 내 경력을 적으면 비교해 줍니다."
                 else "공고 요점과 '경력 이직 기준 스펙·포트폴리오·면접 정리' 질문을 Claude 앱으로 넘깁니다(클립보드에도 복사). 이어서 내 경력을 적으면 비교해 줍니다.",
                fontSize = 12.sp, color = X.c.muted, lineHeight = 18.sp, modifier = Modifier.padding(top = 2.dp))

            Text("지원 요령", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 18.dp, bottom = 4.dp))
            if (global) {
                Fold("해외 지원 체크", "공고 원문으로 꼭 확인", startOpen = true) { MdText(GLOBAL_CHECK) }
                guide?.let { g -> j.roles.filter { it in g.roles }.forEach { r -> Fold("직무 요령 · $r") { MdText(g.roles.getValue(r)) } } }
            } else if (guide == null) {
                Text("요령집을 아직 받지 못했습니다. 인터넷에 연결되면 받아 옵니다.", fontSize = 13.sp, color = X.c.muted)
            } else {
                guide.companyFor(j)?.let { c ->
                    Fold("${c.name} 전형·인재상", if (c.checked.isNotEmpty()) "확인 ${c.checked} · 공고마다 다를 수 있음" else "", startOpen = true) {
                        MdText(c.text)
                    }
                }
                j.roles.filter { it in guide.roles }.forEach { r -> Fold("직무 요령 · $r") { MdText(guide.roles.getValue(r)) } }
                j.groups.filter { it in guide.groups }.forEach { g -> Fold("분야 요령 · $g") { MdText(guide.groups.getValue(g)) } }
                guide.common.forEach { s -> Fold("공통 · ${s.title}") { MdText(s.text) } }
            }
            Text("요령은 공개 자료를 바탕으로 정리한 참고용입니다. 지원 조건과 일정은 반드시 공고 원문으로 확인하세요.",
                fontSize = 12.sp, color = X.c.muted, lineHeight = 18.sp, modifier = Modifier.padding(vertical = 16.dp))
        }
    }
}

/** 해외 공고 상세의 번역에 필요한 것 (AppViewModel 해외 탭이 넘김) */
class DetailTranslation(
    val title: String?,                                   // 번역해 둔 제목 (없으면 null)
    val loadBody: suspend (Job) -> List<String>?,          // 본문 줄 목록 (받을 곳을 모르면 null)
    val translate: suspend (String) -> String?,           // 한 줄 번역 (꺼짐·모델 없음이면 null)
    val status: StateFlow<Translator.Status>,
    val download: () -> Unit,
)

private sealed interface BodyState {
    data object Loading : BodyState
    data object NotSupported : BodyState
    data object Failed : BodyState
    data class Done(val lines: List<String>) : BodyState
}

/** 해외 공고 본문: 회사 채용 페이지에서 받아 줄마다 한국어로 번역 (원문 보기로 바꿀 수 있음) */
@Composable
private fun GlobalBodyCard(j: Job, t: DetailTranslation) {
    val body by produceState<BodyState>(BodyState.Loading, j.key) {
        value = try {
            t.loadBody(j)?.takeIf { it.isNotEmpty() }?.let { BodyState.Done(it) } ?: BodyState.NotSupported
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            BodyState.Failed
        }
    }
    val st by t.status.collectAsState()
    val lines = (body as? BodyState.Done)?.lines.orEmpty()
    val ko = remember(j.key) { mutableStateListOf<String?>() }
    var showOriginal by remember(j.key) { mutableStateOf(false) }
    val canTranslate = st.enabled && st.ready
    LaunchedEffect(lines, canTranslate, st.models) {
        if (!canTranslate || lines.isEmpty()) return@LaunchedEffect
        if (ko.size != lines.size) { ko.clear(); repeat(lines.size) { ko.add(null) } }
        lines.forEachIndexed { i, l -> if (ko[i] == null) ko[i] = t.translate(l) ?: l }
    }
    when (val b = body) {
        BodyState.Loading -> Note("공고 본문을 받는 중…")
        BodyState.NotSupported -> Note("이 공고는 앱이 본문을 받지 못합니다. 원문에서 업무·자격 요건을 확인하거나 아래 'Claude에게 물어보기'로 한국어 요약을 받으세요.")
        BodyState.Failed -> Note("공고 본문을 받지 못했습니다. 인터넷 연결을 확인하거나 원문을 여세요.")
        is BodyState.Done -> {
            val translated = canTranslate && !showOriginal
            val doneCount = ko.count { it != null }
            val sub = when {
                !st.enabled -> "원문 · 설정에서 자동 번역을 켤 수 있음"
                !st.ready -> "원문 · 번역 모델을 아직 받지 않음"
                showOriginal -> "원문"
                doneCount < b.lines.size -> "한국어 자동 번역 중 $doneCount/${b.lines.size}"
                else -> "한국어 자동 번역 · 기계 번역이라 원문이 우선"
            }
            Fold("공고 본문", sub, startOpen = true) {
                if (st.enabled && !st.ready) {
                    Note(if (st.downloading) "번역 모델을 받는 중입니다…" else "번역 모델(언어마다 약 30MB)을 받으면 본문과 제목이 한국어로 보입니다. Wi-Fi에 연결되면 자동으로 받습니다.")
                    if (!st.downloading) OutlinedButton(onClick = t.download) { Text("지금 받기") }
                }
                if (canTranslate) {
                    TextButton(onClick = { showOriginal = !showOriginal }) { Text(if (showOriginal) "번역 보기" else "원문 보기", fontSize = 13.sp) }
                }
                b.lines.forEachIndexed { i, l ->
                    val text = if (translated) ko.getOrNull(i) ?: l else l
                    val head = l.length <= 60 && !l.startsWith("•") &&
                        (l.endsWith(":") || l.endsWith("：") || l.any { it in 'A'..'Z' } && l.none { it in 'a'..'z' || it.code >= 0x2E80 })
                    Text(text, fontSize = 14.sp, lineHeight = 21.sp,
                        fontWeight = if (head) FontWeight.Bold else FontWeight.Normal,
                        color = if (translated && ko.getOrNull(i) == null) X.c.muted else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = if (head) 8.dp else 2.dp))
                }
            }
        }
    }
}

/** 해외 공고: 국적·보안인가·비자 요건 안내 (수집기가 본문에서 찾은 문구 기준) */
@Composable
private fun GlobalNotice(j: Job) {
    val lines = buildList {
        if (j.restrict.isNotEmpty()) add("⚠ 본문에 ${j.restrict} 요건이 있습니다. 미국 'U.S. Person'은 시민권자·영주권자를 뜻하고, 보안인가(clearance)는 대개 그 나라 국적자만 받을 수 있습니다.")
        else add("본문에서 국적·보안인가 요건 문구를 찾지 못했습니다. 그래도 근무 국가의 취업 자격은 따로 필요합니다.")
        when (j.visa) {
            "지원" -> add("본문에 비자 후원(sponsorship) 언급이 있습니다. 조건은 원문으로 확인하세요.")
            "안 함" -> add("본문에 비자 후원을 하지 않는다는 문구가 있습니다. 근무 국가의 취업 자격이 이미 있어야 합니다.")
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        lines.forEach { MdText(it) }
        Text("요건은 본문 문구를 자동으로 찾은 것이라 틀릴 수 있습니다.", fontSize = 11.sp, color = X.c.muted, modifier = Modifier.padding(top = 2.dp))
    }
}

/** 해외 지원 공통 체크 (일반 사항만. 나라·회사별 조건은 공고 원문이 우선) */
private const val GLOBAL_CHECK = """- 취업 자격: 근무 국가에서 일할 자격(비자·영주권)이 있는지, 회사가 비자를 후원하는지 공고에서 먼저 확인합니다.
- 미국 방산·우주: ITAR·EAR(수출 통제) 대상 업무는 'U.S. Person'(시민권자·영주권자)만 뽑는 경우가 많고, 보안인가(Secret·TS/SCI)는 미국 시민권이 있어야 받을 수 있습니다.
- 호주·영국 방산: NV1·NV2(호주), SC·DV(영국) 같은 보안인가 요건은 대개 그 나라 국적·거주 이력이 필요합니다.
- 영문 이력서: 미국은 보통 1~2쪽 Resume, 영국·유럽은 CV라고 부릅니다. 미국·영국은 사진·생년월일·가족 사항을 넣지 않고, 성과를 숫자로 씁니다.
- 원격·다른 근무지: 'Remote'라도 대개 그 나라 안에서만 원격입니다. 근무지가 여러 곳이면 '다른 근무지' 링크로 각각 확인합니다.
- 중국: 외국인은 회사가 취업 허가(Z 비자)를 받아 줘야 일할 수 있고, 공고는 대개 중국어로 일할 수 있다고 보고 씁니다. 국적 요건이 공고에 없어도 회사에 먼저 물어보세요.
- 중국 회사로 옮길 때: 한국 방산·국가핵심기술 경력은 방위산업기술보호법·산업기술보호법의 기술 유출 규정을 받을 수 있습니다. 일부 중국 드론 회사는 미국 제재 대상이라 나중에 미국·한국 방산 회사에 지원할 때 보안 심사에서 불리할 수 있습니다."""

private sealed interface PostingState {
    data object Loading : PostingState
    data object NotSupported : PostingState
    data object Failed : PostingState
    data class Done(val p: Posting) : PostingState
}

/** 공고 본문에서 뽑은 주요업무·자격·우대·전형 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PostingCard(s: PostingState) {
    when (s) {
        PostingState.Loading -> Note("공고 본문을 읽는 중…")
        PostingState.NotSupported -> Note("이 사이트(잡코리아·회사 채용 사이트) 공고는 앱이 본문을 읽지 않습니다. 원문에서 자격요건·우대사항을 확인하고, 아래 요령과 'Claude에게 물어보기'를 쓰세요.")
        PostingState.Failed -> Note("공고 본문을 불러오지 못했습니다. 인터넷 연결을 확인하거나 원문을 여세요.")
        is PostingState.Done -> if (s.p.empty) {
            Note("본문에서 자격요건 같은 항목을 찾지 못했습니다(이미지로 된 공고이거나 형식이 다름). 원문을 확인하세요.")
        } else Fold("공고 요점", "공고 본문에서 자동으로 뽑음 · 원문이 우선", startOpen = true) {
            s.p.sections.forEach { ListBlock(it.title, it.lines) }
            if (s.p.terms.isNotEmpty()) {
                Text("공고에 나온 기술·규격", fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    s.p.terms.forEach { Tag(it) }
                }
            }
        }
    }
}

/** 질문을 클립보드에 복사하고 Claude 앱(없으면 claude.ai)으로 넘긴다 */
private fun askClaude(ctx: Context, prompt: String) {
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
        .setPrimaryClip(ClipData.newPlainText("Claude 질문", prompt))
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, prompt).setPackage("com.anthropic.claude")
    try {
        ctx.startActivity(send)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(ctx, "Claude 앱이 없어 웹으로 엽니다. 질문은 복사돼 있어요.", Toast.LENGTH_LONG).show()
        openUrl(ctx, "https://claude.ai/new?q=" + Uri.encode(prompt.take(1500)))
    }
}

@Composable
private fun AdviceCard(a: Advice) {
    when {
        a.note.isNotEmpty() -> Note(a.note)
        else -> Fold("AI 요약", "공고 본문 기준 · ${a.date}", startOpen = true) {
            if (a.summary.isNotEmpty()) Text(a.summary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp)
            ListBlock("필수 스펙", a.must)
            ListBlock("우대 사항", a.plus)
            ListBlock("강조할 경험", a.pitch)
            ListBlock("경력기술서·포트폴리오", a.portfolio)
            ListBlock("예상 면접 질문", a.interview)
            ListBlock("지원 전 확인", a.caution)
            Text("AI가 공고를 요약한 것이라 틀릴 수 있습니다.", fontSize = 11.sp, color = X.c.muted, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
private fun ListBlock(title: String, items: List<String>) {
    if (items.isEmpty()) return
    Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
    items.forEach { BulletLine(it) }
}

@Composable
private fun Note(text: String) {
    Text(text, fontSize = 13.sp, color = X.c.muted, lineHeight = 20.sp, modifier = Modifier.padding(vertical = 4.dp))
}
