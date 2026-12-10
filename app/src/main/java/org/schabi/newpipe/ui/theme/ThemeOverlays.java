package org.schabi.newpipe.ui.theme;

import android.content.Context;
import android.content.res.Resources;

import androidx.annotation.NonNull;
import androidx.annotation.StyleRes;
import androidx.preference.PreferenceManager;

import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.NewPipe;
import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.util.ServiceHelper;
import org.schabi.newpipe.util.ThemeHelper;

/**
 * The app's accent, applied right after PipePipe's per-service theme.
 *
 * <p>Order of priority, lowest first:</p>
 * <ol>
 *     <li>the service's accent: one hue per service, every coloured part built from it
 *     (palettes in {@code colors_palette.xml}, overlays in {@code styles_design.xml});</li>
 *     <li>eye protection (a setting): no colour at all, ink on paper;</li>
 *     <li>plugin themes and wallpaper colours (settings), which
 *     {@link ThemeHelper#setTheme(Context, int)} applies after this.</li>
 * </ol>
 */
public final class ThemeOverlays {
    private ThemeOverlays() { }

    /**
     * @param serviceId the service whose accent to use; -1 for the selected service
     */
    public static void apply(@NonNull final Context context, final int serviceId) {
        final boolean light = ThemeHelper.isLightThemeSelected(context);
        final boolean black = !light && ThemeHelper.isBlackThemeSelected(context);
        final Resources.Theme theme = context.getTheme();

        theme.applyStyle(eyeProtection(context)
                ? (light ? R.style.ThemeOverlay_App_Mono_Light
                        : black ? R.style.ThemeOverlay_App_Mono_Black
                        : R.style.ThemeOverlay_App_Mono_Dark)
                : serviceAccent(context, serviceId, light), true);
        theme.applyStyle(light ? R.style.ThemeOverlay_App_StatusBar_Light
                : black ? R.style.ThemeOverlay_App_StatusBar_Black
                : R.style.ThemeOverlay_App_StatusBar_Dark, true);
    }

    private static boolean eyeProtection(@NonNull final Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(
                context.getString(R.string.enable_eye_protection_key), false);
    }

    @StyleRes
    private static int serviceAccent(@NonNull final Context context, final int serviceId,
                                     final boolean light) {
        final int id = serviceId >= 0 ? serviceId : ServiceHelper.getSelectedServiceId(context);
        String name = "";
        try {
            name = NewPipe.getService(id).getServiceInfo().getName();
        } catch (final ExtractionException | RuntimeException ignored) {
            // unknown service (e.g. one from a plugin that went away): default accent
        }
        switch (name) {
            case "BiliBili":
                return light ? R.style.ThemeOverlay_App_Accent_BiliBili_Light
                        : R.style.ThemeOverlay_App_Accent_BiliBili_Dark;
            case "NicoNico":
                return light ? R.style.ThemeOverlay_App_Accent_NicoNico_Light
                        : R.style.ThemeOverlay_App_Accent_NicoNico_Dark;
            default: // YouTube and anything new
                return light ? R.style.ThemeOverlay_App_Accent_Default_Light
                        : R.style.ThemeOverlay_App_Accent_Default_Dark;
        }
    }
}
