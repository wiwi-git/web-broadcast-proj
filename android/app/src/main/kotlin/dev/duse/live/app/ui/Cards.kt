package dev.duse.live.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.duse.live.app.R
import dev.duse.live.controllers.TimeText
import dev.duse.live.domain.Broadcast
import dev.duse.live.domain.Video
import dev.duse.live.domain.VideoPage
import dev.duse.live.domain.VideoStatus
import java.text.NumberFormat
import java.util.Locale

fun viewerCountText(count: Int): String = "${NumberFormat.getInstance(Locale.KOREA).format(count)}명 시청 중"

/** 카드 목록. 열 수는 화면 폭에 맞춘다 (접은 폰은 1열, 펼친 폴드는 여러 열) */
@Composable
fun CardGrid(content: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(280.dp), modifier = Modifier.fillMaxSize(), state = rememberLazyGridState(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp),
        content = content,
    )
}

/** 여러 열을 다 쓰는 한 줄 */
fun LazyGridScope.fullRow(key: Any? = null, content: @Composable LazyGridItemScope.() -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }, content = content)

/** 방송 카드 한 장: LIVE·종료 표시, 제목, 채널 이름, 시작 또는 종료 시각. 방송은 썸네일이 없어 빈 판을 둔다 */
@Composable
fun BroadcastCard(broadcast: Broadcast, onClick: () -> Unit) {
    val started = broadcast.startedAt
    val ended = broadcast.endedAt
    val whenText = when {
        broadcast.isLive && started != null -> listOfNotNull(
            "${TimeText.relative(started)} 시작", broadcast.viewerCount?.let(::viewerCountText),
        ).joinToString(" · ")
        ended != null -> "${TimeText.relative(ended)} 종료"
        else -> null
    }
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).alpha(if (broadcast.isLive) 1f else 0.7f),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).background(DuseColors.surface, RoundedCornerShape(10.dp))) {
            Icon(painterResource(R.drawable.ic_live), null, Modifier.align(Alignment.Center), tint = DuseColors.border)
            Tag(
                if (broadcast.isLive) "LIVE" else "종료", if (broadcast.isLive) DuseColors.live else Color(0x99000000),
                Modifier.padding(8.dp),
            )
        }
        CardTitle(broadcast.title)
        MutedText(broadcast.owner.channelName)
        if (whenText != null) MutedText(whenText)
    }
}

/** 동영상 한 칸: 썸네일, 길이, 제목, 올린 사람과 날짜 */
@Composable
fun VideoCard(video: Video, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(RoundedCornerShape(10.dp)).background(DuseColors.surface)) {
            AsyncImage(video.thumbnailUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            video.durationSeconds?.let {
                Tag(TimeText.duration(it), Color(0xBF000000), Modifier.align(Alignment.BottomEnd).padding(6.dp))
            }
        }
        CardTitle(video.title)
        MutedText("${video.owner.nickname} · ${TimeText.date(video.createdAt)}")
    }
}

@Composable
private fun CardTitle(text: String) {
    Text(
        text, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.titleMedium,
    )
}

/** 동영상 카드들과 쪽 넘기기 */
fun LazyGridScope.videoPage(page: VideoPage, onOpen: (Video) -> Unit, onPage: (Int) -> Unit) {
    items(page.items.size, key = { page.items[it].id }) { index ->
        page.items[index].let { video -> VideoCard(video) { onOpen(video) } }
    }
    if (page.totalPages > 1) {
        fullRow {
            Row(
                Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally),
            ) {
                SmallButton("이전", enabled = page.hasPrevious) { onPage(page.page - 1) }
                MutedText("${page.page + 1} / ${page.totalPages}")
                SmallButton("다음", enabled = page.hasNext) { onPage(page.page + 1) }
            }
        }
    }
}

/** 내 동영상 한 줄의 상태 글과 색 */
fun VideoStatus.label(): Pair<String, Color> = when (this) {
    VideoStatus.PROCESSING -> "변환 중" to DuseColors.warning
    VideoStatus.FAILED -> "변환 실패" to DuseColors.danger
    VideoStatus.PUBLISHED -> "게시됨" to DuseColors.muted
}
