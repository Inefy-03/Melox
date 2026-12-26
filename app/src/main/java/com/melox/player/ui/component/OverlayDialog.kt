package com.melox.player.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.melox.player.R
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.layout.DialogDefaults
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDialogDefaults
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun OverlayDialog(
    show: Boolean,
    modifier: Modifier = Modifier,
    title: String? = null,
    titleColor: Color = DialogDefaults.titleColor(),
    summary: String? = null,
    summaryColor: Color = DialogDefaults.summaryColor(),
    backgroundColor: Color = GlassDialogDefaults.containerColor(),
    enableWindowDim: Boolean = true,
    onDismissRequest: (() -> Unit)? = null,
    onDismissFinished: (() -> Unit)? = null,
    outsideMargin: DpSize = DialogDefaults.outsideMargin,
    insideMargin: DpSize = DialogDefaults.insideMargin,
    defaultWindowInsetsPadding: Boolean = true,
    maxWidth: Dp = DialogDefaults.MaxWidth,
    largeScreen: Boolean? = null,
    cornerRadius: Dp? = null,
    dimColor: Color = GlassDialogDefaults.ScrimColor,
    content: @Composable () -> Unit,
) {
    GlassDialog(
        show = show,
        backdrop = LocalBottomSheetBlurBackdrop.current,
        modifier = modifier,
        title = title,
        titleColor = titleColor,
        summary = summary,
        summaryColor = summaryColor,
        containerColor = backgroundColor,
        enableWindowDim = enableWindowDim,
        onDismissRequest = onDismissRequest ?: {},
        onDismissFinished = rememberRootOverlayDismissFinished(show, onDismissFinished),
        outsideMargin = outsideMargin,
        insideMargin = insideMargin,
        defaultWindowInsetsPadding = defaultWindowInsetsPadding,
        renderInRootScaffold = true,
        maxWidth = maxWidth,
        largeScreen = largeScreen,
        cornerRadius = cornerRadius,
        dimColor = dimColor,
        content = { CompositionLocalProvider(LocalTopBarScrollContent provides null, content = content) },
    )
}

@Composable
internal fun OverlayTextFieldDialog(
    show: Boolean,
    title: String,
    state: TextFieldState,
    label: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    requestFocusOnShow: Boolean = true,
    confirmEnabled: Boolean = true,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    val focus = remember { FocusRequester() }
    OverlayDialog(show = show, modifier = modifier, title = title, onDismissRequest = onDismiss) {
        LaunchedEffect(show, requestFocusOnShow) {
            if (show && requestFocusOnShow) focus.requestFocus()
        }
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            GlassTextField(
                state = state,
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                label = label,
                useLabelAsPlaceholder = true,
                inputTransformation = inputTransformation,
                keyboardOptions = keyboardOptions,
                lineLimits = TextFieldLineLimits.SingleLine,
                trailingIcon = trailingIcon,
            )
            OverlayDialogActions(
                dismissText = stringResource(R.string.clear_queue_confirm_cancel),
                confirmText = stringResource(R.string.clear_queue_confirm_confirm),
                onDismiss = onDismiss,
                onConfirm = onConfirm,
                confirmEnabled = confirmEnabled,
            )
        }
    }
}

@Composable
internal fun OverlayDialogActions(
    dismissText: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    confirmRole: GlassDialogButtonRole = GlassDialogButtonRole.Primary,
    dismissEnabled: Boolean = true,
    confirmEnabled: Boolean = true,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GlassDialogButton(onClick = onDismiss, modifier = Modifier.weight(1f), enabled = dismissEnabled) {
            Text(dismissText, style = MiuixTheme.textStyles.button)
        }
        GlassDialogButton(
            onClick = onConfirm,
            modifier = Modifier.weight(1f),
            enabled = confirmEnabled,
            role = confirmRole,
        ) {
            Text(confirmText, style = MiuixTheme.textStyles.button)
        }
    }
}
