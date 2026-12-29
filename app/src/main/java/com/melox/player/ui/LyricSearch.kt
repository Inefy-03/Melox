package com.melox.player.ui

import com.melox.player.model.AppSettings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.data.repository.IndexedLine
import com.melox.player.data.repository.LyricSearchIndex
import com.melox.player.ui.component.library.LibrarySearchResult
import com.melox.player.ui.component.library.LocalSongListArtworkVisible
import com.melox.player.model.*
import com.melox.player.ui.component.library.formatDuration
import top.yukonga.miuix.kmp.glass.GlassTabRow
import top.yukonga.miuix.kmp.glass.GlassTabRowDefaults
import kotlinx.coroutines.*
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun SearchTabs(
    lyrics: Boolean,
    backdrop: top.yukonga.miuix.kmp.blur.Backdrop?,
    surfaceAlpha: Float,
    modifier: Modifier = Modifier,
    select: (Boolean) -> Unit,
) {
    GlassTabRow(
        tabs = listOf(stringResource(R.string.navigation_music), stringResource(R.string.settings_lyrics_title)),
        selectedIndex = if (lyrics) 1 else 0,
        onSelect = { select(it == 1) },
        backdrop = backdrop,
        surfaceAlpha = surfaceAlpha,
        colors = GlassTabRowDefaults.neutralColors(),
        height = GlassTabRowDefaults.NeutralHeight,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
internal fun SearchResultsPager(
    lyrics: Boolean,
    songsReady: Boolean,
    lyricsReady: Boolean,
    content: @Composable (Int) -> Unit,
) {
    val pager = rememberPagerState(pageCount = { 2 })
    val navigation = rememberPlayerPagerState(pager)
    val ready = if (lyrics) lyricsReady else songsReady
    LaunchedEffect(lyrics, ready) {
        if (ready) navigation.animateToPage(if (lyrics) 1 else 0)
    }
    HorizontalPager(
        state = pager,
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.Top,
        userScrollEnabled = false,
        beyondViewportPageCount = 1,
        overscrollEffect = null,
    ) { page -> content(page) }
}

internal class LyricMatches(
    val songs: LibrarySearchResult<MusicTrack>,
    val lines: Map<String, List<IndexedLine>>,
)

@Composable
internal fun rememberLyricMatches(index: LyricSearchIndex, tracks: List<MusicTrack>, query: String, settings: AppSettings): LyricMatches {
    val keyword = query.trim()
    val empty = remember(tracks) { LyricMatches(LibrarySearchResult("", emptyList(), tracks), emptyMap()) }
    var result by remember(tracks, settings.lyricsSourcePriority, settings.lyricsFormatPriority) {
        mutableStateOf(empty)
    }
    LaunchedEffect(keyword, tracks, settings.lyricsSourcePriority, settings.lyricsFormatPriority) {
        if (keyword.isEmpty()) {
            result = empty
            return@LaunchedEffect
        }
        delay(50)
        withContext(Dispatchers.IO) {
            var generation = -1L
            var search: LyricSearchIndex.Query? = null
            index.revision.collect { revision ->
                if (generation != revision.generation) {
                    generation = revision.generation
                    search = index.Query(keyword, tracks, settings)
                }
                val matches = try {
                    checkNotNull(search).read()
                } catch (_: android.database.sqlite.SQLiteException) {
                    emptyMap()
                }
                if (matches.isNotEmpty() || !revision.building) {
                    val displayed = tracks.filter { it.contentUri in matches }
                    val ready = LyricMatches(LibrarySearchResult(keyword, displayed, tracks), matches)
                    withContext(Dispatchers.Main) { result = ready }
                }
                if (revision.building) delay(100)
            }
        }
    }
    return if (keyword.isEmpty()) empty else result
}

private const val CollapsedLineCount = 3
private val TimestampWidth = 48.dp
private val TimestampGap = 12.dp
private val LyricInset = 16.dp
private val LyricVerticalPadding = 6.dp

@Composable
internal fun LyricMatchGroup(lines: List<IndexedLine>, keyword: String, play: (Long) -> Unit) {
    var expanded by rememberSaveable(keyword) { mutableStateOf(false) }
    Column {
        for (index in 0 until minOf(lines.size, CollapsedLineCount)) {
            val line = lines[index]
            LyricMatchRow(line, keyword) { play(line.start) }
        }
        if (lines.size > CollapsedLineCount) {
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Column {
                    for (index in CollapsedLineCount until lines.size) {
                        val line = lines[index]
                        LyricMatchRow(line, keyword) { play(line.start) }
                    }
                }
            }
            val start = if (LocalSongListArtworkVisible.current) LyricInset + TimestampWidth + TimestampGap else LyricInset
            Text(
                text = if (expanded) stringResource(R.string.lyric_matches_collapse)
                    else pluralStringResource(R.plurals.lyric_matches_expand, lines.size, lines.size),
                modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }
                    .padding(start = start, end = LyricInset, top = LyricVerticalPadding, bottom = LyricVerticalPadding),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun LyricMatchRow(line: IndexedLine, keyword: String, play: () -> Unit) {
    val accent = MiuixTheme.colorScheme.primary
    val highlighted = remember(line.text, keyword, accent) {
        buildAnnotatedString {
            append(line.text)
            var start = line.text.indexOf(keyword, ignoreCase = true)
            while (start >= 0 && keyword.isNotEmpty()) {
                val end = start + keyword.length
                addStyle(SpanStyle(color = accent), start, end)
                start = line.text.indexOf(keyword, end, ignoreCase = true)
            }
        }
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = play)
            .padding(horizontal = LyricInset, vertical = LyricVerticalPadding),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        if (LocalSongListArtworkVisible.current) {
            Text(
                formatDuration(line.start),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.width(TimestampWidth),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.width(TimestampGap))
        }
        Text(highlighted, style = MiuixTheme.textStyles.headline2, color = MiuixTheme.colorScheme.onSurface)
    }
}
