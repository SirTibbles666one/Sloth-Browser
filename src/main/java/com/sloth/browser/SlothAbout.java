package com.sloth.browser;

import android.app.Activity;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * About Sloth, laid out like Firefox's About screen and drawn in Sloth's own style.
 * Versions are read from the installed app and the engine when they are present.
 */
final class SlothAbout {

    interface Host {
        void close();

        void diagnostics();
    }

    private SlothAbout() {
    }

    static View build(final Activity activity, final Host host) {
        FrameLayout page = new FrameLayout(activity);
        page.setTag("about-page");
        page.setBackgroundColor(SlothTheme.bg());

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(activity, 18), dp(activity, 12) + SlothShell.modalTopPx(activity),
                dp(activity, 18), dp(activity, 18) + SlothShell.modalBottomPx(activity));

        TextView back = text(activity, "Back", 15f, true);
        back.setContentDescription("Close About Sloth");
        back.setMinHeight(dp(activity, 48));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.close();
            }
        });
        column.addView(back);

        TextView title = text(activity, "About Sloth", 26f, true);
        title.setPadding(0, dp(activity, 8), 0, dp(activity, 8));
        column.addView(title);

        TextView versions = text(activity, versionText(activity), 14f, false);
        versions.setTag("about-versions");
        versions.setTextColor(SlothTheme.ink());
        versions.setPadding(0, 0, 0, dp(activity, 12));
        column.addView(versions);

        TextView blurb = text(activity,
                "Sloth Browser. The shell is ours; the engine is GeckoView.", 14f, false);
        blurb.setTextColor(SlothTheme.muted());
        blurb.setPadding(0, 0, 0, dp(activity, 16));
        column.addView(blurb);

        column.addView(link(activity, "Diagnostics", "Page, frame and log", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.diagnostics();
            }
        }));

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(column);
        page.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return page;
    }

    static String versionText(Activity activity) {
        String app = "Sloth";
        String build = "";
        try {
            android.content.pm.PackageInfo info = activity.getPackageManager()
                    .getPackageInfo(activity.getPackageName(), 0);
            if (info.versionName != null) {
                app = "Sloth " + info.versionName;
            }
            build = " (Build #" + info.versionCode + ")";
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothAbout.versionText", ignored);
        }
        return app + build
                + "\nGeckoView: " + geckoVersion()
                + "\nAndroid " + Build.VERSION.RELEASE;
    }

    private static String geckoVersion() {
        try {
            Class<?> config = Class.forName("org.mozilla.geckoview.BuildConfig");
            Object version = config.getField("MOZ_APP_VERSION").get(null);
            Object build = config.getField("MOZ_APP_BUILDID").get(null);
            if (version != null && build != null) {
                return version + "-" + build;
            }
            if (version != null) {
                return String.valueOf(version);
            }
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothAbout.geckoVersion", ignored);
        }
        return "not reported by this build";
    }

    private static View link(Activity activity, String title, String note, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setMinimumHeight(dp(activity, 56));
        row.setPadding(0, dp(activity, 8), 0, dp(activity, 8));
        row.setContentDescription(title);
        row.setOnClickListener(click);
        row.addView(text(activity, title, 16f, true));
        TextView sub = text(activity, note, 12f, false);
        sub.setTextColor(SlothTheme.muted());
        row.addView(sub);
        return row;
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
