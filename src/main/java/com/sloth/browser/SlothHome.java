package com.sloth.browser;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The new-tab page: shortcuts, recent pages and bookmarks, laid out like Firefox Home
 * and drawn with Sloth's own surfaces.
 */
final class SlothHome {

    interface Host {
        void open(String url);
    }

    private SlothHome() {
    }

    static View build(Activity activity) {
        FrameLayout page = new FrameLayout(activity);
        page.setTag("home-page");
        page.setBackgroundColor(SlothTheme.bg());
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setTag("home-body");
        column.setPadding(dp(activity, 18),
                dp(activity, 16) + SlothShell.topChromePx(activity),
                dp(activity, 18),
                dp(activity, 16) + SlothShell.bottomChromePx(activity));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(column);
        page.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return page;
    }

    static void fill(final Activity activity, View page, final Host host) {
        LinearLayout body = page.findViewWithTag("home-body");
        if (body == null) {
            return;
        }
        body.removeAllViews();
        TextView title = text(activity, "Sloth", 28f, true);
        title.setPadding(0, 0, 0, dp(activity, 4));
        body.addView(title);
        TextView sub = text(activity, "Search or open a page from the toolbar.", 14f, false);
        sub.setTextColor(SlothTheme.muted());
        sub.setPadding(0, 0, 0, dp(activity, 12));
        body.addView(sub);
        section(activity, body, host, "Shortcuts", SlothLibrary.entries(activity, "bookmarks"), 8);
        section(activity, body, host, "Recently visited", SlothLibrary.entries(activity, "history"), 6);
        section(activity, body, host, "Bookmarks", SlothLibrary.entries(activity, "bookmarks"), 6);
    }

    private static void section(Activity activity, LinearLayout body, final Host host,
                                String title, java.util.List<String[]> rows, int limit) {
        TextView head = text(activity, title, 13f, true);
        head.setTextColor(SlothTheme.muted());
        head.setPadding(0, dp(activity, 10), 0, dp(activity, 6));
        body.addView(head);
        if (rows.isEmpty()) {
            TextView empty = text(activity, "Nothing here yet.", 14f, false);
            empty.setTextColor(SlothTheme.muted());
            empty.setMinHeight(dp(activity, 40));
            body.addView(empty);
            return;
        }
        int shown = 0;
        for (String[] row : rows) {
            if (shown >= limit) {
                break;
            }
            final String url = row[1];
            TextView item = text(activity, row[0], 15f, false);
            item.setContentDescription(title + ": " + row[0]);
            item.setMinHeight(dp(activity, 48));
            item.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
            item.setBackgroundColor(SlothTheme.card());
            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    host.open(url);
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(activity, 6);
            body.addView(item, lp);
            shown++;
        }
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

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
