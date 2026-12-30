package com.sloth.browser;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The three-dot menu. A dimmed scrim covers the page, and the sheet rises with rounded
 * top corners. Back, Forward, Share and Reload are an icon row at the top.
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
        page.setBackgroundColor(0x99000000);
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
        GradientDrawable sheet = new GradientDrawable();
        sheet.setColor(SlothTheme.surface());
        float radius = dp(activity, 22);
        sheet.setCornerRadii(new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
        panel.setBackground(sheet);
        int bar = host.toolbarAtBottom() ? dp(activity, 78) : 0;
        panel.setPadding(dp(activity, 8), dp(activity, 10), dp(activity, 8),
                dp(activity, 8) + SlothShell.navInset(activity) + bar);

        panel.addView(navRow(activity, host));

        LinearLayout rest = new LinearLayout(activity);
        rest.setOrientation(LinearLayout.VERTICAL);
        rest.addView(row(activity, SlothIcons.Kind.BOOKMARK, "Bookmark", host, 1));
        rest.addView(row(activity, SlothIcons.Kind.SEARCH, "Find in page", host, 2));
        rest.addView(row(activity, SlothIcons.Kind.DESKTOP, "Desktop site", host, 3));
        rest.addView(library(activity, host));
        rest.addView(divider(activity));
        rest.addView(row(activity, SlothIcons.Kind.HOME, "Tools", host, 4));
        rest.addView(row(activity, SlothIcons.Kind.SETTINGS, "Settings", host, 5));
        rest.addView(row(activity, SlothIcons.Kind.LOCK, "About Sloth", host, 6));

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(rest);
        panel.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        page.addView(panel, lp);
        return page;
    }

    private static LinearLayout navRow(Activity activity, final Host host) {
        LinearLayout row = new LinearLayout(activity);
        row.setTag("menu-nav");
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, 0, 0, dp(activity, 4));
        row.addView(nav(activity, SlothIcons.Kind.BACK, "Back", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.back();
            }
        }));
        row.addView(nav(activity, SlothIcons.Kind.FORWARD, "Forward", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.forward();
            }
        }));
        row.addView(nav(activity, SlothIcons.Kind.SHARE, "Share", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.share();
            }
        }));
        row.addView(nav(activity, SlothIcons.Kind.RELOAD, "Reload", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.reload();
            }
        }));
        return row;
    }

    private static View nav(Activity activity, SlothIcons.Kind kind, String label,
                            View.OnClickListener click) {
        LinearLayout cell = new LinearLayout(activity);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        cell.setContentDescription("Menu " + label);
        cell.setClickable(true);
        cell.setFocusable(true);
        cell.setMinimumHeight(dp(activity, 56));
        cell.setOnClickListener(click);
        cell.addView(SlothIcons.decorative(activity, kind, 22, SlothTheme.ink()));
        TextView caption = new TextView(activity);
        caption.setText(label);
        caption.setTextColor(SlothTheme.ink());
        caption.setTextSize(12f);
        caption.setGravity(Gravity.CENTER);
        caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cell.addView(caption);
        cell.setLayoutParams(new LinearLayout.LayoutParams(0, dp(activity, 64), 1f));
        return cell;
    }

    private static View library(Activity activity, final Host host) {
        LinearLayout row = new LinearLayout(activity);
        row.setTag("menu-library");
        row.setPadding(0, dp(activity, 4), 0, dp(activity, 4));
        row.addView(nav(activity, SlothIcons.Kind.CLOCK, "History", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.history();
            }
        }));
        row.addView(nav(activity, SlothIcons.Kind.BOOKMARK, "Bookmarks", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.bookmarks();
            }
        }));
        row.addView(nav(activity, SlothIcons.Kind.DOWNLOAD, "Downloads", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.downloads();
            }
        }));
        return row;
    }

    private static View row(Activity activity, SlothIcons.Kind kind, final String title,
                            final Host host, final int which) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setTag("menu-row");
        row.setPadding(dp(activity, 12), 0, dp(activity, 12), 0);
        row.setMinimumHeight(dp(activity, 48));
        row.setContentDescription(title);
        row.setClickable(true);
        row.setFocusable(true);
        row.addView(SlothIcons.decorative(activity, kind, 22, SlothTheme.ink()),
                new LinearLayout.LayoutParams(dp(activity, 28), dp(activity, 28)));
        TextView name = new TextView(activity);
        name.setText(title);
        name.setTextColor(SlothTheme.ink());
        name.setTextSize(16f);
        name.setPadding(dp(activity, 14), 0, 0, 0);
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(name);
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

    private static View divider(Activity activity) {
        View line = new View(activity);
        line.setBackgroundColor(SlothTheme.line());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(activity, 1)));
        lp.topMargin = dp(activity, 4);
        lp.bottomMargin = dp(activity, 4);
        lp.leftMargin = dp(activity, 12);
        lp.rightMargin = dp(activity, 12);
        line.setLayoutParams(lp);
        return line;
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
