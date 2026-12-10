package org.schabi.newpipe.ui.theme;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.AppCompatAutoCompleteTextView;
import androidx.appcompat.widget.AppCompatButton;
import androidx.appcompat.widget.AppCompatCheckBox;
import androidx.appcompat.widget.AppCompatCheckedTextView;
import androidx.appcompat.widget.AppCompatEditText;
import androidx.appcompat.widget.AppCompatMultiAutoCompleteTextView;
import androidx.appcompat.widget.AppCompatRadioButton;
import androidx.appcompat.widget.AppCompatTextView;
import androidx.appcompat.widget.AppCompatToggleButton;

import com.google.android.material.theme.MaterialComponentsViewInflater;

import java.lang.reflect.Constructor;
import java.util.HashMap;
import java.util.Map;

/**
 * Inflates views as Material does, then puts every text view on the app's type scale and
 * typeface ({@link TypeScale}). Installed by the themes' {@code viewInflaterClass}.
 */
public class AppViewInflater extends MaterialComponentsViewInflater {
    /** Custom text view classes by tag name; null value: not a text view (or not loadable). */
    private static final Map<String, Constructor<? extends TextView>> CUSTOM = new HashMap<>();

    @NonNull
    @Override
    protected AppCompatTextView createTextView(final Context context, final AttributeSet attrs) {
        return scaled(super.createTextView(context, attrs));
    }

    @NonNull
    @Override
    protected AppCompatButton createButton(@NonNull final Context context,
                                           @NonNull final AttributeSet attrs) {
        return scaled(super.createButton(context, attrs));
    }

    @NonNull
    @Override
    protected AppCompatEditText createEditText(final Context context, final AttributeSet attrs) {
        return scaled(super.createEditText(context, attrs));
    }

    @NonNull
    @Override
    protected AppCompatCheckBox createCheckBox(final Context context, final AttributeSet attrs) {
        return scaled(super.createCheckBox(context, attrs));
    }

    @NonNull
    @Override
    protected AppCompatRadioButton createRadioButton(final Context context,
                                                     final AttributeSet attrs) {
        return scaled(super.createRadioButton(context, attrs));
    }

    @NonNull
    @Override
    protected AppCompatCheckedTextView createCheckedTextView(final Context context,
                                                             final AttributeSet attrs) {
        return scaled(super.createCheckedTextView(context, attrs));
    }

    @NonNull
    @Override
    protected AppCompatAutoCompleteTextView createAutoCompleteTextView(
            @NonNull final Context context, @Nullable final AttributeSet attrs) {
        return scaled(super.createAutoCompleteTextView(context, attrs));
    }

    @NonNull
    @Override
    protected AppCompatMultiAutoCompleteTextView createMultiAutoCompleteTextView(
            final Context context, final AttributeSet attrs) {
        return scaled(super.createMultiAutoCompleteTextView(context, attrs));
    }

    @NonNull
    @Override
    protected AppCompatToggleButton createToggleButton(final Context context,
                                                       final AttributeSet attrs) {
        return scaled(super.createToggleButton(context, attrs));
    }

    /** Text views AppCompat doesn't know by name (the app's and libraries' own classes). */
    @Nullable
    @Override
    protected View createView(final Context context, final String name,
                              final AttributeSet attrs) {
        final Constructor<? extends TextView> constructor = constructor(context, name);
        if (constructor == null) {
            return null;
        }
        try {
            return scaled(constructor.newInstance(context, attrs));
        } catch (final Exception e) {
            return null; // let the normal inflater create it
        }
    }

    @Nullable
    private static Constructor<? extends TextView> constructor(final Context context,
                                                               final String name) {
        synchronized (CUSTOM) {
            if (CUSTOM.containsKey(name)) {
                return CUSTOM.get(name);
            }
            Constructor<? extends TextView> found = null;
            try {
                final String className = name.indexOf('.') >= 0 ? name : "android.widget." + name;
                final Class<?> c = Class.forName(className, false, context.getClassLoader());
                if (TextView.class.isAssignableFrom(c)) {
                    found = c.asSubclass(TextView.class)
                            .getConstructor(Context.class, AttributeSet.class);
                }
            } catch (final ClassNotFoundException | NoSuchMethodException | LinkageError e) {
                found = null;
            }
            CUSTOM.put(name, found);
            return found;
        }
    }

    @NonNull
    private static <T extends TextView> T scaled(@NonNull final T view) {
        TypeScale.apply(view);
        return view;
    }
}
