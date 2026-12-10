package org.schabi.newpipe.ui.theme;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;
import android.util.TypedValue;
import android.widget.TextView;

import androidx.annotation.DimenRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.widget.TextViewCompat;

import org.schabi.newpipe.R;

/**
 * One type scale and one typeface for the whole app.
 *
 * <p>Every text view the app inflates (see {@link AppViewInflater}) is snapped to the nearest
 * step of the golden type scale in design_tokens.xml (type_xs ... type_3xl) and set in Inter,
 * keeping its weight and italics. Monospaced text (logs, codes) keeps its font. So layouts can
 * stay as upstream wrote them and still come out on the scale.</p>
 */
public final class TypeScale {
    private static final int[] STEPS = {R.dimen.type_xs, R.dimen.type_s, R.dimen.type_m,
            R.dimen.type_l, R.dimen.type_xl, R.dimen.type_2xl, R.dimen.type_3xl};

    @Nullable
    private static Typeface inter;

    private TypeScale() { }

    /** Snap {@code view}'s size to the scale and set it in Inter. */
    public static void apply(@NonNull final TextView view) {
        snapSize(view);
        snapFont(view);
    }

    /** Set an exact scale step and Inter at {@code weight} (400 regular ... 700 bold). */
    public static void style(@NonNull final TextView view, @DimenRes final int step,
                             final int weight) {
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                view.getResources().getDimension(step));
        view.setTypeface(inter(view.getContext(), weight, false));
    }

    /** Inter at a weight. */
    @NonNull
    public static Typeface inter(@NonNull final Context context, final int weight,
                                 final boolean italic) {
        if (inter == null) {
            inter = ResourcesCompat.getFont(context.getApplicationContext(), R.font.inter);
            if (inter == null) {
                inter = Typeface.DEFAULT;
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return Typeface.create(inter, weight, italic);
        }
        final int style = (weight >= 600 ? Typeface.BOLD : Typeface.NORMAL)
                | (italic ? Typeface.ITALIC : Typeface.NORMAL);
        return Typeface.create(inter, style);
    }

    private static void snapSize(@NonNull final TextView view) {
        if (TextViewCompat.getAutoSizeTextType(view) != TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE) {
            return;
        }
        final float size = view.getTextSize();
        if (size <= 0) {
            return;
        }
        float best = size;
        double bestDistance = Double.MAX_VALUE;
        for (final int step : STEPS) {
            final float px = view.getResources().getDimension(step);
            // distance on a log scale: 14 is nearer 13 than 16, 18 nearer 20 than 16
            final double distance = Math.abs(Math.log(px / size));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = px;
            }
        }
        if (Math.abs(best - size) > 0.5f) {
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, best);
        }
    }

    private static void snapFont(@NonNull final TextView view) {
        final Typeface current = view.getTypeface();
        final int style = current != null ? current.getStyle() : Typeface.NORMAL;
        if (current != null
                && current.equals(Typeface.create(Typeface.MONOSPACE, style))) {
            return;
        }
        final int weight;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && current != null) {
            final int w = current.getWeight();
            weight = (style & Typeface.BOLD) != 0 ? Math.max(w, 700) : w;
        } else {
            weight = (style & Typeface.BOLD) != 0 ? 700 : 400;
        }
        view.setTypeface(inter(view.getContext(), snapWeight(weight),
                (style & Typeface.ITALIC) != 0));
    }

    /** Inter is bundled at 400, 500, 600 and 700. */
    private static int snapWeight(final int weight) {
        if (weight <= 450) {
            return 400;
        } else if (weight <= 550) {
            return 500;
        } else if (weight <= 650) {
            return 600;
        }
        return 700;
    }
}
