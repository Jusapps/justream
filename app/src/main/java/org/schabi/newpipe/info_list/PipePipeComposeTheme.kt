package org.schabi.newpipe.info_list

import android.content.Context
import androidx.compose.runtime.Composable
import org.schabi.newpipe.ui.theme.PlaYtTheme

/** Kept for existing callers; the app-wide Compose theme is [PlaYtTheme]. */
@Composable
fun PipePipeComposeTheme(
    context: Context,
    content: @Composable () -> Unit
) = PlaYtTheme(context, content)
