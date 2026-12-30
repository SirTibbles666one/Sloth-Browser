package com.sloth.browser;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * About Sloth, laid out like Firefox's About screen and drawn in Sloth's own style.
 */
final class SlothAbout {

    interface Host {
        void close();

        void diagnostics();

        void note(String message);
    }

    private SlothAbout() {
    }

    static View build(final Activity activity, final Host host) {
        FrameLayout page = new FrameLayout(activity);
        page.setTag("about-page");
        page.setBackgroundColor(SlothTheme.bg());

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(0, SlothShell.modalTopPx(activity), 0, SlothShell.modalBottomPx(activity));

        LinearLayout bar = new LinearLayout(activity);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(activity, 4), 0, dp(activity, 12), 0);
        View back = SlothTabsTray.iconButton(activity, SlothIcons.Kind.BACK, "Close About Sloth");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.close();
            }
        });
        bar.addView(back, new LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48)));
        TextView title = text(activity, "About Sloth", 18f, true);
        bar.addView(title);
        column.addView(bar);

        column.addView(new Mark(activity), new LinearLayout.LayoutParams(
                dp(activity, 72), dp(activity, 72)) {{
            gravity = Gravity.CENTER_HORIZONTAL;
            topMargin = dp(activity, 12);
        }});
        TextView word = text(activity, "Sloth", 22f, true);
        word.setGravity(Gravity.CENTER);
        word.setPadding(0, dp(activity, 8), 0, dp(activity, 8));
        column.addView(word);

        TextView versions = text(activity, versionText(activity), 14f, false);
        versions.setTag("about-versions");
        versions.setGravity(Gravity.CENTER);
        versions.setPadding(dp(activity, 24), 0, dp(activity, 24), dp(activity, 16));
        column.addView(versions);

        column.addView(link(activity, "What's new", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.note("This build follows the Firefox for Android layout, in Sloth's own style.");
            }
        }));
        column.addView(divider(activity));
        column.addView(link(activity, "Support", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.diagnostics();
            }
        }));
        column.addView(divider(activity));
        column.addView(link(activity, "Crashes and diagnostics", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.diagnostics();
            }
        }));
        column.addView(divider(activity));
        column.addView(link(activity, "Privacy", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.note("Sloth keeps browsing data on this phone. Diagnostics can show what the shell can see.");
            }
        }));
        column.addView(divider(activity));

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
                app = info.versionName;
            }
            build = "Build #" + info.versionCode;
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothAbout.versionText", ignored);
        }
        return app + (build.length() == 0 ? "" : "\n" + build)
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

    private static View link(Activity activity, String title, View.OnClickListener click) {
        TextView row = text(activity, title, 16f, false);
        row.setMinHeight(dp(activity, 52));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 20), 0, dp(activity, 20), 0);
        row.setContentDescription(title);
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(click);
        return row;
    }

    private static View divider(Activity activity) {
        View line = new View(activity);
        line.setBackgroundColor(SlothTheme.line());
        line.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(activity, 1))));
        return line;
    }

    /** A simple sloth mark: a round face, drawn, not a borrowed logo. */
    private static final class Mark extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Mark(Activity activity) {
            super(activity);
            setContentDescription("Sloth");
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - 2f;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(SlothTheme.accentFill());
            canvas.drawCircle(cx, cy, r, paint);
            paint.setColor(SlothTheme.accentInk());
            canvas.drawCircle(cx - r * 0.28f, cy - r * 0.08f, r * 0.10f, paint);
            canvas.drawCircle(cx + r * 0.28f, cy - r * 0.08f, r * 0.10f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(2f, r * 0.08f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawArc(cx - r * 0.32f, cy + r * 0.02f, cx + r * 0.32f, cy + r * 0.42f,
                    20f, 140f, false, paint);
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
