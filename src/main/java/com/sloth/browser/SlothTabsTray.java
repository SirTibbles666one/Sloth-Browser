package com.sloth.browser;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * The tabs tray: a thumbnail grid with a Normal / Private switch, like Firefox for Android.
 * A sideways swipe, or the close mark on the card, closes that tab.
 */
final class SlothTabsTray {

    interface Host {
        ViewGroup strip();

        void pick(View chip);

        void close(View chip);

        void newTab();

        void closeAll();

        void dismiss();

        Bitmap thumbnail(View chip);

        boolean privateTab(View chip);
    }

    private static boolean showingPrivate;

    private SlothTabsTray() {
    }

    static View build(final Activity activity, final Host host) {
        FrameLayout page = new FrameLayout(activity);
        page.setTag("tabs-tray");
        page.setBackgroundColor(SlothTheme.bg());
        page.setClickable(true);

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(activity, 16), dp(activity, 8) + SlothShell.modalTopPx(activity),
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
        closeAll.setPadding(dp(activity, 8), 0, dp(activity, 8), 0);
        closeAll.setTextColor(SlothTheme.readableAccent());
        closeAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.closeAll();
            }
        });
        head.addView(closeAll);
        View done = iconButton(activity, SlothIcons.Kind.CLOSE, "Close the tabs tray");
        done.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.dismiss();
            }
        });
        head.addView(done, new LinearLayout.LayoutParams(dp(activity, 48), dp(activity, 48)));
        column.addView(head);

        LinearLayout tabs = new LinearLayout(activity);
        tabs.setTag("tabs-switch");
        tabs.setPadding(dp(activity, 4), dp(activity, 4), dp(activity, 4), dp(activity, 4));
        tabs.setBackground(round(activity, SlothTheme.surface(), 22));
        tabs.addView(segment(activity, "Normal", "tabs-normal", false, host),
                new LinearLayout.LayoutParams(0, dp(activity, 48), 1f));
        tabs.addView(segment(activity, "Private", "tabs-private", true, host),
                new LinearLayout.LayoutParams(0, dp(activity, 48), 1f));
        LinearLayout.LayoutParams switchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        switchLp.topMargin = dp(activity, 4);
        switchLp.bottomMargin = dp(activity, 8);
        column.addView(tabs, switchLp);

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
        add.setBackground(round(activity, SlothTheme.accentFill(), 26));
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

    static void showPage(boolean priv) {
        showingPrivate = priv;
    }

    static void fill(Activity activity, View page, Host host) {
        LinearLayout body = page.findViewWithTag("tabs-body");
        if (body == null) {
            return;
        }
        paintSwitch(page);
        body.removeAllViews();
        ViewGroup strip = host.strip();
        java.util.ArrayList<View> shown = new java.util.ArrayList<>();
        int normal = 0;
        int priv = 0;
        if (strip != null) {
            for (int i = 0; i < strip.getChildCount(); i++) {
                View chip = strip.getChildAt(i);
                if (host.privateTab(chip)) {
                    priv++;
                    if (showingPrivate) {
                        shown.add(chip);
                    }
                } else {
                    normal++;
                    if (!showingPrivate) {
                        shown.add(chip);
                    }
                }
            }
        }
        TextView normalTab = page.findViewWithTag("tabs-normal");
        TextView privateTab = page.findViewWithTag("tabs-private");
        if (normalTab != null) {
            normalTab.setContentDescription(normal == 1 ? "1 normal tab" : normal + " normal tabs");
        }
        if (privateTab != null) {
            privateTab.setContentDescription(priv == 1 ? "1 private tab" : priv + " private tabs");
        }
        if (shown.isEmpty()) {
            TextView empty = text(activity, showingPrivate ? "No private tabs" : "No tabs", 15f, false);
            empty.setTextColor(SlothTheme.dim());
            empty.setMinHeight(dp(activity, 48));
            empty.setPadding(dp(activity, 4), dp(activity, 16), 0, 0);
            body.addView(empty);
        } else {
            LinearLayout row = null;
            for (int i = 0; i < shown.size(); i++) {
                if (i % 2 == 0) {
                    row = new LinearLayout(activity);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    body.addView(row);
                }
                row.addView(card(activity, host, shown.get(i)), cardLp(activity));
                if (shown.size() % 2 == 1 && i == shown.size() - 1) {
                    row.addView(new View(activity), cardLp(activity));
                }
            }
        }
        TextView title = page.findViewWithTag("tabs-title");
        int count = normal + priv;
        if (title != null) {
            title.setText(count == 1 ? "1 tab" : count + " tabs");
        }
    }

    private static View segment(final Activity activity, String label, String tag,
                                final boolean priv, final Host host) {
        TextView tab = text(activity, label, 14f, true);
        tab.setTag(tag);
        tab.setGravity(Gravity.CENTER);
        tab.setContentDescription(label + " tabs");
        tab.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showingPrivate = priv;
                View page = v.getRootView().findViewWithTag("tabs-tray");
                if (page != null) {
                    fill(activity, page, host);
                }
            }
        });
        return tab;
    }

    private static void paintSwitch(View page) {
        TextView normal = page.findViewWithTag("tabs-normal");
        TextView priv = page.findViewWithTag("tabs-private");
        paintOne(normal, !showingPrivate);
        paintOne(priv, showingPrivate);
    }

    private static void paintOne(TextView tab, boolean on) {
        if (tab == null) {
            return;
        }
        tab.setTextColor(on ? SlothTheme.accentInk() : SlothTheme.ink());
        tab.setBackground(on ? round(tab.getContext() instanceof Activity
                ? (Activity) tab.getContext() : null, SlothTheme.accentFill(), 18) : null);
        tab.setSelected(on);
    }

    private static View card(final Activity activity, final Host host, final View chip) {
        final LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setTag("tab-card");
        card.setBackground(round(activity, chip.isSelected() ? SlothTheme.card() : SlothTheme.surface(), 18));
        card.setPadding(dp(activity, 8), dp(activity, 8), dp(activity, 8), dp(activity, 4));
        String title = titleOf(chip);

        FrameLayout preview = new FrameLayout(activity);
        preview.setBackground(round(activity, SlothTheme.bg(), 12));
        Bitmap shot = host.thumbnail(chip);
        if (shot != null) {
            ImageView image = new ImageView(activity);
            image.setImageBitmap(shot);
            image.setTag("tab-shot");
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            preview.addView(image, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            preview.addView(new LetterTile(activity, title), new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        View close = iconButton(activity, SlothIcons.Kind.CLOSE, "Close " + title);
        close.setTag("tab-close");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.close(chip);
            }
        });
        FrameLayout.LayoutParams closeLp = new FrameLayout.LayoutParams(dp(activity, 48), dp(activity, 48),
                Gravity.TOP | Gravity.END);
        preview.addView(close, closeLp);
        card.addView(preview, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 112)));

        LinearLayout caption = new LinearLayout(activity);
        caption.setGravity(Gravity.CENTER_VERTICAL);
        caption.setPadding(dp(activity, 4), dp(activity, 6), dp(activity, 4), dp(activity, 4));
        caption.addView(new LetterTile(activity, title), new LinearLayout.LayoutParams(
                dp(activity, 22), dp(activity, 22)));
        TextView name = text(activity, title, 14f, true);
        name.setMaxLines(1);
        name.setPadding(dp(activity, 8), 0, 0, 0);
        caption.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(caption);
        card.setContentDescription(title + (chip.isSelected() ? ", current tab" : "")
                + ". Swipe sideways to close");
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.pick(chip);
            }
        });
        card.setOnTouchListener(new View.OnTouchListener() {
            float downX;
            float downY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    downX = event.getX();
                    downY = event.getY();
                    return false;
                }
                if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                    float dx = event.getX() - downX;
                    if (Math.abs(dx) > dp(activity, 12) && Math.abs(dx) > Math.abs(event.getY() - downY)) {
                        card.setTranslationX(dx);
                        card.setAlpha(Math.max(0.35f, 1f - Math.abs(dx) / Math.max(1, card.getWidth())));
                        return true;
                    }
                    return false;
                }
                if (event.getActionMasked() == MotionEvent.ACTION_UP
                        || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    float dx = card.getTranslationX();
                    card.setTranslationX(0f);
                    card.setAlpha(1f);
                    if (Math.abs(dx) > dp(activity, 72)) {
                        host.close(chip);
                        return true;
                    }
                }
                return false;
            }
        });
        return card;
    }

    /** A letter tile stands in when the page has no thumbnail or favicon yet. */
    private static final class LetterTile extends View {
        private final String letter;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        LetterTile(Activity activity, String title) {
            super(activity);
            String trimmed = title == null ? "" : title.trim();
            letter = trimmed.length() == 0 ? "S" : trimmed.substring(0, 1).toUpperCase(java.util.Locale.UK);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            paint.setColor(SlothTheme.card());
            float r = Math.min(getWidth(), getHeight()) / 2f;
            canvas.drawRoundRect(new RectF(0, 0, getWidth(), getHeight()), r * 0.4f, r * 0.4f, paint);
            paint.setColor(SlothTheme.readableAccent());
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(Math.min(getWidth(), getHeight()) * 0.42f);
            paint.setFakeBoldText(true);
            float y = getHeight() / 2f - (paint.descent() + paint.ascent()) / 2f;
            canvas.drawText(letter, getWidth() / 2f, y, paint);
        }
    }

    static String titleOf(View chip) {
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

    static View iconButton(Activity activity, SlothIcons.Kind kind, String label) {
        FrameLayout button = new FrameLayout(activity);
        button.setContentDescription(label);
        button.setClickable(true);
        button.setFocusable(true);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(activity, 22), dp(activity, 22));
        lp.gravity = Gravity.CENTER;
        button.addView(SlothIcons.decorative(activity, kind, 22, SlothTheme.ink()), lp);
        return button;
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

    private static android.graphics.drawable.GradientDrawable round(Activity activity, int color, int radius) {
        android.graphics.drawable.GradientDrawable shape =
                new android.graphics.drawable.GradientDrawable();
        float density = activity == null ? 3f : activity.getResources().getDisplayMetrics().density;
        shape.setCornerRadius(radius * density);
        shape.setColor(color);
        return shape;
    }

    private static int dp(Activity activity, int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
