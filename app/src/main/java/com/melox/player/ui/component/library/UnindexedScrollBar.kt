package com.melox.player.ui.component.library

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.VerticalScrollBar
import top.yukonga.miuix.kmp.basic.rememberScrollBarAdapter
import top.yukonga.miuix.kmp.interfaces.ExperimentalScrollBarApi

@OptIn(ExperimentalScrollBarApi::class)
@Composable
internal fun UnindexedScrollBar(
    state: ScrollableState,
    contentPadding: PaddingValues,
    scrollBehavior: ScrollBehavior,
    modifier: Modifier = Modifier,
) {
    VerticalScrollBar(
        adapter = rememberScrollBarAdapter(state),
        modifier = modifier.fillMaxHeight(),
        trackPadding = contentPadding,
        topAppBarScrollBehavior = scrollBehavior,
    )
}
