package com.sloth.browser;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityEvent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The slim top bar: where this page is, whether it is safe, and whether it is still loading.
 *
 * <p>It is not a handle and it does not open the sheet. The sheet lives at the bottom, in
 * thumb reach. This bar only tells the truth about the page: a padlock appears after the
 * engine has reported a scheme, never for a bare host guessed in the meantime.</p>
 */
final class SlothIdentityBar {

    interface Host {
        void reload();

        boolean stop();

        void siteInfo();
    }

    private final Activity activity;
    private final Host host;
    private final LinearLayout root;
    private final LinearLayout row;
    private final SlothIcons siteIcon;
    private final TextView title;
    private final View reload;
    private final SlothIcons reloadIcon;
    private final View progressLine;
    private boolean loading;
    private int progress;
    private String address = "";
    private String pageTitle = "";

    SlothIdentityBar(Activity activity, Host host, int statusInsetPx) {
        this.activity = activity;
        this.host = host;
        root = new LinearLayout(activity);
        root.setTag("identity-bar");
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(SlothTheme.surface());
        root.setElevation(dp(6));
        root.setPadding(0, Math.max(0, statusInsetPx), 0, 0);
        root.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP));

        row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), 0, dp(4), 0);
        row.setMinimumHeight(dp(48));

        siteIcon = SlothIcons.of(activity, SlothIcons.Kind.SEARCH, 18, SlothTheme.muted());
        siteIcon.setTag("site-icon");
        siteIcon.setPadding(dp(6), dp(6), dp(6), dp(6));
        siteIcon.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.siteInfo();
            }
        });
        row.addView(siteIcon, new LinearLayout.LayoutParams(dp(48), dp(48)));

        title = new TextView(activity);
        title.setTag("identity-title");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        title.setTextColor(SlothTheme.ink());
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(dp(2), 0, dp(8), 0);
        title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        row.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1f));

        reload = iconButton(SlothIcons.Kind.RELOAD, "Reload", 18);
        reload.setTag("bar-reload");
        reloadIcon = (SlothIcons) ((ViewGroup) reload).getChildAt(0);
        reload.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (loading) {
                    host.stop();
                } else {
                    host.reload();
                }
            }
        });
        reload.setLongClickable(true);
        reload.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                return host.stop();
            }
        });
        row.addView(reload, new LinearLayout.LayoutParams(dp(48), dp(48)));
        root.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        progressLine = new View(activity);
        progressLine.setTag("progress-line");
        GradientDrawable line = new GradientDrawable();
        line.setColor(SlothTheme.accent());
        progressLine.setBackground(line);
        progressLine.setPivotX(0f);
        progressLine.setScaleX(0f);
        progressLine.setVisibility(View.GONE);
        progressLine.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        root.addView(progressLine, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

        show("", null);
    }

    View view() {
        return root;
    }

    SlothIcons siteIcon() {
        return siteIcon;
    }

    View reloadButton() {
        return reload;
    }

    boolean loading() {
        return loading;
    }

    int heightPx() {
        int h = root.getHeight();
        if (h > 0) {
            return h;
        }
        return root.getPaddingTop() + dp(50);
    }

    void setStatusInset(int inset) {
        if (root.getPaddingTop() != inset) {
            root.setPadding(0, Math.max(0, inset), 0, 0);
        }
    }

    /** Address from the engine or the app, plus an optional page title. */
    void show(String url, String heading) {
        address = url == null ? "" : url.trim();
        pageTitle = heading == null ? "" : heading.trim();
        String hostName = SlothTopBar.display(address);
        String shown;
        if (pageTitle.length() > 0 && hostName.length() > 0
                && !pageTitle.equalsIgnoreCase(hostName)) {
            shown = pageTitle;
        } else if (hostName.length() > 0) {
            shown = hostName;
        } else if (address.length() > 0) {
            shown = address;
        } else {
            shown = "Sloth";
        }
        if (!shown.contentEquals(title.getText())) {
            title.setText(shown);
        }
        describeSite(address);
        String spoken = shown;
        if (hostName.length() > 0 && !shown.equals(hostName)) {
            spoken = shown + ", " + hostName;
        }
        spoken = spoken + ", " + securityWords(address);
        title.setContentDescription(spoken);
        title.setStateDescription(securityWords(address));
    }

    void setLoading(boolean now) {
        if (loading == now) {
            return;
        }
        loading = now;
        if (!now) {
            progress = 0;
        }
        reloadIcon.kind(now ? SlothIcons.Kind.CLOSE : SlothIcons.Kind.RELOAD);
        reload.setContentDescription(now ? "Stop loading" : "Reload");
        if (now) {
            progressLine.animate().cancel();
            progressLine.setAlpha(1f);
            progressLine.setScaleX(0.05f);
            progressLine.setVisibility(View.VISIBLE);
            root.announceForAccessibility("Loading page");
        } else {
            progressLine.setScaleX(1f);
            progressLine.setVisibility(View.GONE);
            root.announceForAccessibility("Page loaded");
        }
        describeProgress();
    }

    void showLoad(boolean now, int percent) {
        setLoading(now);
        if (now) {
            setProgress(percent);
        }
    }

    void setProgress(int percent) {
        if (!loading) {
            return;
        }
        int next = Math.max(0, Math.min(100, percent));
        if (next < progress) {
            return;
        }
        progress = next;
        float fraction = Math.max(0.05f, Math.min(1f, percent / 100f));
        if (fraction > progressLine.getScaleX()) {
            progressLine.setScaleX(fraction);
        }
        describeProgress();
    }

    private void describeSite(String text) {
        boolean known = SlothTopBar.schemeKnown(text);
        boolean addressLike = known || SlothShell.looksLikeAddress(text);
        siteIcon.kind(known ? SlothIcons.Kind.LOCK : SlothIcons.Kind.SEARCH);
        siteIcon.setClickable(addressLike);
        siteIcon.setFocusable(addressLike);
        if (!known) {
            siteIcon.tint(SlothTheme.muted());
            siteIcon.setContentDescription(addressLike
                    ? "Address, connection not confirmed"
                    : "Search");
            siteIcon.setStateDescription(null);
            return;
        }
        boolean secure = SlothTopBar.secure(text);
        siteIcon.tint(secure ? SlothTheme.ink() : 0xFFE2A05A);
        siteIcon.setContentDescription(secure
                ? "Site settings, secure connection"
                : "Site settings, not a secure address");
        siteIcon.setStateDescription(secure ? "Secure" : "Not secure");
    }

    private static String securityWords(String url) {
        if (!SlothTopBar.schemeKnown(url)) {
            return "connection not confirmed";
        }
        return SlothTopBar.secure(url) ? "secure connection" : "not a secure connection";
    }

    private void describeProgress() {
        if (!loading) {
            progressLine.setContentDescription(null);
            return;
        }
        progressLine.setContentDescription("Loading, " + progress + " percent");
        if (Build.VERSION.SDK_INT >= 30) {
            progressLine.setStateDescription(progress + " percent");
        }
        progressLine.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
    }

    private View iconButton(SlothIcons.Kind kind, String label, int iconDp) {
        FrameLayout button = new FrameLayout(activity);
        button.setContentDescription(label);
        button.setClickable(true);
        button.setFocusable(true);
        button.setBackground(press());
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(iconDp), dp(iconDp));
        lp.gravity = Gravity.CENTER;
        button.addView(SlothIcons.decorative(activity, kind, iconDp, SlothTheme.ink()), lp);
        return button;
    }

    private android.graphics.drawable.Drawable press() {
        android.graphics.drawable.StateListDrawable states =
                new android.graphics.drawable.StateListDrawable();
        GradientDrawable pressed = new GradientDrawable();
        pressed.setShape(GradientDrawable.OVAL);
        pressed.setColor(SlothTheme.lineAt(0x33));
        GradientDrawable idle = new GradientDrawable();
        idle.setShape(GradientDrawable.OVAL);
        idle.setColor(0);
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{}, idle);
        return states;
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
