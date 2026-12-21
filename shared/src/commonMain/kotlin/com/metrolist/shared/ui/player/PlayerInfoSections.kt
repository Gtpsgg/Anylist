/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.shared.api.lyrics.LyricsUtils
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.album
import com.metrolist.shared.generated.resources.artist
import com.metrolist.shared.generated.resources.credits
import com.metrolist.shared.generated.resources.player_explore_artist
import com.metrolist.shared.generated.resources.player_follow
import com.metrolist.shared.generated.resources.player_following
import com.metrolist.shared.generated.resources.player_lyrics_preview
import com.metrolist.shared.generated.resources.player_main_artist
import com.metrolist.shared.generated.resources.player_similar_to
import com.metrolist.shared.generated.resources.player_songs_by
import com.metrolist.shared.generated.resources.player_songwriters
import com.metrolist.shared.generated.resources.radio
import com.metrolist.shared.generated.resources.see_all
import com.metrolist.shared.generated.resources.show_less
import com.metrolist.shared.generated.resources.show_lyrics
import com.metrolist.shared.generated.resources.up_next
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.LyricsEntry
import com.metrolist.shared.playback.PlaybackSeekSource
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.viewmodels.PlayerViewModel
import org.jetbrains.compose.resources.stringResource

/** How far above the bottom edge the queue peek sheet reaches; keeps the last card clear of it. */
private val QueuePeekClearance = 120.dp

private val CardShape = RoundedCornerShape(16.dp)
private val CardColor = Color.Black.copy(alpha = 0.28f)
private const val DimAlpha = 0.55f
private const val WindowSlideMillis = 520

/**
 * Makes the portrait player one scrollable page: the existing player fills the first screen
 * and [info] follows below it. Falls back to plain [content] when [enabled] is false.
 *
 * [info] receives a state that is true only while the cards are (about to be) on screen, so
 * animations in them can stop doing work while the player page is in front.
 */
@Composable
internal fun PortraitInfoScroll(
    enabled: Boolean,
    lyricsVisible: Boolean,
    pageHeight: Dp,
    nestedScrollConnection: NestedScrollConnection,
    info: @Composable ColumnScope.(cardsActive: State<Boolean>) -> Unit,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        content()
        return
    }
    val scroll = rememberScrollState()
    val cardsActive = remember(scroll) { derivedStateOf { scroll.value > 0 || scroll.isScrollInProgress } }
    // Fullscreen lyrics own the vertical gesture; return to the player page when they open.
    LaunchedEffect(lyricsVisible) {
        if (lyricsVisible) scroll.scrollTo(0)
    }
    val defaultOverscroll = LocalOverscrollFactory.current
    // The stretch/glow overscroll effect re-renders this whole (heavy) page every frame at the
    // edges, which is what makes the scroll stutter. The sheet already handles the pull-down gesture.
    CompositionLocalProvider(LocalOverscrollFactory provides null) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    // Pulling down past the top still collapses the player.
                    .nestedScroll(nestedScrollConnection)
                    .verticalScroll(scroll, enabled = !lyricsVisible),
        ) {
            Box(Modifier.fillMaxWidth().height(pageHeight)) {
                // Lists inside the player (lyrics, queue) keep their normal overscroll.
                CompositionLocalProvider(LocalOverscrollFactory provides defaultOverscroll) { content() }
            }
            if (!lyricsVisible) info(cardsActive)
        }
    }
}

/** Lyrics preview, credits, explore and up-next cards shown below the player controls. */
@Composable
internal fun PlayerInfoSections(
    uiState: PlayerViewModel.PlayerUiState,
    viewModel: PlayerViewModel,
    textColor: Color,
    cardsActive: State<Boolean>,
    isArtistFollowed: @Composable (artistId: String) -> Boolean,
    onToggleArtistFollow: ((artistId: String, artistName: String) -> Unit)?,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToAlbum: (String) -> Unit,
) {
    val song = uiState.currentSong
    val lyricsOffsetMs = uiState.lyricsOffsetMs
    // Tapping a preview line jumps playback to that line, exactly like the fullscreen lyrics.
    val onSeekToLine =
        remember(viewModel, lyricsOffsetMs) {
            { index: Int, entry: LyricsEntry ->
                viewModel.seekToPosition(
                    LyricsUtils.lyricsSeekPositionForOffset(entry.time, lyricsOffsetMs),
                    PlaybackSeekSource("lyrics_tap", mapOf("lineIndex" to index.toString(), "surface" to "player_preview")),
                )
            }
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = QueuePeekClearance)
                .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (uiState.lyrics.isNotEmpty()) {
            LyricsPreviewCard(
                lyrics = uiState.lyrics,
                offsetMs = lyricsOffsetMs,
                position = viewModel.currentPosition.collectAsState(),
                textColor = textColor,
                cardsActive = cardsActive,
                onShowLyrics = { viewModel.setLyricsVisible(true) },
                onSeekToLine = onSeekToLine,
            )
        }
        if (song != null) {
            CreditsCard(
                song = song,
                songwriters = uiState.lyricsSongwriters,
                textColor = textColor,
                isArtistFollowed = isArtistFollowed,
                onToggleArtistFollow = onToggleArtistFollow,
                onNavigateToArtist = onNavigateToArtist,
            )
            ExploreCard(
                song = song,
                viewModel = viewModel,
                textColor = textColor,
                onNavigateToArtist = onNavigateToArtist,
                onNavigateToAlbum = onNavigateToAlbum,
            )
        }
        UpNextCard(
            queueItems = uiState.queueItems,
            queueEntryKeys = uiState.queueEntryKeys,
            currentQueueIndex = uiState.currentQueueIndex,
            viewModel = viewModel,
            textColor = textColor,
        )
    }
}

@Composable
private fun InfoCard(
    title: String,
    textColor: Color,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        // One rounded-rect draw instead of clip + background keeps scrolling cheap on weak GPUs.
        modifier = modifier.fillMaxWidth().background(CardColor, CardShape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = textColor,
                modifier = Modifier.weight(1f),
            )
            action?.invoke()
        }
        content()
    }
}

// region Lyrics preview

@Composable
private fun LyricsPreviewCard(
    lyrics: List<LyricsEntry>,
    offsetMs: Int,
    position: State<Long>,
    textColor: Color,
    cardsActive: State<Boolean>,
    onShowLyrics: () -> Unit,
    onSeekToLine: (Int, LyricsEntry) -> Unit,
) {
    val isSynced = remember(lyrics) { lyrics.any { it.time > 0L } }
    // Reading the position inside derivedStateOf recomposes only when the active line changes.
    val currentIndex by remember(lyrics, offsetMs, isSynced) {
        derivedStateOf { if (isSynced) lyrics.activeIndexAt(position.value + offsetMs) else 0 }
    }
    InfoCard(title = stringResource(Res.string.player_lyrics_preview), textColor = textColor) {
        AnimatedContent(
            targetState = currentIndex,
            transitionSpec = {
                // Lines glide up as the song advances (and down when seeking backwards).
                val direction = if (targetState >= initialState) 1 else -1
                val enter =
                    slideInVertically(tween(WindowSlideMillis, easing = FastOutSlowInEasing)) { direction * it / 4 } +
                        fadeIn(tween(WindowSlideMillis))
                val exit =
                    slideOutVertically(tween(WindowSlideMillis, easing = FastOutSlowInEasing)) { -direction * it / 4 } +
                        fadeOut(tween(WindowSlideMillis / 2))
                enter togetherWith exit
            },
            label = "lyricsPreviewWindow",
        ) { index ->
            LyricWindow(
                lyrics = lyrics,
                index = index,
                isSynced = isSynced,
                offsetMs = offsetMs,
                position = position,
                cardsActive = cardsActive,
                textColor = textColor,
                onSeekToLine = onSeekToLine,
            )
        }
        Box(
            modifier =
                Modifier
                    .clip(CircleShape)
                    .background(textColor)
                    .clickable(onClick = onShowLyrics)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Text(
                text = stringResource(Res.string.show_lyrics),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (textColor.luminance() > 0.5f) Color.Black else Color.White,
            )
        }
    }
}

@Composable
private fun LyricWindow(
    lyrics: List<LyricsEntry>,
    index: Int,
    isSynced: Boolean,
    offsetMs: Int,
    position: State<Long>,
    cardsActive: State<Boolean>,
    textColor: Color,
    onSeekToLine: (Int, LyricsEntry) -> Unit,
) {
    val lineStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
    val first = (index - 2).coerceAtLeast(0)
    val last = (first + 4).coerceAtMost(lyrics.lastIndex)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (i in first..last) {
            val entry = lyrics[i]
            val text = entry.text.ifBlank { "♪" }
            if (isSynced && i == index) {
                val start = entry.time
                val end = entry.endTime?.takeIf { it > start } ?: lyrics.getOrNull(i + 1)?.time ?: (start + 4_000L)
                SweepLyricLine(
                    text = text,
                    startMs = start,
                    durationMs = (end - start).coerceIn(600L, 8_000L),
                    offsetMs = offsetMs,
                    position = position,
                    cardsActive = cardsActive,
                    brightColor = textColor,
                    dimColor = textColor.copy(alpha = DimAlpha),
                    style = lineStyle,
                    modifier = lineClickModifier(enabled = true) { onSeekToLine(i, entry) },
                )
            } else {
                Text(
                    text = text,
                    style = lineStyle,
                    color = if (isSynced) textColor.copy(alpha = DimAlpha) else textColor.copy(alpha = 0.9f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                        lineClickModifier(enabled = isSynced) { onSeekToLine(i, entry) }
                            .graphicsLayer {
                                // Scaling instead of a smaller font avoids a relayout when lines change roles.
                                scaleX = 0.92f
                                scaleY = 0.92f
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            },
                )
            }
        }
    }
}

/** Full-width tap target for a lyric line; only synced lines have a time to jump to. */
private fun lineClickModifier(
    enabled: Boolean,
    onClick: () -> Unit,
): Modifier =
    if (enabled) {
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClick)
    } else {
        Modifier.fillMaxWidth()
    }

private class LineLayoutHolder {
    var layout: TextLayoutResult? = null
}

/**
 * The active line: a dim copy underneath and a bright copy on top that is revealed from left to
 * right as the line is sung. The reveal is read in the draw phase only, so it never recomposes.
 */
@Composable
private fun SweepLyricLine(
    text: String,
    startMs: Long,
    durationMs: Long,
    offsetMs: Int,
    position: State<Long>,
    cardsActive: State<Boolean>,
    brightColor: Color,
    dimColor: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    val holder = remember { LineLayoutHolder() }
    Box(modifier) {
        Text(text = text, style = style, color = dimColor, maxLines = 3, overflow = TextOverflow.Clip)
        Text(
            text = text,
            style = style,
            color = brightColor,
            maxLines = 3,
            overflow = TextOverflow.Clip,
            onTextLayout = { holder.layout = it },
            modifier =
                Modifier.drawWithContent {
                    val layout = holder.layout
                    // Off screen there is nothing to animate: draw the finished line and skip the position read.
                    val progress =
                        if (cardsActive.value) {
                            ((position.value + offsetMs - startMs).toFloat() / durationMs).coerceIn(0f, 1f)
                        } else {
                            1f
                        }
                    if (layout == null || progress >= 1f) {
                        drawContent()
                        return@drawWithContent
                    }
                    var total = 0f
                    for (line in 0 until layout.lineCount) total += layout.getLineRight(line) - layout.getLineLeft(line)
                    var remaining = progress * total
                    for (line in 0 until layout.lineCount) {
                        val left = layout.getLineLeft(line)
                        val width = layout.getLineRight(line) - left
                        val fill = remaining.coerceIn(0f, width)
                        if (fill > 0f) {
                            clipRect(
                                left = left,
                                top = layout.getLineTop(line),
                                right = left + fill,
                                bottom = layout.getLineBottom(line),
                            ) {
                                this@drawWithContent.drawContent()
                            }
                        }
                        remaining -= width
                    }
                },
        )
    }
}

/** Index of the last line that started at or before [timeMs]; lines are sorted by time. */
private fun List<LyricsEntry>.activeIndexAt(timeMs: Long): Int {
    var low = 0
    var high = lastIndex
    var result = 0
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (this[mid].time <= timeMs) {
            result = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return result
}

// endregion

// region Credits

@Composable
private fun CreditsCard(
    song: PlayerViewModel.SongUiModel,
    songwriters: List<String>,
    textColor: Color,
    isArtistFollowed: @Composable (String) -> Boolean,
    onToggleArtistFollow: ((String, String) -> Unit)?,
    onNavigateToArtist: (String) -> Unit,
) {
    var expanded by remember(song.id) { mutableStateOf(false) }
    val writers = remember(songwriters) { songwriters.filter { it.isNotBlank() } }
    val albumName = song.album?.takeIf { it.isNotBlank() }
    val hasMore = song.artists.size > 1 || albumName != null
    InfoCard(
        title = stringResource(Res.string.credits),
        textColor = textColor,
        action =
            if (hasMore) {
                {
                    Text(
                        text = stringResource(if (expanded) Res.string.show_less else Res.string.see_all),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clip(CircleShape).clickable { expanded = !expanded }.padding(8.dp),
                    )
                }
            } else {
                null
            },
    ) {
        val artists = if (expanded) song.artists else song.artists.take(1)
        artists.forEachIndexed { position, artist ->
            ArtistCreditRow(
                artist = artist,
                role = stringResource(if (position == 0) Res.string.player_main_artist else Res.string.artist),
                textColor = textColor,
                isArtistFollowed = isArtistFollowed,
                onToggleArtistFollow = onToggleArtistFollow,
                onNavigateToArtist = onNavigateToArtist,
            )
        }
        if (writers.isNotEmpty()) {
            CreditRow(
                name = writers.joinToString(", "),
                role = stringResource(Res.string.player_songwriters),
                textColor = textColor,
            )
        }
        if (expanded && albumName != null) {
            CreditRow(name = albumName, role = stringResource(Res.string.album), textColor = textColor)
        }
    }
}

@Composable
private fun ArtistCreditRow(
    artist: ArtistTiny,
    role: String,
    textColor: Color,
    isArtistFollowed: @Composable (String) -> Boolean,
    onToggleArtistFollow: ((String, String) -> Unit)?,
    onNavigateToArtist: (String) -> Unit,
) {
    val artistId = artist.id?.takeIf { it.isNotBlank() }
    Row(verticalAlignment = Alignment.CenterVertically) {
        CreditRow(
            name = artist.name,
            role = role,
            textColor = textColor,
            modifier =
                Modifier
                    .weight(1f)
                    .then(if (artistId != null) Modifier.clickable { onNavigateToArtist(artistId) } else Modifier),
        )
        if (artistId != null && onToggleArtistFollow != null) {
            val followed = isArtistFollowed(artistId)
            Box(
                modifier =
                    Modifier
                        .clip(CircleShape)
                        .border(1.dp, textColor.copy(alpha = if (followed) 0.9f else 0.6f), CircleShape)
                        .clickable { onToggleArtistFollow(artistId, artist.name) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(if (followed) Res.string.player_following else Res.string.player_follow),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                )
            }
        }
    }
}

@Composable
private fun CreditRow(
    name: String,
    role: String,
    textColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = role,
            style = MaterialTheme.typography.bodyMedium,
            color = textColor.copy(alpha = 0.7f),
        )
    }
}

// endregion

// region Explore

private class ExploreTile(
    val key: String,
    val title: String,
    val imageUrl: String?,
    val onClick: () -> Unit,
)

@Composable
private fun ExploreCard(
    song: PlayerViewModel.SongUiModel,
    viewModel: PlayerViewModel,
    textColor: Color,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToAlbum: (String) -> Unit,
) {
    val mainArtist = song.artists.firstOrNull { !it.id.isNullOrBlank() } ?: song.artists.firstOrNull()
    val songsBy = mainArtist?.let { stringResource(Res.string.player_songs_by, it.name) }
    val similar = stringResource(Res.string.player_similar_to, song.title)
    val tiles =
        buildList {
            val artistId = mainArtist?.id?.takeIf { it.isNotBlank() }
            if (mainArtist != null && artistId != null && songsBy != null) {
                add(ExploreTile("artist", songsBy, mainArtist.thumbnail ?: song.thumbnail) { onNavigateToArtist(artistId) })
            }
            if (!song.isLocal) {
                add(ExploreTile("radio", similar, song.thumbnail) { viewModel.startRadio(song.toSongItem()) })
            }
            val albumId = song.albumId?.takeIf { it.isNotBlank() }
            if (albumId != null) {
                add(ExploreTile("album", song.album ?: stringResource(Res.string.album), song.thumbnail) { onNavigateToAlbum(albumId) })
            }
        }
    if (tiles.isEmpty()) return
    InfoCard(
        title = mainArtist?.let { stringResource(Res.string.player_explore_artist, it.name) } ?: stringResource(Res.string.radio),
        textColor = textColor,
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(tiles, key = { it.key }) { tile ->
                Box(
                    modifier =
                        Modifier
                            .size(width = 140.dp, height = 176.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = tile.onClick),
                ) {
                    AsyncImage(url = tile.imageUrl, modifier = Modifier.fillMaxSize())
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.4f to Color.Transparent,
                                    1f to Color.Black.copy(alpha = 0.78f),
                                ),
                            ),
                    )
                    Text(
                        text = tile.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                    )
                }
            }
        }
    }
}

// endregion

// region Up next

@Composable
private fun UpNextCard(
    queueItems: List<PlayerViewModel.QueueItemUiModel>,
    queueEntryKeys: List<Long>,
    currentQueueIndex: Int,
    viewModel: PlayerViewModel,
    textColor: Color,
) {
    val start = currentQueueIndex + 1
    if (start <= 0 || start > queueItems.lastIndex) return
    val upcoming =
        remember(queueItems, currentQueueIndex) {
            queueItems.subList(start, minOf(queueItems.size, start + 10)).mapIndexed { offset, item -> start + offset to item }
        }
    InfoCard(title = stringResource(Res.string.up_next), textColor = textColor) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(upcoming, key = { (index, item) -> "$index:${item.id}" }) { (index, item) ->
                val entryKey = queueEntryKeys.getOrNull(index)
                Column(
                    modifier =
                        Modifier
                            .width(128.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .then(if (entryKey != null) Modifier.clickable { viewModel.playQueueEntry(entryKey) } else Modifier),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AsyncImage(
                        url = item.thumbnail,
                        modifier = Modifier.size(128.dp),
                        shape = RoundedCornerShape(12.dp),
                    )
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = textColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.artists,
                        style = MaterialTheme.typography.bodySmall,
                        color = textColor.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// endregion
