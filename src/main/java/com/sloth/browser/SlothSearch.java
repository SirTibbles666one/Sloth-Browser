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
 * Full-screen address search. An empty field, or a query with no match, shows shortcuts,
 * recent pages and the search engine instead of a bare message.
 */
final class SlothSearch {

    interface Host {
        void go(String text);

        void close();

        String current();

        java.util.List<String[]> tabs();

        String engine();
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
        column.setPadding(dp(activity, 8), dp(activity, 8) + SlothShell.modalTopPx(activity),
                dp(activity, 8), dp(activity, 8) + SlothShell.modalBottomPx(activity));

        LinearLayout head = new LinearLayout(activity);
        head.setGravity(Gravity.CENTER_VERTICAL);
        View back = SlothTabsTray.iconButton(activity, SlothIcons.Kind.BACK, "Close search");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.close();
            }
        });
        head.addView(back, new LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48)));

        final EditText field = new EditText(activity);
        field.setTag("search-field");
        field.setSingleLine(true);
        field.setHint("Search or enter address");
        field.setTextColor(SlothTheme.ink());
        field.setHintTextColor(SlothTheme.dim());
        field.setTextSize(16f);
        field.setMinHeight(dp(activity, 48));
        field.setImeOptions(EditorInfo.IME_ACTION_GO);
        field.setBackground(box(activity));
        field.setPadding(dp(activity, 12), 0, dp(activity, 12), 0);
        field.setContentDescription("Search or enter address");
        head.addView(field, new LinearLayout.LayoutParams(0, dp(activity, 48), 1f));

        final View clear = SlothTabsTray.iconButton(activity, SlothIcons.Kind.CLOSE, "Clear the search field");
        clear.setTag("search-clear");
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                field.setText("");
                field.requestFocus();
            }
        });
        head.addView(clear, new LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48)));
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
        String needle = query == null ? "" : query.trim();
        String current = host.current() == null ? "" : host.current().trim();
        boolean browsing = needle.length() == 0 || needle.equals(current)
                || needle.equals(SlothTopBar.display(current));
        String filter = browsing ? "" : needle.toLowerCase(java.util.Locale.UK);
        int before = list.getChildCount();
        section(activity, list, host, "Shortcuts",
                SlothLibrary.entries(activity, "bookmarks"), filter, 8);
        section(activity, list, host, "Recent",
                SlothLibrary.entries(activity, "history"), filter, 6);
        if (!browsing) {
            section(activity, list, host, "Open tabs", host.tabs(), filter, 8);
        }
        if (!browsing && needle.length() > 0) {
            list.addView(engineRow(activity, host, needle));
        } else if (browsing) {
            list.addView(engineRow(activity, host, ""));
        }
        if (list.getChildCount() == before + 1 && !browsing) {
            TextView empty = label(activity, "No matching tabs, bookmarks or history.",
                    14f, SlothTheme.dim());
            empty.setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 4));
            list.addView(empty, 0);
        }
        if (browsing && SlothLibrary.entries(activity, "bookmarks").isEmpty()
                && SlothLibrary.entries(activity, "history").isEmpty()) {
            TextView empty = label(activity, "Search, or type an address.", 14f, SlothTheme.dim());
            empty.setPadding(dp(activity, 12), dp(activity, 12), dp(activity, 12), 0);
            list.addView(empty, 0);
        }
    }

    private static View engineRow(final Activity activity, final Host host, final String query) {
        String engine = host.engine();
        String label = query.length() == 0
                ? "Search with " + engine
                : "Search " + engine + " for “" + query + "”";
        TextView row = label(activity, label, 15f, SlothTheme.ink());
        row.setTag("search-engine");
        row.setContentDescription(label);
        row.setMinHeight(dp(activity, 48));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 8));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (query.length() > 0) {
                    host.go(query);
                }
            }
        });
        return row;
    }

    private static void section(Activity activity, LinearLayout list, final Host host,
                                String title, java.util.List<String[]> rows, String needle, int limit) {
        boolean any = false;
        int shown = 0;
        for (String[] row : rows) {
            if (row == null || row.length < 2 || shown >= limit) {
                continue;
            }
            String hay = (row[0] + " " + row[1]).toLowerCase(java.util.Locale.UK);
            if (needle.length() > 0 && !hay.contains(needle)) {
                continue;
            }
            if (!any) {
                TextView head = label(activity, title, 12f, SlothTheme.dim());
                head.setPadding(dp(activity, 12), dp(activity, 14), dp(activity, 8), dp(activity, 4));
                list.addView(head);
                any = true;
            }
            final String url = row[1];
            TextView item = label(activity, row[0], 15f, SlothTheme.ink());
            item.setContentDescription(title + ": " + row[0]);
            item.setMinHeight(dp(activity, 48));
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(activity, 12), dp(activity, 6), dp(activity, 12), dp(activity, 6));
            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    host.go(url);
                }
            });
            list.addView(item);
            shown++;
        }
    }

    private static TextView label(Activity activity, String text, float size, int color) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private static android.graphics.drawable.GradientDrawable box(Activity activity) {
        android.graphics.drawable.GradientDrawable shape =
                new android.graphics.drawable.GradientDrawable();
        shape.setCornerRadius(dp(activity, 16));
        shape.setColor(SlothTheme.card());
        return shape;
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
