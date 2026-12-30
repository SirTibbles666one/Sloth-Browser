package com.sloth.browser;

import android.app.Activity;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Full-screen address search, in the same place Firefox opens it: tap the address,
 * then type. Suggestions come from open tabs, bookmarks and history.
 */
final class SlothSearch {

    interface Host {
        void go(String text);

        void close();

        String current();

        java.util.List<String[]> tabs();
    }

    private SlothSearch() {
    }

    static View build(final Activity activity, final Host host) {
        final FrameLayout page = new FrameLayout(activity);
        page.setTag("search-page");
        page.setBackgroundColor(SlothTheme.bg());
        page.setClickable(true);

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(activity, 12), dp(activity, 12) + SlothShell.modalTopPx(activity),
                dp(activity, 12), dp(activity, 12) + SlothShell.modalBottomPx(activity));

        LinearLayout head = new LinearLayout(activity);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView back = label(activity, "Back", 15f, SlothTheme.ink(), true);
        back.setContentDescription("Close search");
        back.setGravity(Gravity.CENTER);
        back.setMinHeight(dp(activity, 48));
        back.setMinWidth(dp(activity, 48));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.close();
            }
        });
        head.addView(back);

        final EditText field = new EditText(activity);
        field.setTag("search-field");
        field.setSingleLine(true);
        field.setHint("Search or enter address");
        field.setTextColor(SlothTheme.ink());
        field.setHintTextColor(SlothTheme.muted());
        field.setTextSize(16f);
        field.setMinHeight(dp(activity, 48));
        field.setImeOptions(EditorInfo.IME_ACTION_GO);
        field.setBackground(box(activity));
        field.setPadding(dp(activity, 12), 0, dp(activity, 12), 0);
        field.setContentDescription("Search or enter address");
        head.addView(field, new LinearLayout.LayoutParams(0, dp(activity, 48), 1f));

        final TextView clear = label(activity, "Clear", 14f, SlothTheme.readableAccent(), true);
        clear.setTag("search-clear");
        clear.setContentDescription("Clear the search field");
        clear.setGravity(Gravity.CENTER);
        clear.setMinHeight(dp(activity, 48));
        clear.setMinWidth(dp(activity, 64));
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                field.setText("");
                field.requestFocus();
            }
        });
        head.addView(clear);
        column.addView(head);

        final LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setTag("search-results");
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(list);
        column.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        page.addView(column, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        field.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                String typed = String.valueOf(field.getText()).trim();
                if (typed.length() == 0) {
                    return false;
                }
                host.go(typed);
                return true;
            }
        });
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            public void onTextChanged(CharSequence s, int start, int before, int count) {
                fill(activity, list, host, String.valueOf(s));
            }

            public void afterTextChanged(Editable s) {
            }
        });
        page.setTag(page.getTag());
        field.setTag("search-field");
        return page;
    }

    static void open(View page, String current) {
        if (page == null) {
            return;
        }
        EditText field = page.findViewWithTag("search-field");
        if (field != null) {
            field.setText(current == null ? "" : current);
            field.requestFocus();
            field.selectAll();
        }
        page.setVisibility(View.VISIBLE);
        page.bringToFront();
    }

    private static void fill(Activity activity, LinearLayout list, Host host, String query) {
        list.removeAllViews();
        String needle = query == null ? "" : query.trim().toLowerCase(java.util.Locale.UK);
        section(activity, list, host, "Open tabs", host.tabs(), needle);
        section(activity, list, host, "Bookmarks",
                SlothLibrary.entries(activity, "bookmarks"), needle);
        section(activity, list, host, "History",
                SlothLibrary.entries(activity, "history"), needle);
        if (list.getChildCount() == 0) {
            TextView empty = label(activity, needle.length() == 0
                    ? "Type to search, or enter an address."
                    : "No matching tabs, bookmarks or history.", 14f, SlothTheme.muted(), false);
            empty.setPadding(dp(activity, 8), dp(activity, 16), dp(activity, 8), 0);
            list.addView(empty);
        }
    }

    private static void section(final Activity activity, LinearLayout list, final Host host,
                                String title, java.util.List<String[]> rows, String needle) {
        boolean any = false;
        for (String[] row : rows) {
            if (row == null || row.length < 2) {
                continue;
            }
            String hay = (row[0] + " " + row[1]).toLowerCase(java.util.Locale.UK);
            if (needle.length() > 0 && !hay.contains(needle)) {
                continue;
            }
            if (!any) {
                TextView head = label(activity, title, 12f, SlothTheme.muted(), true);
                head.setPadding(dp(activity, 8), dp(activity, 14), dp(activity, 8), dp(activity, 6));
                list.addView(head);
                any = true;
            }
            final String url = row[1];
            TextView item = label(activity, row[0], 15f, SlothTheme.ink(), false);
            item.setContentDescription(title + ": " + row[0]);
            item.setMinHeight(dp(activity, 48));
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 8));
            item.setBackground(box(activity));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(activity, 6);
            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    host.go(url);
                }
            });
            list.addView(item, lp);
        }
    }

    private static TextView label(Activity activity, String text, float size, int color, boolean bold) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) {
            view.setTypeface(view.getTypeface(), android.graphics.Typeface.BOLD);
        }
        return view;
    }

    private static android.graphics.drawable.GradientDrawable box(Activity activity) {
        android.graphics.drawable.GradientDrawable shape =
                new android.graphics.drawable.GradientDrawable();
        shape.setCornerRadius(dp(activity, 16));
        shape.setColor(SlothTheme.card());
        shape.setStroke(Math.max(1, dp(activity, 1)), SlothTheme.hairline(0x33));
        return shape;
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
