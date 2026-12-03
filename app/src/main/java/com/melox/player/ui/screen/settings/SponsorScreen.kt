package com.melox.player.ui.screen.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.ui.component.TopAppBar
import com.melox.player.ui.component.TopBarBackdrop
import com.melox.player.ui.component.PageCard as Card
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.melox.player.ui.component.PageScaffold
import com.melox.player.ui.component.navigationBackIcon
import com.melox.player.ui.component.topBarIconSize
import top.yukonga.miuix.kmp.squircle.squircleClip
import com.melox.player.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun SponsorScreen(
    bottomContentPadding: Dp,
    onBack: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()

    PageScaffold(
        topBar = {
            TopBarBackdrop {
                TopAppBar(
                    title = stringResource(R.string.about_sponsor_title),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = navigationBackIcon(),
                                contentDescription = stringResource(R.string.back),
                                modifier = Modifier.topBarIconSize(),
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .scrollEndHaptic()
                    .overScrollVertical(scrollBehavior = scrollBehavior)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                contentPadding = padding.adjustPadding(
                    start = { it + 12.dp },
                    top = { it + 12.dp },
                    end = { it + 12.dp },
                    bottom = { maxOf(it, bottomContentPadding) + 16.dp },
                ),
                overscrollEffect = null,
            ) {
                item(key = "sponsorshipCode") {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Card(
                            modifier = Modifier
                                .widthIn(max = 520.dp)
                                .fillMaxWidth()
                                .aspectRatio(1f),
                            cornerRadius = 20.dp,
                            insideMargin = PaddingValues(0.dp),
                        ) {
                            Image(
                                painter = painterResource(R.drawable.sponsorship_code),
                                contentDescription = stringResource(R.string.sponsor_code_description),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(14.dp)
                                    .squircleClip(10.dp),
                                contentScale = ContentScale.Fit,
                            )
                        }
                    }
                }
            }
        }
    }
}
