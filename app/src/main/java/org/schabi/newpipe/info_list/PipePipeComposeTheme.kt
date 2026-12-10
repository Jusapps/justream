package org.schabi.newpipe.info_list

import android.content.Context
import androidx.compose.runtime.Composable
import org.schabi.newpipe.ui.theme.AppTheme

/** Kept for existing callers; the app-wide Compose theme is [AppTheme]. */
@Composable
fun PipePipeComposeTheme(
    context: Context,
    content: @Composable () -> Unit
) = AppTheme(context, content)
