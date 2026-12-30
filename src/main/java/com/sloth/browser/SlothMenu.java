package com.sloth.browser;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The three-dot menu, laid out like Firefox for Android 162 and drawn in Sloth's colours.
 * With the toolbar at the bottom, Back, Forward, Share and Reload sit on the thumb edge.
 */
final class SlothMenu {

    interface Host {
        void back();

        void forward();

        void share();

        void reload();

        void bookmark();

        void find();

        void desktop();

        void history();

        void bookmarks();

        void downloads();

        void settings();

        void about();

        void tools();

        void close();

        boolean toolbarAtBottom();
    }

    private SlothMenu() {
    }

    static View build(final Activity activity, final Host host) {
        FrameLayout page = new FrameLayout(activity);
        page.setTag("menu-page");
        page.setBackgroundColor(0x66000000);
        page.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.close();
            }
        });

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setTag("menu-panel");
        panel.setClickable(true);
        panel.setBackgroundColor(SlothTheme.surface());
        int bar = host.toolbarAtBottom() ? dp(activity, 78) : 0;
        panel.setPadding(dp(activity, 12), dp(activity, 12), dp(activity, 12),
                dp(activity, 12) + SlothShell.navInset(activity) + bar);

        LinearLayout nav = navRow(activity, host);
        LinearLayout rest = new LinearLayout(activity);
        rest.setOrientation(LinearLayout.VERTICAL);
        rest.addView(row(activity, "Bookmark", "Save this page", host, 1));
        rest.addView(row(activity, "Find in page", "Search this page", host, 2));
        rest.addView(row(activity, "Desktop site", "Ask for the desktop version", host, 3));
        rest.addView(library(activity, host));
        rest.addView(row(activity, "Tools", "Clock, calculator and notes", host, 4));
        rest.addView(row(activity, "Settings", "General, privacy and advanced", host, 5));
        rest.addView(row(activity, "About Sloth", "Version, engine and Android", host, 6));

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(rest);
        if (host.toolbarAtBottom()) {
            panel.addView(scroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            panel.addView(nav);
        } else {
            panel.addView(nav);
            panel.addView(scroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        }

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                host.toolbarAtBottom() ? Gravity.BOTTOM : Gravity.TOP);
        if (!host.toolbarAtBottom()) {
            lp.topMargin = SlothShell.modalTopPx(activity);
        }
        page.addView(panel, lp);
        return page;
    }

    private static LinearLayout navRow(Activity activity, final Host host) {
        LinearLayout row = new LinearLayout(activity);
        row.setTag("menu-nav");
        row.setGravity(Gravity.CENTER);
        row.addView(nav(activity, "Back", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.back();
            }
        }));
        row.addView(nav(activity, "Forward", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.forward();
            }
        }));
        row.addView(nav(activity, "Share", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.share();
            }
        }));
        row.addView(nav(activity, "Reload", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.reload();
            }
        }));
        return row;
    }

    private static View nav(Activity activity, String label, View.OnClickListener click) {
        TextView view = new TextView(activity);
        view.setText(label);
        view.setTextColor(SlothTheme.ink());
        view.setTextSize(13f);
        view.setGravity(Gravity.CENTER);
        view.setContentDescription("Menu " + label);
        view.setMinHeight(dp(activity, 56));
        view.setOnClickListener(click);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(activity, 56), 1f);
        view.setLayoutParams(lp);
        return view;
    }

    private static View library(Activity activity, final Host host) {
        LinearLayout row = new LinearLayout(activity);
        row.setTag("menu-library");
        row.addView(nav(activity, "History", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.history();
            }
        }));
        row.addView(nav(activity, "Bookmarks", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.bookmarks();
            }
        }));
        row.addView(nav(activity, "Downloads", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.downloads();
            }
        }));
        return row;
    }

    private static View row(Activity activity, final String title, String note, final Host host,
                            final int which) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setTag("menu-row");
        row.setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10));
        row.setMinimumHeight(dp(activity, 56));
        row.setContentDescription(title);
        row.setClickable(true);
        TextView name = new TextView(activity);
        name.setText(title);
        name.setTextColor(SlothTheme.ink());
        name.setTextSize(16f);
        row.addView(name);
        TextView sub = new TextView(activity);
        sub.setText(note);
        sub.setTextColor(SlothTheme.muted());
        sub.setTextSize(12f);
        row.addView(sub);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (which == 1) {
                    host.bookmark();
                } else if (which == 2) {
                    host.find();
                } else if (which == 3) {
                    host.desktop();
                } else if (which == 4) {
                    host.tools();
                } else if (which == 5) {
                    host.settings();
                } else {
                    host.about();
                }
            }
        });
        return row;
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
