// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.melox.player.ui.component

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Icon size inside the 44dp top bar buttons, matching the glass navigation rail toggle. */
internal fun Modifier.topBarIconSize(): Modifier = size(TopBarIconSize)

internal val TopBarIconSize = 28.dp

@Composable
internal fun navigationBackIcon(): ImageVector = MiuixIcons.Symbol.ChevronBackward.toImageVector()
