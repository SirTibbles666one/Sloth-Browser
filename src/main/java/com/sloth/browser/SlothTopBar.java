package com.sloth.browser;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * The interactive pill: Back, the address to edit, the tabs, and the sheet.
 *
 * <p>In Bottom mode this is the thumb bar. Page identity, security and reload live on
 * the top identity bar, so this one stays uncluttered. In Top mode the same pill sits
 * under the status inset and also carries the padlock, reload or Stop, and the loading
 * line. Tap the field to type; tap the count or the menu to open the sheet.</p>
 */
final class SlothTopBar {

    interface Host {
        void go(EditText field);

        void back();

        void showTabs();

        boolean showSwitcher();

        void showMenu();

        void switchTab(int direction);

        void openSearch();
    }

    static final int SWIPE_DP = 56;

    private final Activity activity;
    private final Host host;
    private final SlothIdentityBar.Host chrome;
    private final boolean fullChrome;
    private final LinearLayout row;
    private final View face;
    private LinearLayout pill;
    private GradientDrawable pillBg;
    private EditText field;
    private View clear;
    private String raw = "";
    private TextView countFace;
    private View countButton;
    private View menu;
    private View back;
    private View reload;
    private SlothIcons reloadIcon;
    private SlothIcons siteIcon;
    private View progressLine;
    private boolean loading;
    private int progress;
    private boolean sheetOpen;

    SlothTopBar(Activity activity, Host host) {
        this(activity, host, null, false);
    }

    SlothTopBar(Activity activity, Host host, SlothIdentityBar.Host chrome, boolean fullChrome) {
        this.activity = activity;
        this.host = host;
        this.chrome = chrome;
        this.fullChrome = fullChrome;
        row = new LinearLayout(activity);
        row.setTag("bar");
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), dp(4), dp(6), dp(4));
        pillBg = new GradientDrawable();
        pillBg.setCornerRadius(dp(28));
        pillBg.setColor(SlothTheme.surface());
        pillBg.setStroke(Math.max(1, dp(1)), SlothTheme.hairline(0x55));
        row.setBackground(pillBg);
        row.setElevation(dp(12));
        if (Build.VERSION.SDK_INT >= 28) {
            row.setOutlineAmbientShadowColor(0x66000000);
            row.setOutlineSpotShadowColor(0x88000000);
        }
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));

        back = iconButton(SlothIcons.Kind.BACK, "Back", 20);
        back.setTag("bar-back");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.back();
            }
        });
        row.addView(back, new LinearLayout.LayoutParams(dp(48), dp(52)));

        LinearLayout.LayoutParams fieldLp = new LinearLayout.LayoutParams(0, dp(52), 1f);
        fieldLp.leftMargin = dp(4);
        fieldLp.rightMargin = dp(4);
        row.addView(buildField(), fieldLp);

        countButton = buildCount();
        row.addView(countButton, new LinearLayout.LayoutParams(dp(48), dp(52)));

        menu = iconButton(SlothIcons.Kind.MENU, "Menu", 22);
        menu.setTag("bar-menu");
        menu.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.showMenu();
            }
        });
        describeMenu(false);
        row.addView(menu, new LinearLayout.LayoutParams(dp(48), dp(52)));

        if (fullChrome) {
            reload = iconButton(SlothIcons.Kind.RELOAD, "Reload", 18);
            reload.setTag("bar-reload");
            reloadIcon = (SlothIcons) ((ViewGroup) reload).getChildAt(0);
            reload.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (chrome == null) {
                        return;
                    }
                    if (loading) {
                        chrome.stop();
                    } else {
                        chrome.reload();
                    }
                }
            });
            reload.setLongClickable(true);
            reload.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    return chrome != null && chrome.stop();
                }
            });
            row.addView(reload, new LinearLayout.LayoutParams(dp(48), dp(52)));

            LinearLayout stack = new LinearLayout(activity);
            stack.setOrientation(LinearLayout.VERTICAL);
            stack.setTag("bar-stack");
            stack.addView(row);
            progressLine = new View(activity);
            progressLine.setTag("progress-line");
            GradientDrawable line = new GradientDrawable();
            line.setColor(SlothTheme.accent());
            progressLine.setBackground(line);
            progressLine.setPivotX(0f);
            progressLine.setScaleX(0f);
            progressLine.setVisibility(View.GONE);
            progressLine.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            stack.addView(progressLine, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));
            stack.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(66), Gravity.TOP));
            face = stack;
        } else {
            row.setLayoutParams(new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(64), Gravity.BOTTOM));
            face = row;
        }
    }

    View view() {
        return face;
    }

    EditText field() {
        return field;
    }

    View pill() {
        return pill;
    }

    void showAddress(String url) {
        raw = url == null ? "" : url.trim();
        if (!field.hasFocus()) {
            String shown = display(raw);
            if (!shown.contentEquals(field.getText())) {
                field.setText(shown);
            }
            describeField();
            describeSite(raw);
        }
    }

    void showLoad(boolean now, int percent) {
        if (!fullChrome) {
            return;
        }
        setLoading(now);
        if (now) {
            setProgress(percent);
        }
    }

    private void setLoading(boolean now) {
        if (!fullChrome || loading == now) {
            return;
        }
        loading = now;
        if (!now) {
            progress = 0;
        }
        if (reloadIcon != null) {
            reloadIcon.kind(now ? SlothIcons.Kind.CLOSE : SlothIcons.Kind.RELOAD);
        }
        if (reload != null) {
            reload.setContentDescription(now ? "Stop loading" : "Reload");
        }
        if (progressLine != null) {
            if (now) {
                progressLine.animate().cancel();
                progressLine.setAlpha(1f);
                progressLine.setScaleX(0.05f);
                progressLine.setVisibility(View.VISIBLE);
            } else {
                progressLine.setScaleX(1f);
                progressLine.setVisibility(View.GONE);
            }
        }
    }

    private void setProgress(int percent) {
        if (!loading || progressLine == null) {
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
        progressLine.setContentDescription("Loading, " + progress + " percent");
    }

    String pageAddress() {
        return raw;
    }

    String address() {
        return field.hasFocus() ? String.valueOf(field.getText()) : raw;
    }

    static String display(String url) {
        String value = url == null ? "" : url.trim();
        String lower = value.toLowerCase(java.util.Locale.UK);
        if (!(lower.startsWith("http://") || lower.startsWith("https://"))
                || !SlothShell.looksLikeAddress(value)) {
            return value;
        }
        String rest = value.substring(value.indexOf("://") + 3);
        int end = rest.length();
        for (char stop : new char[]{'/', '?', '#'}) {
            int at = rest.indexOf(stop);
            if (at >= 0 && at < end) {
                end = at;
            }
        }
        String host = rest.substring(0, end);
        int user = host.lastIndexOf('@');
        if (user >= 0) {
            host = host.substring(user + 1);
        }
        if (host.toLowerCase(java.util.Locale.UK).startsWith("www.") && host.length() > 4) {
            host = host.substring(4);
        }
        return host.isEmpty() ? value : host;
    }

    View countButton() {
        return countButton;
    }

    View menuButton() {
        return menu;
    }

    View backButton() {
        return back;
    }

    void setSheetOpen(boolean open) {
        sheetOpen = open;
        describeMenu(open);
        if (countButton != null) {
            countButton.setStateDescription(open ? "Tabs showing" : "Tabs hidden");
        }
    }

    View[] controls() {
        if (fullChrome) {
            return new View[]{back, pill, countButton, menu, reload};
        }
        return new View[]{back, pill, countButton, menu};
    }

    void setTabCount(int count) {
        String shown = count > 99 ? "99+" : String.valueOf(Math.max(0, count));
        if (!shown.contentEquals(countFace.getText())) {
            countFace.setText(shown);
        }
        countButton.setContentDescription((count == 1 ? "1 tab" : count + " tabs")
                + ". Show the tabs");
        countButton.setStateDescription(sheetOpen ? "Tabs showing" : "Tabs hidden");
    }

    private View buildField() {
        FrameLayout frame = new FrameLayout(activity);
        frame.setTag("address-pill");
        frame.addView(buildPill(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return frame;
    }

    private View buildPill() {
        pill = new LinearLayout(activity);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setPadding(dp(8), 0, dp(4), 0);
        pill.setBackground(null);

        if (fullChrome) {
            siteIcon = SlothIcons.of(activity, SlothIcons.Kind.SEARCH, 18, SlothTheme.muted());
            siteIcon.setTag("site-icon");
            siteIcon.setPadding(dp(6), dp(6), dp(6), dp(6));
            siteIcon.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (chrome != null) {
                        chrome.siteInfo();
                    }
                }
            });
            pill.addView(siteIcon, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }

        field = new EditText(activity);
        field.setTag("address");
        field.setSingleLine(true);
        field.setTextSize(TypedValue.COMPLEX_UNIT_DIP, cappedSp(15f));
        field.setTextColor(SlothTheme.ink());
        field.setHintTextColor(SlothTheme.muted());
        field.setHint("Search or open");
        field.setContentDescription("Search or open");
        field.setBackground(null);
        field.setPadding(dp(2), 0, dp(4), 0);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        field.setImeOptions(EditorInfo.IME_ACTION_GO);
        field.setSelectAllOnFocus(true);
        pill.addView(field, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        clear = iconButton(SlothIcons.Kind.CLOSE, "Clear the field", 14);
        clear.setTag("bar-clear");
        clear.setVisibility(View.GONE);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                field.setText("");
                field.requestFocus();
            }
        });
        pill.addView(clear, new LinearLayout.LayoutParams(dp(48), dp(48)));

        field.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                CharSequence typed = field.getText();
                if (typed == null || typed.toString().trim().length() == 0) {
                    return false;
                }
                raw = typed.toString().trim();
                host.go(field);
                field.clearFocus();
                hideKeyboard();
                return true;
            }
        });
        field.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                String wanted = hasFocus ? raw : display(raw);
                if (!wanted.contentEquals(field.getText())) {
                    field.setText(wanted);
                }
                if (hasFocus) {
                    field.selectAll();
                }
                pillBg.setStroke(Math.max(1, dp(hasFocus ? 2 : 1)),
                        hasFocus ? SlothTheme.readableAccent() : SlothTheme.hairline(0x55));
                showEditing(hasFocus);
                describeField();
            }
        });
        field.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            public void onTextChanged(CharSequence s, int a, int b, int c) {
                showEditing(field.hasFocus());
            }

            public void afterTextChanged(android.text.Editable s) {
            }
        });
        field.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.openSearch();
            }
        });
        field.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                return copy(address());
            }
        });
        pill.setOnTouchListener(new View.OnTouchListener() {
            private float downX, downY;
            private boolean swiped;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getX();
                        downY = e.getY();
                        swiped = false;
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        if (!field.hasFocus() && !swiped) {
                            float dx = e.getX() - downX;
                            float dy = e.getY() - downY;
                            if (Math.abs(dx) > dp(SWIPE_DP) && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                                swiped = true;
                                host.switchTab(dx < 0 ? 1 : -1);
                                return true;
                            }
                        }
                        return false;
                    default:
                        return false;
                }
            }
        });
        describeField();
        return pill;
    }

    private void showEditing(boolean editing) {
        boolean typed = field.getText() != null && field.getText().length() > 0;
        clear.setVisibility(editing && typed ? View.VISIBLE : View.GONE);
        int extra = editing ? View.GONE : View.VISIBLE;
        if (back != null) {
            back.setVisibility(extra);
        }
        if (countButton != null) {
            countButton.setVisibility(extra);
        }
        if (menu != null) {
            menu.setVisibility(extra);
        }
        if (reload != null) {
            reload.setVisibility(extra);
        }
        if (siteIcon != null) {
            siteIcon.setVisibility(extra);
        }
    }

    static boolean schemeKnown(String url) {
        String u = url == null ? "" : url.trim().toLowerCase(java.util.Locale.UK);
        return u.startsWith("https://") || u.startsWith("http://") || u.startsWith("about:");
    }

    static boolean secure(String url) {
        return secure(url, false);
    }

    /**
     * Whether the connection is secure. Only a reported scheme can say so.
     * A host on its own is not a claim of safety.
     */
    static boolean secure(String url, boolean editing) {
        String u = url == null ? "" : url.trim().toLowerCase(java.util.Locale.UK);
        return u.startsWith("https://") || u.startsWith("about:");
    }

    private void describeSite(String text) {
        if (siteIcon == null) {
            return;
        }
        boolean known = schemeKnown(text);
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
        boolean secure = secure(text);
        siteIcon.tint(secure ? SlothTheme.ink() : 0xFFE2A05A);
        siteIcon.setContentDescription(secure
                ? "Site settings, secure connection"
                : "Site settings, not a secure address");
        siteIcon.setStateDescription(secure ? "Secure" : "Not secure");
    }

    private void describeField() {
        if (field == null) {
            return;
        }
        if (field.hasFocus()) {
            field.setContentDescription("Search or open");
            return;
        }
        String shown = display(raw);
        if (shown.length() == 0) {
            field.setContentDescription("Search or open");
            return;
        }
        field.setContentDescription(shown + ". Double tap to edit the address");
    }

    private void describeMenu(boolean open) {
        if (menu == null) {
            return;
        }
        menu.setContentDescription(open ? "Close the sheet" : "Menu");
        menu.setStateDescription(open ? "Sheet open" : "Sheet closed");
    }

    private boolean copy(CharSequence value) {
        if (value == null || value.length() == 0) {
            return false;
        }
        try {
            android.content.ClipboardManager clipboard = (android.content.ClipboardManager)
                    activity.getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard == null) {
                return false;
            }
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Address", value));
            Toast.makeText(activity, "Address copied", Toast.LENGTH_SHORT).show();
            return true;
        } catch (Throwable t) {
            SlothLog.warn("could not copy the address: " + t.getClass().getSimpleName());
            return false;
        }
    }

    private void hideKeyboard() {
        try {
            Object ime = activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (ime instanceof InputMethodManager) {
                ((InputMethodManager) ime).hideSoftInputFromWindow(field.getWindowToken(), 0);
            }
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothTopBar.hideKeyboard", ignored);
        }
    }

    private View buildCount() {
        FrameLayout button = new FrameLayout(activity);
        button.setTag("tab-count");
        button.setClickable(true);
        button.setFocusable(true);
        button.setBackground(press());
        FrameLayout box = new FrameLayout(activity);
        GradientDrawable frame = new GradientDrawable();
        frame.setCornerRadius(dp(6));
        frame.setStroke(dp(2), SlothTheme.ink());
        box.setBackground(frame);
        countFace = new TextView(activity);
        countFace.setTextSize(TypedValue.COMPLEX_UNIT_DIP, cappedSp(12f));
        countFace.setTextColor(SlothTheme.ink());
        countFace.setTypeface(countFace.getTypeface(), android.graphics.Typeface.BOLD);
        countFace.setIncludeFontPadding(false);
        countFace.setGravity(Gravity.CENTER);
        countFace.setText("0");
        countFace.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        box.addView(countFace, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams boxLp = new FrameLayout.LayoutParams(dp(22), dp(22));
        boxLp.gravity = Gravity.CENTER;
        button.addView(box, boxLp);
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.showTabs();
            }
        });
        button.setLongClickable(true);
        button.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                return host.showSwitcher();
            }
        });
        countButton = button;
        setTabCount(0);
        return button;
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

    private float cappedSp(float sp) {
        float scale = activity.getResources().getConfiguration().fontScale;
        return sp * Math.min(1.3f, Math.max(0.85f, scale));
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
