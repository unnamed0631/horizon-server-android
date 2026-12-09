package dev.horizon.s9;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.function.Consumer;

/** The look: one place for every colour, size and dimension. */
final class Ui {
    // Tokens.
    static final int BG = Color.parseColor("#0E1015");
    static final int SURFACE = Color.parseColor("#171B22");
    static final int SURFACE2 = Color.parseColor("#1F242E");
    static final int BORDER = Color.parseColor("#2A3140");
    static final int TEXT = Color.parseColor("#E8ECF2");
    static final int MUTED = Color.parseColor("#94A0B2");
    static final int ACCENT = Color.parseColor("#4C8DFF");
    static final int OK = Color.parseColor("#3DDC84");
    /** Paused: green, but not the green of a running server. */
    static final int PAUSED = Color.parseColor("#58B98A");
    static final int WARN = Color.parseColor("#FFC857");
    static final int BAD = Color.parseColor("#FF5C5C");

    // Type scale, sp.
    static final float H1 = 26;
    static final float H2 = 20;
    static final float TITLE = 16;
    static final float BODY = 15;
    static final float SMALL = 13;
    static final float LABEL = 12;
    static final float SECTION = 11;

    // Dimensions, dp.
    static final int MARGIN = 16;
    static final int RADIUS = 18;
    static final int GAP = 12;
    static final int TOUCH = 48;

    private Ui() {}

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static GradientDrawable rounded(Context c, int colour, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(colour);
        d.setCornerRadius(dp(c, radius));
        return d;
    }

    static GradientDrawable bordered(Context c, int fill, int stroke, float radius) {
        GradientDrawable d = rounded(c, fill, radius);
        d.setStroke(Math.max(1, dp(c, 1)), stroke);
        return d;
    }

    static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    /** A card: rounded surface, 16 dp inside, 12 dp between. */
    static LinearLayout card(Context c) {
        LinearLayout l = column(c);
        l.setBackground(rounded(c, SURFACE, RADIUS));
        int p = dp(c, MARGIN);
        l.setPadding(p, p, p, p);
        ViewGroup.MarginLayoutParams lp = new ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, GAP);
        l.setLayoutParams(lp);
        return l;
    }

    static TextView text(Context c, String s, float size, int colour, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(colour);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0, 1.08f);
        return t;
    }

    static TextView section(Context c, String s) {
        TextView t = text(c, s.toUpperCase(), SECTION, MUTED, true);
        t.setLetterSpacing(0.12f);
        ViewGroup.MarginLayoutParams lp = new ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 10);
        lp.bottomMargin = dp(c, 8);
        lp.leftMargin = dp(c, 4);
        t.setLayoutParams(lp);
        return t;
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(BORDER);
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1))));
        return v;
    }

    /** A row: title and subtitle on the left, the control on the right. */
    static LinearLayout settingRow(Context c, String title, String subtitle) {
        LinearLayout row = row(c);
        row.setMinimumHeight(dp(c, TOUCH));
        row.setPadding(0, dp(c, 8), 0, dp(c, 8));
        LinearLayout labels = column(c);
        labels.addView(text(c, title, BODY, TEXT, false));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = text(c, subtitle, LABEL, MUTED, false);
            sub.setPadding(0, dp(c, 2), 0, 0);
            labels.addView(sub);
        }
        row.addView(labels, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    static View switchRow(Context c, String title, String subtitle, boolean on,
                          Consumer<Boolean> changed) {
        LinearLayout row = settingRow(c, title, subtitle);
        Switch s = new Switch(c);
        s.setChecked(on);
        s.setContentDescription(title);
        s.setOnCheckedChangeListener((v, checked) -> changed.accept(checked));
        row.addView(s);
        return row;
    }

    static class Stepper {
        final TextView value;
        final LinearLayout view;
        private final int min;
        private final int max;
        private final int step;
        private final Consumer<Integer> changed;
        private int current;

        Stepper(Context c, int initial, int min, int max, int step, Consumer<Integer> changed) {
            this.min = min;
            this.max = max;
            this.step = Math.max(1, step);
            this.changed = changed;
            this.current = clamp(initial);
            view = row(c);
            value = text(c, String.valueOf(current), BODY, TEXT, true);
            value.setMinWidth(dp(c, 52));
            value.setGravity(Gravity.CENTER);
            Button minus = step(c, "\u2212", -1);
            Button plus = step(c, "+", 1);
            view.addView(minus);
            view.addView(value);
            view.addView(plus);
        }

        int value() {
            return current;
        }

        private int clamp(int v) {
            int stepped = Math.round((float) v / step) * step;
            return Math.max(min, Math.min(max, stepped));
        }

        private Button step(Context c, String label, int direction) {
            Button b = new Button(c);
            b.setText(label);
            b.setTextSize(TITLE);
            b.setTextColor(TEXT);
            b.setBackground(rounded(c, SURFACE2, 10));
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setStateListAnimator(null);
            b.setPadding(dp(c, 8), 0, dp(c, 8), 0);
            b.setLayoutParams(new LinearLayout.LayoutParams(dp(c, TOUCH), dp(c, TOUCH)));
            b.setContentDescription((direction < 0 ? "Decrease" : "Increase") + " value");
            b.setOnClickListener(v -> {
                int next = clamp(current + direction * step);
                if (next == current) return;
                current = next;
                value.setText(String.valueOf(current));
                changed.accept(current);
            });
            return b;
        }
    }

    /**
     * A number you can type, with −/+ for one tap. The keyboard is the point: a stepper can only
     * walk to 20, and "max players" is a number people know.
     */
    static class NumberInput {
        final EditText edit;
        final LinearLayout view;
        private final int min;
        private final int max;
        private final Consumer<Integer> changed;
        private int current;

        NumberInput(Context c, int initial, int min, int max, Consumer<Integer> changed) {
            this.min = min;
            this.max = max;
            this.changed = changed;
            this.current = clamp(initial);
            view = row(c);
            edit = field(c, "", String.valueOf(current));
            edit.setInputType(InputType.TYPE_CLASS_NUMBER);
            edit.setSingleLine(true);
            edit.setGravity(Gravity.CENTER);
            edit.setMinWidth(dp(c, 64));
            edit.setContentDescription("Type a number from " + min + " to " + max);
            edit.addTextChangedListener(new android.text.TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(android.text.Editable s) {
                    if (changed != null) changed.accept(value());
                }
            });
            edit.setOnFocusChangeListener((v, hasFocus) -> {
                if (!hasFocus) write(value());
            });
            view.addView(step(c, "\u2212", -1));
            view.addView(edit);
            view.addView(step(c, "+", 1));
        }

        /** The number in the field, clamped to the range; an empty or bad field keeps the last. */
        int value() {
            try {
                current = clamp(Integer.parseInt(edit.getText().toString().trim()));
            } catch (Exception ignored) {
                // Keep what we had: a half-typed number is not a decision.
            }
            return current;
        }

        boolean valid() {
            try {
                int typed = Integer.parseInt(edit.getText().toString().trim());
                return typed >= min && typed <= max;
            } catch (Exception e) {
                return false;
            }
        }

        void write(int value) {
            current = clamp(value);
            String text = String.valueOf(current);
            if (!text.contentEquals(edit.getText())) edit.setText(text);
        }

        void setEnabled(boolean enabled) {
            edit.setEnabled(enabled);
            for (int i = 0; i < view.getChildCount(); i++) view.getChildAt(i).setEnabled(enabled);
            view.setAlpha(enabled ? 1f : 0.5f);
        }

        private int clamp(int v) {
            return Math.max(min, Math.min(max, v));
        }

        private Button step(Context c, String label, int direction) {
            Button b = new Button(c);
            b.setText(label);
            b.setTextSize(TITLE);
            b.setTextColor(TEXT);
            b.setBackground(rounded(c, SURFACE2, 10));
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setStateListAnimator(null);
            b.setPadding(dp(c, 8), 0, dp(c, 8), 0);
            b.setLayoutParams(new LinearLayout.LayoutParams(dp(c, TOUCH), dp(c, TOUCH)));
            b.setContentDescription(direction < 0 ? "Decrease" : "Increase");
            b.setOnClickListener(v -> {
                int next = clamp(value() + direction);
                if (next == current && String.valueOf(next).contentEquals(edit.getText())) return;
                write(next);
                if (changed != null) changed.accept(next);
            });
            return b;
        }
    }

    static Button primary(Context c, String label, Runnable click) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(TITLE);
        // Dark text on the accent: white would not reach 4.5:1 on #4C8DFF.
        b.setTextColor(BG);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(rounded(c, ACCENT, 14));
        b.setStateListAnimator(null);
        b.setMinHeight(dp(c, TOUCH));
        b.setOnClickListener(v -> click.run());
        return b;
    }

    static Button secondary(Context c, String label, Runnable click) {
        Button b = new Button(c);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(SMALL + 1);
        b.setTextColor(TEXT);
        b.setBackground(bordered(c, SURFACE2, BORDER, 12));
        b.setStateListAnimator(null);
        b.setMinHeight(dp(c, TOUCH));
        b.setOnClickListener(v -> click.run());
        return b;
    }

    static Button danger(Context c, String label, Runnable click) {
        Button b = secondary(c, label, click);
        b.setTextColor(BAD);
        return b;
    }

    /** A glyph button, 48 by 48 dp, with a description for TalkBack. */
    static TextView icon(Context c, String glyph, String description, Runnable click) {
        return icon(c, glyph, 22, description, click);
    }

    /** The same, at another glyph size: the title bar's Back needs a bigger mark. */
    static TextView icon(Context c, String glyph, float size, String description, Runnable click) {
        TextView t = text(c, glyph, size, TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setContentDescription(description);
        t.setClickable(true);
        t.setFocusable(true);
        TypedArray a = c.getTheme().obtainStyledAttributes(
                new int[]{android.R.attr.selectableItemBackgroundBorderless});
        t.setBackgroundResource(a.getResourceId(0, 0));
        a.recycle();
        t.setMinWidth(dp(c, TOUCH));
        t.setMinHeight(dp(c, TOUCH));
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(c, TOUCH), dp(c, TOUCH)));
        t.setOnClickListener(v -> click.run());
        return t;
    }

    static TextView chip(Context c, String label, Runnable click) {
        TextView t = text(c, label, SMALL, TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(c, SURFACE2, 12));
        t.setPadding(dp(c, 14), dp(c, 10), dp(c, 14), dp(c, 10));
        t.setMinHeight(dp(c, TOUCH));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setOnClickListener(v -> click.run());
        return t;
    }

    static EditText field(Context c, String hint, String value) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setText(value);
        e.setTextSize(BODY);
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setBackground(rounded(c, SURFACE2, 12));
        e.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        return e;
    }

    static View spacer(Context c, int height) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, height)));
        return v;
    }

    /** No spinner without a label. */
    static LinearLayout loading(Context c, String label) {
        LinearLayout box = row(c);
        box.setPadding(0, dp(c, 12), 0, dp(c, 12));
        ProgressBar bar = new ProgressBar(c);
        bar.setIndeterminate(true);
        bar.getIndeterminateDrawable().setColorFilter(ACCENT,
                android.graphics.PorterDuff.Mode.SRC_IN);
        bar.setLayoutParams(new LinearLayout.LayoutParams(dp(c, 24), dp(c, 24)));
        box.addView(bar);
        TextView text = text(c, label, BODY, TEXT, false);
        text.setPadding(dp(c, 12), 0, 0, 0);
        box.addView(text, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return box;
    }

    /** An empty state: a title, a sentence, and the way out. */
    static LinearLayout empty(Context c, String title, String body, String action,
                              Runnable click) {
        LinearLayout card = card(c);
        card.addView(text(c, title, H2, TEXT, true));
        TextView b = text(c, body, SMALL, MUTED, false);
        b.setPadding(0, dp(c, 6), 0, dp(c, 14));
        card.addView(b);
        if (action != null && click != null) card.addView(primary(c, action, click));
        return card;
    }

    static void fadeIn(View view) {
        view.setAlpha(0f);
        view.animate().alpha(1f).setDuration(160).start();
    }

    /** A thin usage bar: the engine's RSS against its budget. */
    static class Bar extends View {
        private final android.graphics.Paint paint = new android.graphics.Paint(
                android.graphics.Paint.ANTI_ALIAS_FLAG);
        private float ratio;
        private int fill = ACCENT;

        Bar(Context c) {
            super(c);
            setBackgroundColor(SURFACE2);
            setMinimumHeight(dp(c, 4));
        }

        void set(float ratio, int colour) {
            this.ratio = Math.max(0f, Math.min(1f, ratio));
            this.fill = colour;
            invalidate();
        }

        @Override
        protected void onDraw(android.graphics.Canvas canvas) {
            float radius = getHeight() / 2f;
            paint.setColor(SURFACE2);
            canvas.drawRoundRect(0, 0, getWidth(), getHeight(), radius, radius, paint);
            if (ratio > 0) {
                paint.setColor(fill);
                canvas.drawRoundRect(0, 0, Math.max(getHeight(), getWidth() * ratio),
                        getHeight(), radius, radius, paint);
            }
        }
    }
}
