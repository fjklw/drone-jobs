package io.github.fjklw.jobs.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.fjklw.jobs.logic.MdBlock
import io.github.fjklw.jobs.logic.firstUrl
import io.github.fjklw.jobs.logic.parseMd
import io.github.fjklw.jobs.ui.theme.X

/** 요령집 본문 ('## 소제목', '- 목록', 문장). 주소가 든 줄은 누르면 브라우저로 열림 */
@Composable
fun MdText(text: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val blocks = remember(text) { parseMd(text) }
    Column(modifier) {
        blocks.forEach { b ->
            when (b) {
                is MdBlock.Heading -> Text(b.text, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                    modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
                is MdBlock.Bullet -> BulletLine(b.text, firstUrl(b.text)?.let { u -> { openUrl(ctx, u) } })
                is MdBlock.Para -> Text(b.text, fontSize = 14.sp, lineHeight = 21.sp, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

@Composable
fun BulletLine(text: String, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).let { if (onClick != null) it.clickable(onClick = onClick) else it }) {
        Text("•", fontSize = 14.sp, color = X.c.muted, modifier = Modifier.width(14.dp))
        Text(text, fontSize = 14.sp, lineHeight = 21.sp,
            color = if (onClick != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
    }
}

/** 접었다 펴는 카드 */
@Composable
fun Fold(title: String, sub: String = "", startOpen: Boolean = false, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(startOpen) }
    Surface(
        shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, X.c.line),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    if (sub.isNotEmpty()) Text(sub, fontSize = 12.sp, color = X.c.muted)
                }
                Text(if (open) "▾" else "▸", fontSize = 16.sp, color = X.c.muted)
            }
            if (open) Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) { content() }
        }
    }
}
