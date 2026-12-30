package com.sloth.browser;

import android.app.Activity;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The tabs tray: a full-screen grid, the way Firefox for Android 162 shows open tabs.
 * Normal and Private are separate sections. A sideways swipe closes a tab.
 */
final class SlothTabsTray {

    interface Host {
        ViewGroup strip();

        void pick(View chip);

        void close(View chip);

        void newTab();

        void closeAll();

        void dismiss();
    }

    private SlothTabsTray() {
    }

    static View build(final Activity activity, final Host host) {
        FrameLayout page = new FrameLayout(activity);
        page.setTag("tabs-tray");
        page.setBackgroundColor(SlothTheme.bg());
        page.setClickable(true);

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(activity, 16), dp(activity, 12) + SlothShell.modalTopPx(activity),
                dp(activity, 16), dp(activity, 12) + SlothShell.modalBottomPx(activity));

        LinearLayout head = new LinearLayout(activity);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(activity, "Tabs", 22f, true);
        title.setTag("tabs-title");
        head.addView(title, new LinearLayout.LayoutParams(0, dp(activity, 48), 1f));
        TextView closeAll = text(activity, "Close all", 14f, true);
        closeAll.setTag("tabs-close-all");
        closeAll.setContentDescription("Close all tabs");
        closeAll.setGravity(Gravity.CENTER);
        closeAll.setMinHeight(dp(activity, 48));
        closeAll.setTextColor(SlothTheme.readableAccent());
        closeAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.closeAll();
            }
        });
        head.addView(closeAll);
        TextView done = text(activity, "Done", 14f, true);
        done.setContentDescription("Close the tabs tray");
        done.setGravity(Gravity.CENTER);
        done.setMinWidth(dp(activity, 64));
        done.setMinHeight(dp(activity, 48));
        done.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.dismiss();
            }
        });
        head.addView(done);
        column.addView(head);

        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setTag("tabs-body");
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(body);
        column.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView add = text(activity, "New tab", 16f, true);
        add.setTag("tabs-new");
        add.setContentDescription("Open a new tab");
        add.setGravity(Gravity.CENTER);
        add.setMinHeight(dp(activity, 52));
        add.setTextColor(SlothTheme.accentInk());
        add.setBackground(fill(activity, SlothTheme.accentFill()));
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.newTab();
            }
        });
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 52));
        addLp.topMargin = dp(activity, 8);
        column.addView(add, addLp);

        page.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return page;
    }

    static void fill(Activity activity, View page, Host host) {
        LinearLayout body = page.findViewWithTag("tabs-body");
        if (body == null) {
            return;
        }
        body.removeAllViews();
        ViewGroup strip = host.strip();
        java.util.ArrayList<View> normal = new java.util.ArrayList<>();
        java.util.ArrayList<View> privateTabs = new java.util.ArrayList<>();
        if (strip != null) {
            for (int i = 0; i < strip.getChildCount(); i++) {
                View chip = strip.getChildAt(i);
                if (isPrivate(chip)) {
                    privateTabs.add(chip);
                } else {
                    normal.add(chip);
                }
            }
        }
        section(activity, body, host, "Normal", normal);
        section(activity, body, host, "Private", privateTabs);
        TextView title = page.findViewWithTag("tabs-title");
        int count = normal.size() + privateTabs.size();
        if (title != null) {
            title.setText(count == 1 ? "1 tab" : count + " tabs");
        }
    }

    private static void section(Activity activity, LinearLayout body, final Host host,
                                String name, java.util.List<View> chips) {
        TextView head = text(activity, name, 13f, true);
        head.setTextColor(SlothTheme.muted());
        head.setPadding(0, dp(activity, 12), 0, dp(activity, 8));
        body.addView(head);
        if (chips.isEmpty()) {
            TextView empty = text(activity, "No " + name.toLowerCase(java.util.Locale.UK) + " tabs",
                    14f, false);
            empty.setTextColor(SlothTheme.muted());
            empty.setMinHeight(dp(activity, 48));
            body.addView(empty);
            return;
        }
        LinearLayout row = null;
        for (int i = 0; i < chips.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                body.addView(row);
            }
            LinearLayout.LayoutParams lp = cardLp(activity);
            if (chips.size() % 2 == 1 && i == chips.size() - 1) {
                lp.width = 0;
                lp.weight = 1f;
            }
            row.addView(card(activity, host, chips.get(i)), lp);
            if (chips.size() % 2 == 1 && i == chips.size() - 1) {
                View spacer = new View(activity);
                row.addView(spacer, cardLp(activity));
            }
        }
    }

    private static View card(final Activity activity, final Host host, final View chip) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setTag("tab-card");
        card.setBackground(fill(activity, chip.isSelected() ? SlothTheme.card() : SlothTheme.surface()));
        card.setPadding(dp(activity, 12), dp(activity, 12), dp(activity, 12), dp(activity, 12));
        card.setMinimumHeight(dp(activity, 112));
        String title = titleOf(chip);
        TextView name = text(activity, title, 15f, true);
        name.setMaxLines(2);
        card.addView(name);
        TextView mark = text(activity, chip.isSelected() ? "Current tab" : "Open tab", 12f, false);
        mark.setTextColor(chip.isSelected() ? SlothTheme.readableAccent() : SlothTheme.muted());
        card.addView(mark);
        TextView close = text(activity, "Close", 13f, true);
        close.setContentDescription("Close " + title);
        close.setMinHeight(dp(activity, 48));
        close.setGravity(Gravity.CENTER_VERTICAL);
        close.setTextColor(SlothTheme.readableAccent());
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.close(chip);
            }
        });
        card.addView(close);
        card.setContentDescription(title + (chip.isSelected() ? ", current tab" : ""));
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.pick(chip);
            }
        });
        card.setOnTouchListener(new View.OnTouchListener() {
            float downX;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    downX = event.getX();
                    return false;
                }
                if (event.getActionMasked() == MotionEvent.ACTION_UP
                        && Math.abs(event.getX() - downX) > dp(activity, 72)) {
                    host.close(chip);
                    return true;
                }
                return false;
            }
        });
        return card;
    }

    private static boolean isPrivate(View chip) {
        Object tag = chip.getTag();
        if (tag != null && String.valueOf(tag).toLowerCase(java.util.Locale.UK).contains("private")) {
            return true;
        }
        CharSequence description = chip.getContentDescription();
        return description != null
                && description.toString().toLowerCase(java.util.Locale.UK).contains("private");
    }

    private static String titleOf(View chip) {
        if (chip instanceof TextView) {
            CharSequence text = ((TextView) chip).getText();
            if (text != null && text.toString().trim().length() > 0) {
                return text.toString().trim();
            }
        }
        CharSequence description = chip.getContentDescription();
        if (description != null && description.toString().trim().length() > 0) {
            return description.toString().trim();
        }
        return "Tab";
    }

    private static LinearLayout.LayoutParams cardLp(Activity activity) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.rightMargin = dp(activity, 8);
        lp.bottomMargin = dp(activity, 8);
        return lp;
    }

    private static TextView text(Activity activity, String value, float size, boolean bold) {
        TextView view = new TextView(activity);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(SlothTheme.ink());
        if (bold) {
            view.setTypeface(view.getTypeface(), android.graphics.Typeface.BOLD);
        }
        return view;
    }

    private static android.graphics.drawable.GradientDrawable fill(Activity activity, int color) {
        android.graphics.drawable.GradientDrawable shape =
                new android.graphics.drawable.GradientDrawable();
        shape.setCornerRadius(dp(activity, 18));
        shape.setColor(color);
        shape.setStroke(Math.max(1, dp(activity, 1)), SlothTheme.hairline(0x33));
        return shape;
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
