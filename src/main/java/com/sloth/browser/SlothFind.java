package com.sloth.browser;

import android.app.Activity;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Find in page.
 *
 * <p>A search field that asks the engine's own finder, so matches are highlighted the way the page
 * itself highlights them rather than by anything drawn over it. The count comes from the finder's
 * result: {@code total} matches, {@code current} highlighted.</p>
 *
 * <p>The direction flags are read from the bytecode of this build, not guessed: {@code SessionFinder}'s
 * static flag table maps {@code 0} to "forward" and {@code 1} to "backwards" (bit 3 is linksOnly,
 * bit 1 matchCase, bit 2 wholeWord). One {@code find(String, int)} call with those flags is both the
 * first search and the step, which is why there is no separate next/previous method to call.</p>
 */
final class SlothFind {

    /** The bar, carrying the object that answers for it. */
    static final class Bar extends FrameLayout {
        SlothFind find;

        Bar(Activity activity) {
            super(activity);
        }
    }

    /** "forward" in this build's flag table: bit 0 clear. */
    static final int FORWARD = 0;
    /** "backwards": bit 0 set. Read from SessionFinder's static flag list, not guessed. */
    static final int BACKWARDS = 1;

    private final Activity activity;
    private final TextView count;
    private final EditText field;

    private SlothFind(Activity activity, TextView count, EditText field) {
        this.activity = activity;
        this.count = count;
        this.field = field;
    }

    /** The bar, hidden, with its field bound to the engine's finder. */
    static View build(final Activity activity, final Runnable onClose) {
        Bar bar = new Bar(activity);
        bar.setTag("find-bar");
        bar.setBackgroundColor(SlothTheme.surface());
        bar.setElevation(pixels(activity, 6));

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(pixels(activity, 10), pixels(activity, 6),
                pixels(activity, 6), pixels(activity, 6));

        final EditText field = new EditText(activity);
        field.setTag("find-field");
        field.setSingleLine(true);
        field.setHint("Find in page");
        field.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f);
        field.setMinHeight(pixels(activity, 48));
        field.setTextColor(SlothTheme.ink());
        field.setHintTextColor(SlothTheme.muted());
        android.graphics.drawable.GradientDrawable fieldBg =
                new android.graphics.drawable.GradientDrawable();
        fieldBg.setCornerRadius(pixels(activity, 16));
        fieldBg.setColor(SlothTheme.field());
        fieldBg.setStroke(Math.max(1, pixels(activity, 1)), SlothTheme.hairline(0x44));
        field.setBackground(fieldBg);
        field.setPadding(pixels(activity, 12), 0, pixels(activity, 12), 0);
        field.setContentDescription("Find in page");
        row.addView(field, new LinearLayout.LayoutParams(
                0, pixels(activity, 48), 1f));

        // up and down: matches run through the page top to bottom, so the arrows point
        // the way the page will move, not left and right like the bar's history arrows
        final View previous = step(activity, SlothIcons.Kind.BACK, 90f, "Previous match");
        final View next = step(activity, SlothIcons.Kind.FORWARD, 90f, "Next match");

        final TextView count = new TextView(activity);
        count.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12f);
        count.setTextColor(SlothTheme.ink());
        count.setPadding(pixels(activity, 8), 0, pixels(activity, 8), 0);
        count.setTag("find-count");
        count.setMinHeight(pixels(activity, 48));
        count.setGravity(android.view.Gravity.CENTER_VERTICAL);
        count.setContentDescription("Match count");
        count.setText("");
        row.addView(count, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        row.addView(previous);
        row.addView(next);

        View close = step(activity, SlothIcons.Kind.CLOSE, 0f, "Close find");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onClose.run();
            }
        });
        row.addView(close);

        bar.addView(row);
        final SlothFind find = new SlothFind(activity, count, field);
        field.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count2, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count2) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                find.search(s == null ? "" : s.toString(), FORWARD);
            }
        });
        bar.find = find;
        previous.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                find.search(field.getText() == null ? "" : field.getText().toString(), BACKWARDS);
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                find.search(field.getText() == null ? "" : field.getText().toString(), FORWARD);
            }
        });
        return bar;
    }

    /**
     * A small button around a drawn mark, the same strokes as the bar. A text glyph arrives
     * in the font's weight and sits on its baseline, a little off the middle of its box.
     */
    private static View step(Activity activity, SlothIcons.Kind kind, float turn,
            String description) {
        android.widget.FrameLayout button = new android.widget.FrameLayout(activity);
        button.setContentDescription(description);
        button.setClickable(true);
        button.setFocusable(true);
        android.graphics.drawable.StateListDrawable press =
                new android.graphics.drawable.StateListDrawable();
        android.graphics.drawable.GradientDrawable pressed =
                new android.graphics.drawable.GradientDrawable();
        pressed.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        pressed.setColor(SlothTheme.lineAt(0x33));
        android.graphics.drawable.GradientDrawable idle =
                new android.graphics.drawable.GradientDrawable();
        idle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        idle.setColor(0);
        press.addState(new int[]{android.R.attr.state_pressed}, pressed);
        press.addState(new int[]{}, idle);
        button.setBackground(press);
        int size = pixels(activity, 48);
        button.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        SlothIcons mark = SlothIcons.decorative(activity, kind, 18, SlothTheme.ink());
        mark.setRotation(turn);
        android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(
                mark.getLayoutParams().width, mark.getLayoutParams().height, Gravity.CENTER);
        button.addView(mark, lp);
        return button;
    }

    /** Ask the engine for this query, or for the next match in flags' direction. */
    private void search(String query, int flags) {
        String text = query.trim();
        if (text.length() == 0) {
            count.setText("");
            clear(activity);
            return;
        }
        try {
            Object finder = finder();
            Object result = finder.getClass()
                    .getMethod("find", String.class, int.class)
                    .invoke(finder, text, flags);
            SlothResult.listen(result, new SlothResult.Value() {
                @Override
                public void onValue(Object found) {
                    report(found);
                }
            });
        } catch (Throwable t) {
            SlothLog.note("find unavailable: " + t.getClass().getSimpleName());
            count.setText("unavailable");
        }
    }

    /** Put every highlight away. Called on an empty field and when the bar closes. */
    static void clear(Activity activity) {
        try {
            Object session = session(activity);
            call(call(session, "getFinder"), "clear");
        } catch (Throwable t) {
            SlothLog.swallow("SlothFind.clear", t);
            // a finder that is not there has nothing to clear
        }
    }

    /** The finder's answer: total matches and which one is highlighted. */
    private void report(Object found) {
        try {
            int total = field(found, "total");
            int current = field(found, "current");
            if (total <= 0) {
                count.setText("no matches");
                count.setContentDescription("No matches");
            } else {
                String said = (current <= 0 ? 1 : current) + " of " + total;
                count.setText(said);
                count.setContentDescription(said + " matches");
            }
        } catch (Throwable t) {
            SlothLog.swallow("SlothFind.report", t);
            count.setText("");
        }
    }

    private static int field(Object holder, String name) throws Exception {
        java.lang.reflect.Field f = holder.getClass().getField(name);
        Object value = f.get(holder);
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    private Object finder() throws Exception {
        return call(session(activity), "getFinder");
    }

    /** The engine view in this window answers for the page: GeckoView.getSession(). */
    static Object session(Activity activity) throws Exception {
        java.util.ArrayDeque<View> queue = new java.util.ArrayDeque<>();
        View root = activity.findViewById(android.R.id.content);
        if (root != null) {
            queue.add(root);
        }
        for (int guard = 0; guard < 400 && !queue.isEmpty(); guard++) {
            View view = queue.removeFirst();
            if ("org.mozilla.geckoview.GeckoView".equals(view.getClass().getName())) {
                Object session = call(view, "getSession");
                if (session != null) {
                    return session;
                }
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.add(group.getChildAt(i));
                }
            }
        }
        throw new IllegalStateException("no engine view in this window");
    }

    private static Object call(Object target, String name) throws Exception {
        java.lang.reflect.Method m = target.getClass().getMethod(name);
        m.setAccessible(true);
        return m.invoke(target);
    }

    private static int pixels(Activity activity, int dp) {
        return Math.round(dp * activity.getResources().getDisplayMetrics().density);
    }
}
