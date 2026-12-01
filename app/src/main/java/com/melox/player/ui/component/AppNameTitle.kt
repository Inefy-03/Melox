package com.melox.player.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.melox.player.R
import top.yukonga.miuix.kmp.basic.Text

@Composable
internal fun AppNameTitle(
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    Text(
        text = stringResource(R.string.app_name),
        modifier = modifier,
        color = color,
        fontWeight = FontWeight.Bold,
        fontSize = 35.sp,
    )
}
