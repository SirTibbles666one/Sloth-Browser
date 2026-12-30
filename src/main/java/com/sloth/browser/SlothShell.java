package com.sloth.browser;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * The customisable shell for Sloth Browser 1091: a permanent top search bar and a
 * pull-down drawer holding tabs and widgets.
 *
 * It is an overlay on the activity's content view, so the GeckoView page keeps its
 * own layout. The app's original chrome row is collapsed and hidden, but its bound
 * widgets stay alive: every control here forwards to them with performClick(), so
 * history, tabs, menu and the updater keep the browser's own behaviour. The address
 * field mirrors the real omnibox and hands typed text to MainActivity.go(String).
 */
public final class SlothShell {

    private static final boolean DEBUG = Boolean.getBoolean("sloth.shell.debug");

    /** A view's own post() queues until it is attached; the animation must not depend on that. */
    private static final android.os.Handler MAIN =
            new android.os.Handler(android.os.Looper.getMainLooper());

    // filled from the active theme when the shell is built
    static int BG = 0xFF0F1512;
    static int SURFACE = 0xFF16201B;
    static int CARD = 0xFF1B2722;
    static int INK = 0xFFEEF7F1;
    static int DIM = 0xFF8FA598;
    static int ACCENT = SlothTheme.accent();
    static int LINE = SlothTheme.lineAt(0x1F);

    /**
     * Draw under the system bars instead of inside them.
     *
     * <p>On Android 15 this is already the platform's default and the old status bar colour
     * call is ignored, which is why the band above our panel was the system's. Asking for it
     * explicitly makes the behaviour the same on every device we support: the page reaches the
     * top of the screen, and the panel, the status strip and the nav bar are all ours to
     * paint. Every position here is measured from laid-out views rather than computed from
     * constants, so removing the decor's inset cannot double-count it.</p>
     */
    static void requestEdgeToEdge(Activity activity) {
        Window window = activity == null ? null : activity.getWindow();
        if (window == null) {
            return;
        }
        if (edgeFellBack) {
            // a window that was reverted stays reverted: rebuild() calls this again, and asking
            // a second time undid the fallback one frame after it was applied
            return;
        }
        try {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                window.setDecorFitsSystemWindows(false);
                window.setStatusBarColor(android.graphics.Color.TRANSPARENT);
                window.setNavigationBarColor(android.graphics.Color.TRANSPARENT);
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    window.setStatusBarContrastEnforced(false);
                    window.setNavigationBarContrastEnforced(false);
                }
            } else {
                View decor = window.getDecorView();
                decor.setSystemUiVisibility(decor.getSystemUiVisibility()
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
                window.setStatusBarColor(android.graphics.Color.TRANSPARENT);
                window.setNavigationBarColor(android.graphics.Color.TRANSPARENT);
            }
            edgeToEdge = true;
        } catch (RuntimeException e) {
            SlothLog.error("could not ask the window to draw under the system bars");
        }
    }

    static void applyTheme() {
        BG = SlothTheme.bg();
        SURFACE = SlothTheme.surface();
        CARD = SlothTheme.card();
        INK = SlothTheme.ink();
        DIM = SlothTheme.dim();
        ACCENT = SlothTheme.accent();
        LINE = SlothTheme.line();
    }

    private SlothShell() {
    }

    /* ------------------------------------------------------------------ state */
    private static View overlay;
    private static View drawer;
    private static int peekPx;
    /** The seat the drawer last rested on, so haptics fire on a change and not a repeat. */
    private static int lastSeat = -1;
    /** True while the app's own settings screen owns the panel. */
    private static boolean settingsOpen;
    private static View libraryPage;
    private static View findBar;
    private static View gripBar;
    /** Which surface claimed the last drag: bar, strip, content, board or grip. */
    static String dragSource = "none";
    private static View dock;
    private static View main;
    private static int dockH = -1, dockTop, dockBottom, dockPadL, dockPadR, mainH;
    private static View appRoot;
    private static final java.util.HashMap<String, View> lookups = new java.util.HashMap<>();
/** The app's own bar. Always collapsed: nothing in this shell needs it. */
    private static final String[] CHROME = {
            "chromeDock", "chromeMain", "chromeGrip", "chromeToolRow", "chromeFavRow",
            "chromeMore", "chromeWidgetGrid"
    };
    /** The app's panel, which Settings and the menu are built into. Lent, not kept. */
    private static final String[] PANEL = {"panel", "panelBody"};
    private static final java.util.HashMap<String, int[]> legacyState = new java.util.HashMap<>();
    private static int appRootPadTop = -1;
    /** The page's own bottom padding, kept so the nav bar can be cleared under it. */
    private static int appRootPadBottom = -1;
    /** True once the window was asked to draw under the system bars, for the harness. */
    static boolean edgeToEdge;
    /** Set when the edge-to-edge window was rejected on evidence and decor fitting restored. */
    static boolean edgeFellBack;
    private static boolean edgeChecked;
    /** Height of the system status bar; the shell must not draw over it. */
    private static int statusInset;
    /** Whether the drawer is meant to be open; a stray height without this is debris. */
    private static boolean openIntent;
    /** Expanded height, fitted to the content the first time it is measured. */
    private static int expandedPx;
    /** Height the board measured when expandedPx was cached, to notice content changes. */
    private static int measuredContentH;
    private static ScrollView scroller;
    private static SlothBoard board;
    /** Controls that recede as the bar becomes the dashboard. */
    private static final java.util.ArrayList<View> chromeViews = new java.util.ArrayList<>();
    /** 1 when collapsed, →0 as the drawer takes over the surface. */
    private static float chromeFade = 1f;
    /** The bottom pill: Back, address, tabs, sheet. */
    private static SlothTopBar topBar;
    /** The slim top bar: page identity, security, load. */
    private static SlothIdentityBar identityBar;
    /** False while the window is paused, so the tick does not run in the background. */
    private static boolean uiActive = true;
    private static android.app.Application.ActivityLifecycleCallbacks life;
    /** The drawer's first seat: one row of tabs. */
    private static SlothStrip strip;
    /** Swatches for every palette; the chip opens this instead of cycling ten times. */
    private static View paletteSheet;
    private static View widgetSheet;
    private static View settingsPage;
    /** The diagnostics report: what the shell can see, for a message about a fault. */
    private static View diagPage;
    private static View searchPage;
    private static View tabsTray;
    private static View menuPage;
    private static View homePage;
    private static View aboutPage;
    /** Which windows already carry the back callback. */
    private static final java.util.WeakHashMap<Activity, Boolean> backInstalled =
            new java.util.WeakHashMap<>();
    /** Windows whose callback already carries the fallback wrapper. */
    private static final java.util.WeakHashMap<Activity, Boolean> callbackInstalled =
            new java.util.WeakHashMap<>();
    private static View statusScrim;
    /** True when the status bar glyphs were asked to be dark, for the harness. */
    static boolean statusIconsLight;
    private static View barView;
    /** The painted scene, kept so it can be told how far out the drawer is. */
    private static SlothBackdrop backdropView;
    /** True while the sheet is showing the strip rather than the board. */
    private static boolean peekShowing;
    /** The shadow and hinge line at the sheet's top edge. */
    /** What the strip was last built from, so an unchanged strip is not rebuilt. */
    /** One drag for the strip and everything on it, so it starts wherever the finger lands. */
    private static SlothDrag stripDrag;
    private static View barWrapView;
    /** How the drawer moves: drag, release, settle. One per window. */
    private static SlothSheet sheet;
    /** The union's own state, so a drag does not re-allocate its backgrounds per frame. */
    private static boolean unionOpen;
    /** Counters for the diagnostics line: how much work a drag actually did. */
    private static int dragWrites;
    private static int pageRelayouts;

    /**
     * Which shell an animation belongs to.
     *
     * <p>Frame runnables were never cancelled. A close that landed mid-animation was undone
     * by the animation's remaining frames, which put the drawer back over the page; a
     * rebuild mid-animation wrote the old target into the new surface. Each frame now
     * checks that its shell still stands.</p>
     */
    private static int gen;

    /** The shell's animation generation: a frame from an older one belongs to a dead gesture. */
    static int generation() {
        return gen;
    }

    /** A finger is on the sheet. */
    private static boolean dragging() {
        return sheet != null && sheet.dragging();
    }

    /** A settle is carrying the sheet to a seat. */
    private static boolean animating() {
        return sheet != null && sheet.animating();
    }

    /* ---------------------------------------------------------------- helpers */
    private static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    private static GradientDrawable round(Context c, float radius, int color, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(dp(c, radius));
        d.setColor(color);
        if (stroke != 0) {
            d.setStroke(Math.max(1, dp(c, 1)), stroke);
        }
        return d;
    }

    static Object field(Object target, String name) throws Exception {
        Class<?> c = target.getClass();
        while (c != null) {
            try {
                java.lang.reflect.Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    static View bound(Activity activity, String name) {
        try {
            Object binding = field(activity, "binding");
            Object v = field(binding, name);
            return v instanceof View ? (View) v : null;
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothShell.bound", ignored);
            return null;
        }
    }
/**
     * The tab strip is NOT reliably the "slotTabs" binding: the app tags it
     * "tab-squares" (TabSquares) and its chips "tab". A binding lookup that quietly
     * returns null is how the drawer ended up with no tab list at all.
     * Try the binding, then the tag, then infer the parent of the chip-tagged views.
     */
    static ViewGroup resolveStrip(Activity activity) {
        View root = activity.getWindow().getDecorView();
        View tagged = byTagDeep(root, "tab-squares");
        if (tagged instanceof ViewGroup && tabChipCount((ViewGroup) tagged) > 0) {
            return (ViewGroup) tagged;
        }
        // whichever container holds the views the app tags "tab"
        java.util.Map<ViewGroup, Integer> counts = new java.util.HashMap<>();
        collectTagParents(root, "tab", counts);
        ViewGroup best = null;
        int bestCount = 0;
        for (java.util.Map.Entry<ViewGroup, Integer> e : counts.entrySet()) {
            if (e.getValue() > bestCount) {
                best = e.getKey();
                bestCount = e.getValue();
            }
        }
        if (best != null) {
            return best;
        }
        View binding = resolve(activity, "slotTabs");
        if (binding instanceof ViewGroup && tabChipCount((ViewGroup) binding) > 0) {
            return (ViewGroup) binding;
        }
        return binding instanceof ViewGroup ? (ViewGroup) binding : null;
    }

    /** How many of this group's children are the browser's own tab chips. */
    private static int tabChipCount(ViewGroup group) {
        int n = 0;
        for (int i = 0; i < group.getChildCount(); i++) {
            if ("tab".equals(group.getChildAt(i).getTag())) {
                n++;
            }
        }
        return n;
    }

    private static void collectTagParents(View view, String tag, java.util.Map<ViewGroup, Integer> counts) {
        if ("tab".equals(view.getTag()) && view.getParent() instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) view.getParent();
            Integer seen = counts.get(parent);
            counts.put(parent, seen == null ? 1 : seen + 1);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                collectTagParents(group.getChildAt(i), tag, counts);
            }
        }
    }

    /**
     * Call a method the way the app does. Everything worth reaching on MainActivity is
     * PRIVATE - showSettings, showSwitcher, runWidget, showMenu - so getMethod finds
     * nothing and the call dies silently in a catch. Walk the declared methods of the
     * class and its superclasses, open them up, then invoke.
     */
    static Object call(Object target, String name, Class<?>[] types, Object[] args) throws Exception {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                java.lang.reflect.Method method = type.getDeclaredMethod(name, types);
                method.setAccessible(true);
                return method.invoke(target, args);
            } catch (NoSuchMethodException ignored) {
                // keep walking up
            }
        }
        throw new NoSuchMethodException(name);
    }

    static View resolve(Activity activity, String name) {
        View cached = lookups.get(name);
        if (cached != null && cached.getContext() == activity) {
            return cached;
        }
        View found = null;
        try {
            java.lang.reflect.Field made = Class.forName("com.sloth.browser.BarUnion")
                    .getDeclaredField("made");
            made.setAccessible(true);
            Object map = made.get(null);
            if (map instanceof java.util.Map) {
                Object v = ((java.util.Map<?, ?>) map).get(name);
                if (v instanceof View) {
                    found = (View) v;
                }
            }
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothShell.resolve", ignored);
        }
        if (found == null) {
            found = bound(activity, name);
        }
        if (found == null) {
            View decor = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
            found = byTag(decor, name);
        }
        if (found != null) {
            lookups.put(name, found);
        }
        return found;
    }

    static View byTagDeep(View v, String tag) {
        return byTag(v, tag);
    }

    private static View byTag(View v, String name) {
        if (v == null) {
            return null;
        }
        if (name.equals(String.valueOf(v.getTag()))) {
            return v;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = byTag(g.getChildAt(i), name);
                if (hit != null) {
                    return hit;
                }
            }
        }
        return null;
    }

    private static void tap(Activity activity, String name) {
        View v = resolve(activity, name);
        if (v != null) {
            v.performClick();
        }
    }
/** Run on the main thread: the shell's own handler, so a view's queue cannot swallow it. */
    static void post(Runnable work) {
        MAIN.post(work);
    }

    static void postDelayed(Runnable work, long delayMs) {
        MAIN.postDelayed(work, delayMs);
    }

    /** Repeating work with a lifetime: every loop is registered so a new shell can end it. */
    private static final java.util.ArrayList<Runnable> loops = new java.util.ArrayList<>();

    static void every(final long ms, final Runnable work) {
        Runnable tick = new Runnable() {
            @Override
            public void run() {
                if (!loops.contains(this)) {
                    return; // the shell that started this is gone
                }
                try {
                    if (uiActive) {
                        work.run();
                    }
                } finally {
                    if (loops.contains(this) && uiActive) {
                        MAIN.postDelayed(this, ms);
                    }
                }
            }
        };
        loops.add(tick);
        MAIN.postDelayed(tick, ms);
    }

    /** Stop posting loops while the window is in the background, and start them again after. */
    static void setUiActive(boolean active) {
        if (uiActive == active) {
            return;
        }
        uiActive = active;
        if (!active) {
            for (Runnable loop : loops) {
                MAIN.removeCallbacks(loop);
            }
            return;
        }
        for (Runnable loop : loops) {
            MAIN.post(loop);
        }
        tick();
    }

    static boolean uiActiveForTest() {
        return uiActive;
    }

    /** Stop every repeating loop. Called when a shell is replaced, so tiles do not outlive it. */
    static void stopLoops() {
        for (Runnable loop : loops) {
            MAIN.removeCallbacks(loop);
        }
        loops.clear();
    }

    /* ------------------------------------------------------------------ entry */
    /** The activity the current shell was built into. */
    private static Activity owner;

    /** Package-private so the harness can prove a dead activity is no longer held. */
    static boolean ownsActivity(Activity activity) {
        return owner == activity;
    }

    /**
     * Let go of the activity, its views and its loops.
     *
     * <p>The shell is a set of statics hung off one activity's window, so the only thing
     * keeping a finished activity alive was our own reference. Released on detach and on
     * takeover, it cannot outlive the window it draws into.</p>
     */
    /** Release the shell as a window teardown would, for the harness. */
    static void releaseShellForTest() {
        releaseShell();
    }

    /** The seat the drawer last rested on, for the harness. */
    static int lastSeatForTest() {
        return lastSeat;
    }

    static void releaseShell() {
        stopLoops();
        lookups.clear();
        chromeViews.clear();
        if (overlay != null && overlay.getParent() instanceof ViewGroup) {
            ((ViewGroup) overlay.getParent()).removeView(overlay);
        }
        overlay = null;
        drawer = null;
        dock = null;
        main = null;
        sheetView = null;
        surfaceView = null;
        board = null;
        scroller = null;
        topBar = null;
        identityBar = null;
        strip = null;
        barView = null;
        barWrapView = null;
        paletteSheet = null;
        widgetSheet = null;
        settingsPage = null;
        diagPage = null;
        searchPage = null;
        tabsTray = null;
        menuPage = null;
        homePage = null;
        aboutPage = null;
        dockH = -1;
        mainH = 0;
        peekPx = 0;
        openIntent = false;
        settingsOpen = false;
        libraryPage = null;
        findBar = null;
        gripBar = null;
        // the next window's first drag must be able to tick: a seat remembered from a window
        // that is gone would silence the very first settle of the new one
        lastSeat = -1;
        expandedPx = 0;
        measuredContentH = 0;
        if (sheet != null) {
            sheet.dispose();
            sheet = null;
        }
        unionOpen = false;
        chromeFade = 1f;
        // the peek and the painted scene came later; the release has to keep up with them
        stripDrag = null;
        peekShowing = false;
        backdropView = null;
        // the page root is the whole browser view tree: holding it after detach keeps a
        // GeckoView alive, and keeping its padding makes the next window inherit the last one's
        // insets - a rotation that changes the nav bar then pads the page wrongly
        appRoot = null;
        appRootPadTop = -1;
        appRootPadBottom = -1;
        // a new window has its own insets, and may judge the edge request again
        statusInset = 0;
        navSeen = -1;
        edgeChecked = false;
        // frames already posted check this before touching the tree
        gen++;
        lastProbe = 0;
        SlothCover.forget();
        SlothLoad.forget();
        SlothPages.clear();
        // the status band is a view of the window that is going: holding it holds the window
        statusScrim = null;
        overPage = null;
        barTop = null;
        imeInset = 0;
        toolbarHidden = false;
        lastScrollY = 0;
        engineToolbarMax = -1;
        pageShot = null;
        pageShotGen++;
        shrunkForKeyboard = false;
        keyboardHomePx = 0;
        restPx = 0;
        onboardingFinished = false;
        syncPosted = false;
        synced = "";
        owner = null;
        uiActive = true;
        if (life != null) {
            life = null;
        }
    }

    public static void own(final Activity activity) {
        long buildStarted = android.os.SystemClock.elapsedRealtimeNanos();
        try {
            setUiActive(true);
            uiActive = true;
            SlothTheme.load(activity);
            // what went wrong in the last session is worth reading in this one
            SlothLog.attach(activity);
            applyTheme();
            if (activity != null) {
                // before any inset is read: the window must stop fitting content inside the
                // bars, or every measurement below describes the old window
                requestEdgeToEdge(activity);
            }
            guardOff(activity);
            if (overlay == null) {
                // nothing is attached: any loop still running belongs to a dead shell
                stopLoops();
            }
            if (overlay != null) {
                // a rotation or a relaunch leaves the old static pointing at a dead
                // activity; only the live one may reuse the shell
                if (overlay.getContext() == activity && overlay.getParent() != null) {
                    owner = activity;
                    refresh(activity);
                    return;
                }
                // the previous activity is gone: let go of everything that pointed at it
                releaseShell();
            }
            ViewGroup content = (ViewGroup) activity.findViewById(android.R.id.content);
            if (content == null) {
                return;
            }
            owner = activity;
            // a new shell means new views: anything still animating belongs to the old ones
            gen++;
            if (sheet != null) {
                sheet.dispose();
                sheet = null;
            }
            // measured before anything is built: the scrim, the surface's top gap and the
            // find bar are all placed from it, and a zero here put find over the bar
            statusInset = statusBarHeight(activity);

            FrameLayout root = new FrameLayout(activity);
            root.setTag("shell-root");
            root.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            root.setClipChildren(false);
            listenForNavInset(activity, root);

            FrameLayout surface = buildSurface(activity);
            buildStatusScrim(activity, root);
            // Firefox 162 uses one toolbar. Sloth does the same, in its own colours:
            // no separate identity bar in either Top or Bottom mode.
            identityBar = new SlothIdentityBar(activity, identityHost(activity), statusInset);
            identityBar.view().setVisibility(View.GONE);
            root.addView(surface);
            watchLifecycle(activity);
            // the scene sits behind the whole panel, so the bar and the drawer are the
            // same colour at the join - the seam was the sky showing only under the drawer
            backdropView = new SlothBackdrop(activity);
            // The scene belongs to the open sheet. Left visible at rest, it paints a
            // band behind the pill that is wider than the pill.
            backdropView.setVisibility(View.GONE);
            surface.addView(backdropView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            // the bar and the drawer stack in one column: the drawer is the part of the
            // bar that grows, never a sibling that can detach from it
            LinearLayout column = new LinearLayout(activity);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setTag("column");
            surface.addView(column, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            final SlothBar.Listener shellDrag = sheetGesture(activity);
            SlothBar barWrap = buildBar(activity, shellDrag);
            drawer = buildDrawer(activity, shellDrag);
            sheet = new SlothSheet(drawer, sheetHost(activity));
            if (barAtTop(activity)) {
                // the pill is the top bar; the sheet still rises from the bottom
                column.addView(barWrap);
            } else {
                // the sheet grows up from the pill, never down from the top of the screen
                column.addView(drawer);
                column.addView(barWrap);
            }
            buildPages(activity, root);
            if (barAtTop(activity)) {
                FrameLayout.LayoutParams sheetLp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.BOTTOM);
                int inset = dp(activity, 6);
                sheetLp.leftMargin = inset;
                sheetLp.rightMargin = inset;
                drawer.setElevation(dp(activity, 14));
                root.addView(drawer, sheetLp);
            }
            seatSurface(activity, surface, barWrap);

            hideAppChrome(activity);
            adoptPage(activity, content, root);
            content.addView(root);
            probeCover(activity, "shell ready");
            root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    if (owner == activity) {
                        releaseShell();
                    }
                }
            });
            overlay = root;

            // wired last, once the shell is whole: a tick or a back press that lands on a
            // half-built shell has nothing safe to touch
            SlothLog.installCrash(activity.getApplicationContext());
            installBack(activity);
            every(800, new Runnable() {
                @Override
                public void run() {
                    tick();
                }
            });

            // the old bar is gone for good; clear any preference left over from
            // the builds that let you bring it back, so it cannot resurrect itself
            try {
                activity.getSharedPreferences("slothworks", Context.MODE_PRIVATE)
                        .edit().remove("originalBar").apply();
            } catch (Throwable ignored) {
                SlothLog.swallow("SlothShell.own: clear originalBar", ignored);
            }
            refresh(activity);
            lastBuildMs = (android.os.SystemClock.elapsedRealtimeNanos() - buildStarted) / 1e6f;
        } catch (Throwable t) {
            // a shell that failed half-way is worse than none: say why, and let the next
            // call build it again from nothing instead of reusing the pieces
            SlothLog.warn("shell build failed: " + t + " at " + (t.getStackTrace().length > 0
                    ? t.getStackTrace()[0] : "?"));
            if (DEBUG) {
                t.printStackTrace();
            }
            if (overlay == null) {
                releaseShell();
            }
        }
    }

    /** The bottom inset arrives late and changes with gesture navigation: follow it. */
    private static void listenForNavInset(final Activity activity, View root) {
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets insets) {
                int bottom = android.os.Build.VERSION.SDK_INT >= 30
                        ? insets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom
                        : insets.getSystemWindowInsetBottom();
                applyBottomInset(activity, bottom);
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    onKeyboard(activity, insets.getInsets(android.view.WindowInsets.Type.ime()).bottom);
                }
                return insets;
            }
        });
    }

    /**
     * The bottom pill, wrapped in the view that drags the sheet. SlothBar intercepts only
     * once the gesture is unmistakably vertical, so taps on the address field and sideways
     * swipes still belong to the children. A swipe up opens the sheet.
     */
    private static SlothBar buildBar(Activity activity, SlothBar.Listener shellDrag) {
        topBar = new SlothTopBar(activity, barHost(activity), identityHost(activity), true);
        View bar = topBar.view();
        barView = bar;
        chromeViews.clear();
        java.util.Collections.addAll(chromeViews, topBar.controls());
        SlothBar barWrap = new SlothBar(activity);
        barWrap.setTag("drag");
        barWrapView = barWrap;
        barWrap.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        barWrap.setListener(new SlothLabel(shellDrag, "bar"));
        int side = dp(activity, 12);
        barWrap.setPadding(side, dp(activity, 4), side, dp(activity, 6));
        barWrap.setClipChildren(false);
        barWrap.setClipToPadding(false);
        return barWrap;
    }

    private static SlothIdentityBar.Host identityHost(final Activity activity) {
        return new SlothIdentityBar.Host() {
            @Override
            public void reload() {
                tap(activity, "btnReload");
            }

            @Override
            public boolean stop() {
                return SlothShell.stop(activity);
            }

            @Override
            public void siteInfo() {
                tap(activity, "pageInfo");
            }
        };
    }

    private static void watchLifecycle(final Activity activity) {
        if (life != null || activity.getApplication() == null) {
            return;
        }
        life = new android.app.Application.ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(Activity a, android.os.Bundle b) {
            }

            @Override
            public void onActivityStarted(Activity a) {
            }

            @Override
            public void onActivityResumed(Activity a) {
                if (a == owner) {
                    setUiActive(true);
                }
            }

            @Override
            public void onActivityPaused(Activity a) {
                if (a == owner) {
                    setUiActive(false);
                }
            }

            @Override
            public void onActivityStopped(Activity a) {
            }

            @Override
            public void onActivitySaveInstanceState(Activity a, android.os.Bundle b) {
            }

            @Override
            public void onActivityDestroyed(Activity a) {
            }
        };
        try {
            activity.getApplication().registerActivityLifecycleCallbacks(life);
        } catch (Throwable t) {
            SlothLog.swallow("SlothShell.watchLifecycle", t);
            life = null;
        }
    }

    /**
     * The drawer: the strip of tabs over the scrolling board, the band that closes it, and
     * the pickers that open over both. It starts shut and laid flat.
     */
    private static FrameLayout buildDrawer(final Activity activity, SlothBar.Listener shellDrag) {
        FrameLayout sheet = new FrameLayout(activity);
        sheet.setTag("drawer");
        sheetView = sheet;
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(SlothTheme.surface());
        float radius = dp(activity, 22);
        sheetBg.setCornerRadii(new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
        sheet.setBackground(sheetBg);
        sheet.setClipToOutline(true);
        sheet.setElevation(dp(activity, 12));
        // the phone's navigation bar sits at the bottom of the screen; the drawer
        // keeps its footer above it instead of letting the buttons sit underneath
        sheet.setPadding(0, 0, 0, navInset(activity));
        sheet.setVisibility(View.GONE);
        sheet.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0));

        LinearLayout holder = new LinearLayout(activity);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setTag("drawer-holder");
        holder.setPadding(dp(activity, 16), 0, dp(activity, 16), 0);

        // the first seat is a row of tabs; up and down on any of it belongs to the sheet
        strip = new SlothStrip(activity, stripHost(activity));
        stripDrag = new SlothDrag(new SlothLabel(shellDrag, "strip"));
        strip.setDrag(stripDrag);
        holder.addView(strip.view(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        SlothSheetScroll list = new SlothSheetScroll(activity);
        list.setTag("list");
        list.setListener(new SlothLabel(shellDrag, "content"));
        list.setAtFull(new SlothSheetScroll.AtFull() {
            @Override
            public boolean atFull() {
                return drawer != null && drawer.getLayoutParams() != null
                        && drawer.getLayoutParams().height
                        >= fullHeight(activity) - dp(activity, 2);
            }
        });
        scroller = list;
        scroller.setFillViewport(true);
        // the sheet's bottom band is a handle, so the list keeps its last row above it
        scroller.setPadding(0, 0, 0, dp(activity, 30));
        scroller.setClipToPadding(false);

        board = buildBoard(activity);
        scroller.addView(board.view());
        holder.addView(scroller, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // stacking order matters: the widget chooser under the content until it is brought
        // forward, the band AFTER the holder (a handle drawn under the content cannot be
        // touched at all), and the palette last so it covers both
        widgetSheet = SlothPickers.widgets(activity, pickerHost(activity));
        sheet.addView(widgetSheet);
        sheet.addView(holder, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        gripBar = buildGrip(activity, shellDrag);
        sheet.addView(gripBar);
        paletteSheet = SlothPickers.palette(activity, pickerHost(activity));
        if (paletteSheet != null) {
            sheet.addView(paletteSheet);
        }
        // a list over the drawer covers it for the eye; a screen reader must not walk under it
        final View covered = holder;
        sheet.getViewTreeObserver().addOnGlobalLayoutListener(
                new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        hideCovered(covered);
                    }
                });
        return sheet;
    }

    /** The same, found from the drawer: for the places a list opens or closes. */
    static void hideCovered() {
        hideCovered(drawer == null ? null : drawer.findViewWithTag("drawer-holder"));
    }

    /** While a list covers the drawer, what is under it is hidden from a screen reader. */
    static void hideCovered(View holder) {
        boolean cover = (widgetSheet != null && widgetSheet.getVisibility() == View.VISIBLE)
                || (paletteSheet != null && paletteSheet.getVisibility() == View.VISIBLE);
        int want = cover ? View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                : View.IMPORTANT_FOR_ACCESSIBILITY_AUTO;
        if (holder != null && holder.getImportantForAccessibility() != want) {
            holder.setImportantForAccessibility(want);
        }
    }

    /** The drawer's content, wired to the sheet it lives in. */
    private static SlothBoard buildBoard(final Activity activity) {
        SlothBoard made = new SlothBoard(activity);
        made.onSite(thisSite(activity));
        made.onTabCount(tabCount(activity));
        tintStatusBar(activity);
        made.onTabPicked(new Runnable() {
            @Override
            public void run() {
                animateTo(activity, 0);
            }
        });
        made.onResize(new Runnable() {
            @Override
            public void run() {
                // the widgets folded or unfolded: a drawer at the top grows or shrinks with
                // them, so the shelf never opens under the bottom edge
                if (drawer != null && !dragging() && restPx == 0
                        && drawer.getLayoutParams().height > peekPx + dp(activity, 8)) {
                    animateTo(activity, fullSeat(activity));
                }
            }
        });
        made.setEditSink(new Runnable() {
            @Override
            public void run() {
                if (widgetSheet != null) {
                    widgetSheet.bringToFront();
                    widgetSheet.setVisibility(View.VISIBLE);
                    SlothPages.opened(widgetLayer());
            hideCovered();
                }
            }
        });
        return made;
    }

    /**
     * Size the shut panel: the surface carries the status-bar gap, the bar its own height,
     * and the drawer nothing. Everything placed under the bar is placed from this.
     */
    private static void seatSurface(Activity activity, FrameLayout surface, SlothBar barWrap) {
        // the first seat is exactly the strip: one 44 dp row of tabs and its breathing room
        peekPx = dp(activity, 64);
        boolean top = barAtTop(activity);
        int bottom = top ? 0 : navInset(activity) + dp(activity, 8);
        int topPad = top ? statusInset : 0;
        surface.setPadding(0, topPad, 0, bottom);
        int barHeight = barFacePx(activity);
        int wrapHeight = barHeight + barWrap.getPaddingTop() + barWrap.getPaddingBottom();
        barWrap.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, wrapHeight));
        // the surface is exactly the pill until the sheet grows it
        surfaceBarPx = wrapHeight + bottom + topPad;
        if (identityBar != null) {
            identityBar.setStatusInset(statusInset);
        }
        placeFind();
        applySurfaceHeight(activity, 0);
    }

    /**
     * The one gesture that moves the sheet. The bar, the strip, the list and the grip all
     * report into it, labelled, so whichever of them claims a drag drives the same height.
     */
    private static SlothBar.Listener sheetGesture(final Activity activity) {
    return new SlothBar.Listener() {
            @Override
            public void onDragStart(float y, float carry) {
                if (sheet != null) {
                    sheet.grab(carry);
                }
            }

            @Override
            public void onDrag(float dy) {
                if (drawer != null && sheet != null) {
                    sheet.move(dy);
                }
            }

            @Override
            public boolean onSwipe(float dx) {
                return swipeTab(activity, dx < 0);
            }

            @Override
            public void onRelease(float velocity) {
                if (sheet != null) {
                    sheet.release(velocity);
                }
            }

            @Override
            public void onTap() {
                if (drawer == null || blockForFirstRun(activity)) {
                    return;
                }
                boolean open = drawer.getLayoutParams().height > dp(activity, 24);
                if (!open) {
                    leaveSettings(activity);
                }
                // a tap on the pill is the sheet's front door: the strip of tabs first
                animateTo(activity, open ? 0 : peekPx);
            }
        };
    }

    /** The full-screen pages that open over everything: settings, library, find, diagnostics. */
    private static void buildPages(final Activity activity, FrameLayout root) {
        settingsPage = SlothSettings.build(activity, new Runnable() {
            @Override
            public void run() {
                if (settingsPage != null) {
                    settingsPage.setVisibility(View.GONE);
                }
                rebuild(activity);
            }
        }, new Runnable() {
            // a row that opens one of the browser's screens must get out of the way,
            // or the screen opens underneath a page that still covers it
            @Override
            public void run() {
                if (settingsPage != null) {
                    settingsPage.setVisibility(View.GONE);
                }
            }
        });
        // full screen, above the surface: the drawer closes when Settings opens, and a
        // page parented to a closed drawer is clipped to nothing - which is what the
        // first render of this screen showed
        root.addView(settingsPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        settingsPage.setVisibility(View.GONE);
        libraryPage = SlothLibrary.build(activity, new SlothLibrary.Sink() {
            @Override
            public void openUrl(String url) {
                if (libraryPage != null) {
                    libraryPage.setVisibility(View.GONE);
                }
                syncBrowsingChrome();
                gotoUrl(activity, url);
            }
        }, new Runnable() {
            @Override
            public void run() {
                if (libraryPage != null) {
                    libraryPage.setVisibility(View.GONE);
                }
                syncBrowsingChrome();
            }
        });
        root.addView(libraryPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        libraryPage.setVisibility(View.GONE);
        findBar = SlothFind.build(activity, new Runnable() {
            @Override
            public void run() {
                closeFind(activity);
            }
        });
        FrameLayout.LayoutParams findLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        // under the bar, not over it: placeFind() sets the margin once the bar is measured
        root.addView(findBar, findLp);
        findBar.setVisibility(View.GONE);
        diagPage = SlothDiag.page(activity);
        diagPage.setPadding(0, 0, 0, modalBottomPx(activity));
        root.addView(diagPage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        diagPage.setVisibility(View.GONE);
        searchPage = SlothSearch.build(activity, searchHost(activity));
        root.addView(searchPage, match());
        searchPage.setVisibility(View.GONE);
        tabsTray = SlothTabsTray.build(activity, trayHost(activity));
        root.addView(tabsTray, match());
        tabsTray.setVisibility(View.GONE);
        menuPage = SlothMenu.build(activity, menuHost(activity));
        root.addView(menuPage, match());
        menuPage.setVisibility(View.GONE);
        homePage = SlothHome.build(activity);
        root.addView(homePage, match());
        homePage.setVisibility(View.GONE);
        aboutPage = SlothAbout.build(activity, aboutHost(activity));
        root.addView(aboutPage, match());
        aboutPage.setVisibility(View.GONE);
    }

    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    /** The band at the sheet's bottom edge that closes it: a short line marks it. */
    private static View buildGrip(Activity activity, SlothBar.Listener shellDrag) {
        // the band was invisible, which is right for a gesture and wrong for discovery:
        // a 36 x 3 dp line marks it without becoming the grabber band that was removed
        FrameLayout gripWell = new FrameLayout(activity);
        gripWell.setTag("close-grip");
        gripWell.setContentDescription("Drag to close the drawer");
        View gripMark = new View(activity);
        android.graphics.drawable.GradientDrawable mark =
                new android.graphics.drawable.GradientDrawable();
        mark.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        mark.setCornerRadius(dp(activity, 2));
        mark.setColor(0x3DFFFFFF);
        gripMark.setBackground(mark);
        FrameLayout.LayoutParams markLp = new FrameLayout.LayoutParams(
                dp(activity, 36), dp(activity, 3));
        markLp.gravity = Gravity.CENTER;
        gripWell.addView(gripMark, markLp);
        gripBar = gripWell;
        // SlothDrag returns false for the down so a tap on a tab square still clicks.
        // This view is not a square. Unless it accepts the down itself, the sheet's
        // hit test falls through the band and the drag never starts - dispatching
        // the gesture straight at the handle hides that, which is how 1251 shipped
        // a band that was on top and still could not be touched
        gripBar.setClickable(true);
        gripBar.setFocusable(true);
        gripBar.setOnTouchListener(new SlothDrag(new SlothLabel(shellDrag, "grip")));
        final FrameLayout.LayoutParams gripLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 30));
        gripLp.gravity = Gravity.TOP;
        gripBar.setVisibility(View.GONE);
        gripWell.setLayoutParams(gripLp);
        return gripWell;
    }

    /** The panel: one clipped slab that is the bar closed and the bar plus drawer open. */
    private static FrameLayout buildSurface(Activity activity) {
        // ------------------------------------------------- one surface, not two
        // The bar and the drawer are a single clipped container. The drawer cannot
        // detach, overlap the bar, or leave a sliver behind, because it is not a
        // sibling of the bar any more: it is the part of the bar that grows.
        FrameLayout surface = new FrameLayout(activity);
        surface.setTag("surface");
        surface.setClipChildren(true);
        surface.setClipToOutline(false);
        // the panel is a thing lying over the page. Paint inside the sheet can only
        // light the sheet, so the lift has to be the system's shadow: that needs an
        // outline to cast around, and this panel has never had one.
        surface.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRect(0, 0, view.getWidth(), view.getHeight());
            }
        });
        // At rest the pill casts its own shadow. A shadow on this full-width surface
        // reads as a strip wider than the pill.
        surface.setElevation(0);
        // ONE shape, set once: the surface is a slab with the same radius whether it is
        // a bar or a full dashboard. It used to swap between a capsule and a slab as it
        // opened, and a shape that changes halfway is what made it read as two boxes.
        GradientDrawable slab = new GradientDrawable();
        slab.setColor(SlothTheme.surface());
        int topRadius = dp(activity, 26);
        int bottomRadius = dp(activity, 26);
        slab.setCornerRadii(new float[]{topRadius, topRadius, topRadius, topRadius,
                bottomRadius, bottomRadius, bottomRadius, bottomRadius});
        surface.setBackground(null);
        surface.setClipToOutline(false);
        surfaceView = surface;
        FrameLayout.LayoutParams surfaceLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM);
        // the same inset at every height: one card that grows, never a bar that becomes a
        // sheet. The margins are the only thing that makes a floating panel read as
        // floating, and they do not change as it opens.
        int inset = dp(activity, 6);
        surfaceLp.leftMargin = inset;
        surfaceLp.rightMargin = inset;
        if (barAtTop(activity)) {
            surfaceLp.gravity = Gravity.TOP;
        }
        surface.setLayoutParams(surfaceLp);
        surfaceSized = false;
        return surface;
    }

    /** The status bar band, painted in the panel's colour. */
    private static void buildStatusScrim(Activity activity, FrameLayout root) {
        // The status bar strip belongs to the app, and on Android 15 the platform paints
        // it edge to edge: leaving it to the system gives a band of a different colour
        // above a panel that is ours. Paint it in the panel's own colour and tell the
        // platform which way the glyphs must point.
        View scrim = new View(activity);
        scrim.setTag("status-scrim");
        scrim.setBackgroundColor(SlothTheme.surface());
        scrim.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        FrameLayout.LayoutParams scrimLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(0, statusInset), Gravity.TOP);
        root.addView(scrim, scrimLp);
        statusScrim = scrim;
        paintStatusBar(activity);
    }

    /** The app's own chrome and panel are replaced by the shell: lay them flat. */
    private static void hideAppChrome(Activity activity) {
        // collapse the original chrome and drawer: the new shell replaces both.
        // The chrome is never lent out - an empty strip of it under the bar is
        // exactly the "weird box" that shows up when it is left laid out.
        for (String name : CHROME) {
            collapse(activity, name);
        }
        hideAppTabs(activity);
        if (!settingsOpen) {
            for (String name : PANEL) {
                collapse(activity, name);
            }
        }
    }

    /** The app's own tab strip is mirrored in the sheet: it must not sit under the identity bar. */
    private static void hideAppTabs(Activity activity) {
        View strip = resolve(activity, "slotTabs");
        if (strip != null) {
            collapseView(strip);
        }
        View tagged = byTagDeep(activity.getWindow().getDecorView(), "tab-squares");
        if (tagged != null) {
            collapseView(tagged);
        }
    }

    /** Whatever the app laid out underneath is the page: it moves down to clear the bar. */
    private static void adoptPage(final Activity activity, ViewGroup content, FrameLayout root) {
        // whatever the app laid out underneath is the page; it gets pushed down
        // so the bar never covers the top of a site
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            if (child != root) {
                appRoot = child;
                break;
            }
        }
        if (appRoot != null) {
            if (appRootPadTop < 0) {
                appRootPadTop = appRoot.getPaddingTop();
                // the window now runs under the nav bar, so the page has to keep its own
                // distance from it or the last line of every site sits under the pill
                appRootPadBottom = Math.max(appRoot.getPaddingBottom(), navInset(activity));
                appRoot.setPadding(appRoot.getPaddingLeft(), appRoot.getPaddingTop(),
                        appRoot.getPaddingRight(), appRootPadBottom);
            }
            alignPageToBar(activity, 0);
            root.post(new Runnable() {
                @Override
                public void run() {
                    if (owner == activity) {
                        alignPageToBar(activity, drawer == null ? 0
                                : drawer.getLayoutParams().height);
                    }
                }
            });
        }
    }

    /** When the last cover probe ran, so a busy screen does not fill the log with probes. */
    private static long lastProbe;

    /**
     * Ask, shortly after a page should be up, whether anything is drawn over it.
     *
     * <p>Delayed because a page that has just been asked for has not been laid out yet, and
     * probed on the main thread because the answer is about views.</p>
     */
    static void probeCover(final Activity activity, final String when) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastProbe < 4000) {
            return;
        }
        lastProbe = now;
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (owner != activity) {
                    return;
                }
                SlothCover.probe(activity, when);
            }
        }, 1200);
    }

    static boolean navigate(Activity activity, EditText field) {
        // a page you asked to leave should not stay on top of the page you asked to open
        hideSettingsPage(activity);
        String wanted = field.getText() == null ? "" : field.getText().toString();
        // the address is typed into a mirror of the app's own omnibox. The app's routine
        // reads the field it is given, but the app also keeps its own widget - and a mirror
        // that has drifted from it is how you type an address and have nothing happen.
        field = syncOmnibox(activity, field);
        SlothLog.note("navigating: " + wanted);
        probeCover(activity, "after " + wanted);
        try {
            java.lang.reflect.Method go = Class.forName("com.sloth.browser.DrawerFace")
                    .getDeclaredMethod("go", Activity.class, EditText.class);
            go.setAccessible(true);
            go.invoke(null, activity, field);
            // and the panel you typed from gets out of the way of the page it asked for
            closeDrawerFor(activity);
            return true;
        } catch (Throwable t) {
            SlothLog.note("navigation failed: " + t.getClass().getSimpleName());
            return false;
        }
    }

    /** A rounded box with an optional hairline, in the active palette. */
    static GradientDrawable box(Activity activity, float radius, int fill, int stroke) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(activity, radius));
        shape.setColor(fill);
        if (stroke != 0) {
            shape.setStroke(Math.max(1, dp(activity, 1)), stroke);
        }
        return shape;
    }

    /** What a pick in the widget or palette list does to the shell. */
    private static SlothPickers.Host pickerHost(final Activity activity) {
        return new SlothPickers.Host() {
            @Override
            public boolean widgetShown(String kind) {
                return board != null && !board.isHidden(kind);
            }

            @Override
            public void toggleWidget(String kind) {
                if (board != null) {
                    board.toggleWidget(kind);
                }
                // the drawer's own content changes, so the surface is rebuilt - but the
                // drawer was open when this was tapped, so it comes back at the same
                // height with the list still on show rather than shutting in the face
                // of the person using it
                final int wasOpen = drawer == null ? 0 : drawer.getLayoutParams().height;
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (owner != activity) {
                            return; // the window that asked for this is gone
                        }
                        rebuild(activity);
                        if (wasOpen > 0) {
                            setDrawerHeight(activity, wasOpen);
                            openWidgetChooser(activity);
                        }
                    }
                });
            }

            @Override
            public void pickPalette(int which) {
                SlothTheme.select(activity, which);
                // the choice is made, so the drawer gets out of the way: close it first,
                // then rebuild the surface in the new palette next frame
                if (paletteSheet != null) {
                    paletteSheet.setVisibility(View.GONE);
                }
                if (drawer != null) {
                    setDrawerHeight(activity, 0);
                    openIntent = false;
                }
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (owner != activity) {
                            return; // the window that asked for this is gone
                        }
                        rebuild(activity);
                    }
                });
            }
        };
    }

    /**
     * Open one of the app's own screens.
     *
     * <p>These used to be borrowing the app's panel, which meant a box of the app's own
     * chrome appeared with the page behind it - the "old box". The page the shell draws
     * carries the same destinations now, so the panel is never lent out and the request
     * lands on our page instead.</p>
     */
    static void openPanel(Activity activity, String kind) {
        closeDrawerFor(activity);
        if (!"bookmarks".equals(kind) && !"history".equals(kind) && !"downloads".equals(kind)) {
            SlothLog.note("panel " + kind + " opened on our page");
            openSettingsPage(activity);
            return;
        }
        // these three are lists the browser builds itself: the panel is the only place they
        // can draw. Lend it, then look: a panel the app did not fill is the empty box again.
        lendPanel(activity);
        int before = panelContentCount(activity);
        try {
            call(activity, "openPanel", new Class<?>[]{String.class}, new Object[]{kind});
        } catch (Throwable t) {
            SlothLog.note("openPanel(" + kind + ") failed: " + t.getClass().getSimpleName());
            releasePanel(activity);
            return;
        }
        verifyLoan(activity, kind, before);
    }

    /**
     * Bookmarks and history in our own page, drawn from the engine's records.
     *
     * <p>The panel loan is the fallback, not the plan: when the engine will not answer there is
     * nothing to list, and lending the app its panel at least gives it a chance to draw.</p>
     */
    static void openLibrary(Activity activity, String kind) {
        closeDrawerFor(activity);
        View page = libraryPage;
        if (page == null || page.getContext() != activity) {
            View found = findTagged((ViewGroup) activity.findViewById(android.R.id.content),
                    "library-page");
            page = found != null ? found : page;
            libraryPage = page;
        }
        if (page == null || !SlothLibrary.show(page, kind)) {
            SlothLog.note("no library page in this window; lending the panel instead");
            openPanel(activity, kind);
            return;
        }
        page.bringToFront();
        page.setVisibility(View.VISIBLE);
        syncBrowsingChrome();
        SlothPages.opened(layer("the library", page, false, new Runnable() {
            @Override
            public void run() {
                if (libraryPage != null) {
                    libraryPage.setVisibility(View.GONE);
                }
                syncBrowsingChrome();
            }
        }));
        SlothLog.note("library opened: " + kind);
    }

    /**
     * Open a page the library listed.
     *
     * <p>Through the omnibox and navigate(), the path the address pill already uses - writing
     * the app's own field and letting the browser's routine read it keeps the app's widget and
     * the page in step. The activity's own go() is the fallback, not the plan.</p>
     */
    static void gotoUrl(Activity activity, String url) {
        View real = resolve(activity, "urlBar");
        if (real instanceof EditText) {
            EditText field = (EditText) real;
            field.setText(url);
            field.setSelection(field.getText().length());
            if (navigate(activity, field)) {
                SlothLog.note("library opened " + url);
                return;
            }
        }
        try {
            call(activity, "go", new Class<?>[]{String.class}, new Object[]{url});
            SlothLog.note("library opened " + url + " (direct)");
        } catch (Throwable t) {
            SlothLog.note("library could not open " + url + ": " + t.getClass().getSimpleName());
            openDrawer(activity);
        }
    }

    /** Hand the app its panel at a real height, so its own lists have somewhere to draw. */
    static void lendPanel(Activity activity) {
        settingsOpen = true;
        for (String name : PANEL) {
            View v = resolve(activity, name);
            if (v == null) {
                continue;
            }
            int[] st = legacyState.get(name);
            ViewGroup.LayoutParams lp = v.getLayoutParams();
            if (lp != null && st != null) {
                lp.height = st[0];
                v.setLayoutParams(lp);
            }
            v.setVisibility(View.VISIBLE);
        }
        ensurePanelRoom(activity);
    }
/**
     * Ask the app to close its own panel.
     *
     * <p>The browser collapses its page view to nothing while a panel is up - that is how
     * the panel gets the whole screen. If the panel is taken away without telling it, the
     * page stays 1280x0: a black window with an address in it. closePanel() is what restores
     * it, so every release of the loan calls it.</p>
     */
    static void closeAppPanel(Activity activity) {
        try {
            call(activity, "closePanel", new Class<?>[]{}, new Object[]{});
            SlothLog.note("app panel closed");
        } catch (Throwable t) {
            SlothLog.warn("no way to close the app panel: " + t.getClass().getSimpleName());
        }
        ensurePageVisible(activity);
    }

    /**
     * A page view with no height is a black page.
     *
     * <p>Checked after anything that could have collapsed it. If the app left the page at
     * zero height and is not showing a panel, this puts it back and says so, because the
     * alternative is the owner photographing a black rectangle again.</p>
     */
    static void ensurePageVisible(Activity activity) {
        View page = SlothCover.page(activity);
        if (page == null || page.getHeight() > 0 || page.getVisibility() != View.VISIBLE) {
            return;
        }
        ViewGroup.LayoutParams lp = page.getLayoutParams();
        if (lp != null && lp.height == 0) {
            lp.height = ViewGroup.LayoutParams.MATCH_PARENT;
            page.setLayoutParams(lp);
            page.requestLayout();
            SlothLog.warn("page was 0px tall; asked for the full height");
        }
    }

    /**
     * How much the app has put in its panel, counted all the way down.
     *
     * <p>Counting only the panel body's immediate children missed a list drawn inside a
     * scroller - the app had filled the screen and the count still read zero, which is how
     * a working Bookmarks screen was reported as "nothing drew".</p>
     */
    static int panelContentCount(Activity activity) {
        View body = resolve(activity, "panelBody");
        if (body == null) {
            body = resolve(activity, "panel");
        }
        return body == null ? 0 : countViews(body, body);
    }

    private static int countViews(View view, View root) {
        int total = view == root ? 0 : 1;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                total += countViews(group.getChildAt(i), root);
            }
        }
        return total;
    }

    /**
     * Look, a moment later, at whether the app actually drew its list.
     *
     * <p>A lent panel that stays empty is the box the owner complained about, so the loan is
     * checked rather than assumed: if the count of views in the panel has not moved, the
     * panel is closed and the report says which screen drew nothing.</p>
     */
    static void verifyLoan(final Activity activity, final String kind, final int before) {
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (owner != activity) {
                    return;
                }
                // drawing means the app added views of its own, not that a body exists
                boolean drew = panelContentCount(activity) > before;
                if (!drew) {
                    SlothLog.note("nothing drew in the panel for " + kind + "; closed it");
                    releasePanel(activity);
                    openSettingsPage(activity);
                } else {
                    SlothLog.note("the app drew " + kind + " in the panel");
                }
            }
        }, 700);
    }

    /** Palettes change the whole surface, so the shell is rebuilt rather than repainted. */
    static void rebuild(Activity activity) {
        try {
            if (overlay != null && overlay.getParent() instanceof ViewGroup) {
                ((ViewGroup) overlay.getParent()).removeView(overlay);
            }
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothShell.rebuild", ignored);
        }
        overlay = null;
        gen++;
        if (sheet != null) {
            sheet.dispose();
        }
        stopLoops();
        own(activity);
    }
/**
     * The app's screens draw underneath our panel. Leaving the drawer open would put it
     * on top of the thing the tap just opened - which is exactly what "Settings does not
     * appear" looks like.
     */
    private static void closeDrawerFor(Activity activity) {
        openIntent = false;
        // anything still travelling was travelling somewhere else
        gen++;
        if (sheet != null) {
            sheet.stop();
        }
        if (drawer != null && drawer.getLayoutParams().height > 0) {
            setDrawerHeight(activity, 0);
        }
    }

    /**
     * A request for the app's settings screen, answered with ours.
     *
     * <p>The app's own screen draws into its panel, and that panel is the box that used to
     * sit empty over the page. Our page carries the same switches and can actually be read,
     * so this opens it and leaves the panel shut.</p>
     */
    static void openAppSettings(Activity activity, String section) {
        closeDrawerFor(activity);
        releasePanel(activity);
        SlothLog.note("app settings (" + (section == null || section.isEmpty() ? "top" : section)
                + ") opened on our page");
        openSettingsPage(activity);
    }

    /**
     * A panel with no height is a blank screen.
     *
     * <p>The heights the shell remembers are the heights the app's own chrome had when it
     * was put away - and chrome that was already hidden was remembered as zero. Lending
     * those back gives the app nowhere to draw, which reads as a blank page. So after a
     * screen is opened the panel is given a real height, once, on the next frame.</p>
     */
    static void ensurePanelRoom(Activity activity) {
        final Activity target = activity;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (owner != target) {
                    return;
                }
                if (!settingsOpen) {
                    // the loan ended before this frame arrived: a panel shown now would be
                    // the empty box, delivered one frame after we put it away
                    return;
                }
                View panel = resolve(target, "panel");
                if (panel == null) {
                    SlothLog.note("no panel to lend room to");
                    return;
                }
                ViewGroup.LayoutParams lp = panel.getLayoutParams();
                if (lp != null && (lp.height == 0 || panel.getHeight() == 0)) {
                    lp.height = panelHeight(target);
                    panel.setLayoutParams(lp);
                }
                panel.setVisibility(View.VISIBLE);
                View body = resolve(target, "panelBody");
                if (body != null) {
                    body.setVisibility(View.VISIBLE);
                    ViewGroup.LayoutParams blp = body.getLayoutParams();
                    if (blp != null && blp.height == 0) {
                        blp.height = ViewGroup.LayoutParams.MATCH_PARENT;
                        body.setLayoutParams(blp);
                    }
                }
            }
        });
    }

    /** Give a picker somewhere to appear when it is opened from outside the drawer. */
    private static void ensureDrawerOpen(Activity activity) {
        if (drawer == null) {
            return;
        }
        // the top seat, from shut or from the strip: a list squeezed into the strip's 64 dp
        // shows two rows of itself, and any other height is one the drawer cannot rest at
        int full = fullSeat(activity);
        if (drawer.getLayoutParams().height < full) {
            setDrawerHeight(activity, full);
            openIntent = true;
        }
    }

    /**
     * Whether the layers that are showing agree with each other.
     *
     * <p>Every bug reported against this shell has been an ordering fault: a page on top of
     * the screen it opened, a list inside a shut drawer, a panel with no height. None were
     * missing controls. This asks the views themselves, after a transition, whether what is
     * on screen makes sense - and returns the first thing that does not, or null.</p>
     */
    static String mislay() {
        boolean drawerUp = drawer != null && drawer.getLayoutParams() != null
                && drawer.getLayoutParams().height > 0;
        if (settingsPage != null && settingsPage.getVisibility() == View.VISIBLE && drawerUp) {
            return "the settings page is up over an open drawer";
        }
        if (paletteSheet != null && paletteSheet.getVisibility() == View.VISIBLE && !drawerUp) {
            return "the palette list is up inside a shut drawer";
        }
        if (widgetSheet != null && widgetSheet.getVisibility() == View.VISIBLE && !drawerUp) {
            return "the widget list is up inside a shut drawer";
        }
        if (settingsPage != null && settingsPage.getVisibility() == View.VISIBLE) {
            View panel = owner == null ? null : resolve(owner, "panel");
            if (panel != null && panel.getVisibility() == View.VISIBLE && panel.getHeight() > 0) {
                return "the settings page is covering a screen the app opened";
            }
            ViewGroup parent = (ViewGroup) settingsPage.getParent();
            if (parent != null) {
                // our own pages stack on Settings - Diagnostics and the library are opened from
                // it, and Back returns to it. Anything else drawn over it is a fault
                for (int i = parent.getChildCount() - 1; i >= 0; i--) {
                    View above = parent.getChildAt(i);
                    if (above == settingsPage) {
                        break;
                    }
                    if (above.getVisibility() == View.VISIBLE && above != diagPage
                            && above != libraryPage) {
                        return "something is drawn over the settings page";
                    }
                }
            }
        }
        return null;
    }

    /** Record a transition that left the layers disagreeing, where a person can read it. */
    static void checkLayers(String when) {
        String breach = mislay();
        if (breach != null) {
            SlothLog.note(when + ": " + breach);
        }
    }

    /**
     * Screen privacy off, once.
     *
     * <p>The browser ships with screenshots blocked, which also blocks a person from
     * showing anyone what they are looking at - including this shell's own screens when
     * something looks wrong. It is cleared once per install and remembered, so turning it
     * back on by hand in Screen settings sticks instead of being undone at every launch.</p>
     */
    static boolean guardOff(Activity activity) {
        boolean done = false;
        try {
            android.content.SharedPreferences prefs =
                    activity.getSharedPreferences("slothworks", android.content.Context.MODE_PRIVATE);
            if (!prefs.getBoolean("screenGuardCleared", false)) {
                Object settings = settingsObject(activity);
                if (settings != null) {
                    java.lang.reflect.Field guard = settings.getClass().getDeclaredField("screenGuard");
                    guard.setAccessible(true);
                    guard.setBoolean(settings, false);
                    call(activity, "saveSettings", new Class[]{}, new Object[]{});
                    done = true;
                    if (done) {
                        prefs.edit().putBoolean("screenGuardCleared", true).apply();
                    }
                }
            }
        } catch (Throwable t) {
            SlothLog.note("could not clear the screen guard: " + t.getClass().getSimpleName());
        }
        applyScreenGuard(activity);
        return done;
    }

    /**
     * The window follows the Block screenshots setting: secure when it is on, clear when off.
     *
     * <p>This used to clear the flag at every launch, after the one-time default above, so
     * turning the setting back on did nothing. A setting that cannot be read leaves the window
     * as the app set it.</p>
     */
    static void applyScreenGuard(Activity activity) {
        if (activity == null || settingsObject(activity) == null) {
            return;
        }
        boolean on = SlothPrefs.flag(activity, "screenGuard", false);
        try {
            if (on) {
                activity.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            } else {
                activity.getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            }
        } catch (Throwable t) {
            SlothLog.note("could not apply the screen guard: " + t.getClass().getSimpleName());
        }
    }

    /** The app's settings model, found by type - its field name is the app's business. */
    static Object settingsModel(Activity activity) {
        return settingsObject(activity);
    }

    /** Ask the app to store whatever we changed. */
    static boolean saveSettings(Activity activity) {
        try {
            call(activity, "saveSettings", new Class[]{}, new Object[]{});
            return true;
        } catch (Throwable t) {
            SlothLog.note("saveSettings failed: " + t.getClass().getSimpleName());
            return false;
        }
    }

    private static Object settingsObject(Activity activity) {
        Class<?> type = activity.getClass();
        while (type != null) {
            for (java.lang.reflect.Field f : type.getDeclaredFields()) {
                if (f.getType().getName().equals("com.sloth.browser.engine.SlothSettings")) {
                    try {
                        f.setAccessible(true);
                        return f.get(activity);
                    } catch (Throwable ignored) {
                        SlothLog.swallow("SlothShell.settingsObject", ignored);
                        return null;
                    }
                }
            }
            type = type.getSuperclass();
        }
        return null;
    }

    /** The room the panel should have: everything below the bar and above the system bar. */
    private static int panelHeight(Activity activity) {
        int screen = activity.getResources().getDisplayMetrics().heightPixels;
        return Math.max(dp(activity, 240), screen - statusBarHeight(activity) - navInset(activity));
    }
/**
     * Register with the activity's back dispatcher, once per window.
     *
     * <p>Asked for by reflection because the shell is compiled against the platform only;
     * the app's own androidx classes are what actually answer at runtime.</p>
     */
    static void installBack(final Activity activity) {
        if (backInstalled.containsKey(activity)) {
            return;
        }
        backInstalled.put(activity, Boolean.TRUE);
        try {
            java.lang.reflect.Method getter = null;
            for (Class<?> type = activity.getClass(); type != null; type = type.getSuperclass()) {
                try {
                    getter = type.getMethod("getOnBackPressedDispatcher");
                    break;
                } catch (NoSuchMethodException ignored) {
                    // keep walking up
                }
            }
            if (getter == null) {
                SlothLog.warn("no back dispatcher on this activity");
                return;
            }
            Object dispatcher = getter.invoke(activity);
            if (dispatcher == null) {
                return;
            }
            Class<?> callback = Class.forName("androidx.activity.OnBackPressedCallback");
            dispatcher.getClass().getMethod("addCallback", callback)
                    .invoke(dispatcher, new SlothBack(activity));
        } catch (Throwable t) {
            SlothLog.warn("no back dispatcher (" + t.getClass().getSimpleName()
                    + "); wrapping the window callback instead");
            installBackViaWindow(activity);
        }
    }

    /**
     * The fallback: sit in front of the window's own callback and answer the back key.
     *
     * <p>Only used when the activity has no back dispatcher to register with. Everything is
     * forwarded to the original callback, so this can only change what back does, never
     * what the rest of the window does.</p>
     */
    private static void installBackViaWindow(final Activity activity) {
        try {
            final android.view.Window window = activity.getWindow();
            if (window == null) {
                SlothLog.warn("back button left to the browser: no window");
                return;
            }
            final android.view.Window.Callback base = window.getCallback();
            if (base == null || callbackInstalled.containsKey(activity)) {
                SlothLog.warn("back button left to the browser: no callback to wrap");
                return;
            }
            callbackInstalled.put(activity, Boolean.TRUE);
            Object proxy = java.lang.reflect.Proxy.newProxyInstance(
                    SlothShell.class.getClassLoader(),
                    new Class<?>[]{android.view.Window.Callback.class},
                    new java.lang.reflect.InvocationHandler() {
                        @Override
                        public Object invoke(Object self, java.lang.reflect.Method method,
                                             Object[] args) throws Throwable {
                            String name = method.getName();
                            if ("onBackPressed".equals(name) && backOneLayer(activity)) {
                                return null;
                            }
                            if ("dispatchKeyEvent".equals(name) && args != null && args.length == 1
                                    && args[0] instanceof android.view.KeyEvent) {
                                android.view.KeyEvent event = (android.view.KeyEvent) args[0];
                                if (event.getKeyCode() == android.view.KeyEvent.KEYCODE_BACK
                                        && event.getAction() == android.view.KeyEvent.ACTION_UP
                                        && backOneLayer(activity)) {
                                    return Boolean.TRUE;
                                }
                            }
                            try {
                                return method.invoke(base, args);
                            } catch (java.lang.reflect.InvocationTargetException wrapped) {
                                throw wrapped.getCause();
                            }
                        }
                    });
            window.setCallback((android.view.Window.Callback) proxy);
            SlothLog.note("back button wrapped at the window");
        } catch (Throwable t) {
            SlothLog.warn("back button left to the browser: " + t.getClass().getSimpleName());
        }
    }

    /**
     * A layer for the page stack. It is showing while it is this window's, visible, and -
     * for a list that lives in the drawer - while the drawer is open around it.
     */
    private static SlothPages.Layer layer(final String name, final View view,
                                          final boolean inDrawer, final Runnable close) {
        return new SlothPages.Layer() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public boolean showing() {
                return view != null && view.getContext() == owner
                        && view.getParent() != null && view.getVisibility() == View.VISIBLE
                        && (!inDrawer || (drawer != null && drawer.getLayoutParams() != null
                        && drawer.getLayoutParams().height > 0));
            }

            @Override
            public void close() {
                close.run();
            }
        };
    }

    private static SlothPages.Layer widgetLayer() {
        return layer("the widget list", widgetSheet, true, new Runnable() {
            @Override
            public void run() {
                if (widgetSheet != null) {
                    widgetSheet.setVisibility(View.GONE);
                }
                hideCovered();
            }
        });
    }

    /**
     * Close one thing of ours, in the order a person would expect: the page on top, then
     * the drawer. False means nothing of ours is open.
     */
    static boolean backOneLayer(Activity activity) {
        // a page left over from a window that is gone is not this window's layer
        if (diagPage != null && diagPage.getContext() != activity) {
            diagPage = null;
        }
        if (settingsPage != null && settingsPage.getContext() != activity) {
            settingsPage = null;
        }
        // the most recent layer first: the order they were opened in, not a fixed one
        if (SlothPages.closeTop()) {
            return true;
        }
        // a layer shown without going through its opener still closes, in the old order
        if (diagPage != null && diagPage.getVisibility() == View.VISIBLE) {
            diagPage.setVisibility(View.GONE);
            syncBrowsingChrome();
            SlothLog.note("back closed diagnostics");
            return true;
        }
        if (findBar != null && findBar.getContext() == activity
                && findBar.getVisibility() == View.VISIBLE) {
            closeFind(activity);
            return true;
        }
        if (libraryPage != null && libraryPage.getContext() == activity
                && libraryPage.getVisibility() == View.VISIBLE) {
            libraryPage.setVisibility(View.GONE);
            syncBrowsingChrome();
            SlothLog.note("back closed the library");
            return true;
        }
        if (settingsPage != null && settingsPage.getVisibility() == View.VISIBLE) {
            settingsPage.setVisibility(View.GONE);
            syncBrowsingChrome();
            SlothLog.note("back closed settings");
            checkLayers("back closed settings");
            return true;
        }
        if (paletteSheet != null && paletteSheet.getVisibility() == View.VISIBLE) {
            paletteSheet.setVisibility(View.GONE);
            return true;
        }
        if (widgetSheet != null && widgetSheet.getVisibility() == View.VISIBLE) {
            widgetSheet.setVisibility(View.GONE);
            return true;
        }
        if (settingsOpen) {
            // the browser's own panel is up, lent by us; back must put the page back.
            // (This block was written twice; the second copy could never run.)
            releasePanel(activity);
            SlothLog.note("back closed the browser's panel");
            return true;
        }
        if (drawer != null && drawer.getLayoutParams().height > 0) {
            animateTo(activity, 0);
            SlothLog.note("back closed the drawer");
            return true;
        }
        return false;
    }

    /** The widget chooser's state, for the harness. */
    static String sheetStateForTest() {
        return widgetSheet == null ? "null"
                : (widgetSheet.getVisibility() == View.VISIBLE ? "visible" : "gone")
                + " attached=" + (widgetSheet.getParent() != null)
                + " h=" + (widgetSheet.getParent() instanceof View
                ? ((View) widgetSheet.getParent()).getHeight() : -1);
    }

    /** The dashboard, for the harness. */
    static SlothBoard boardForTest() {
        return board;
    }

    /** The refresh the 800ms tick runs, for the harness. */
    static void refreshForTest(Activity activity) {
        refresh(activity);
    }

    /** The page's bottom padding as the shell set it, for the harness. */
    static int pagePadBottomForTest() {
        return appRootPadBottom;
    }

    /** The status bar's height as the shell measured it, for the harness. */
    static int statusForTest() {
        return statusInset;
    }

    /** The last drag as a line of numbers, for the harness and for me. */
    static String dragTraceForTest() {
        return sheet == null ? "no sheet" : sheet.trace(dragSource);
    }

    /** How many times the page root has been re-laid-out, for the harness. */
    static int pageRelayoutsForTest() {
        return pageRelayouts;
    }

    /** Counts ticks so the sweeping work runs every few seconds, not on every beat. */
    private static int sweepTicks;
    /** The last leftover reported, so a box that keeps returning is named once per kind. */
    private static String leftoverReported = "";

    /**
     * Close what the app left open: its panel, its chrome, and the box around either.
     *
     * <p>The app opens its own panel for Bookmarks, History and Downloads, and draws
     * nothing into it now that those screens are ours. Collapsing the panel alone leaves
     * the card that held it - a bordered, rounded, completely empty box over the page,
     * which is exactly what "the bar is still there" looks like in a screenshot.</p>
     */
    static void sweepAppLeftovers(Activity activity) {
        boolean swept = false;
        if (!settingsOpen) {
            View panel = resolve(activity, "panel");
            if (panel != null && panel.getVisibility() == View.VISIBLE) {
                releasePanel(activity);
                forgetLeftover(activity, "panel");
                swept = true;
            }
            for (String name : CHROME) {
                View chrome = resolve(activity, name);
                if (chrome != null && chrome.getVisibility() != View.GONE) {
                    collapseView(chrome);
                    collapseLonelyAncestors(chrome);
                    forgetLeftover(activity, name);
                    swept = true;
                }
            }
        }
        if (swept) {
            checkLayers("swept the app's leftovers");
        }
    }

    private static void forgetLeftover(Activity activity, String what) {
        if (!what.equals(leftoverReported)) {
            leftoverReported = what;
            SlothLog.warn("closed the app's " + what + " again");
        }
    }

    /**
     * Collapse the wrappers that exist only to hold something we just collapsed.
     *
     * <p>Stops at the first ancestor that holds anything else, and never climbs past the
     * activity's content or the shell's own root, so this cannot take a page or the bar
     * with it.</p>
     */
    static void collapseLonelyAncestors(View view) {
        android.view.ViewParent parent = view == null ? null : view.getParent();
        for (int level = 0; level < 4 && parent instanceof View; level++) {
            View up = (View) parent;
            if (up == surfaceView || up == overlay || up instanceof android.widget.FrameLayout
                    && "shell-root".equals(String.valueOf(up.getTag()))) {
                return;
            }
            if (!(up instanceof ViewGroup)) {
                return;
            }
            ViewGroup group = (ViewGroup) up;
            if (group.getChildCount() != 1) {
                return;
            }
            if (up.getId() == android.R.id.content) {
                return;
            }
            collapseView(up);
            parent = up.getParent();
        }
    }

    /** Read-only view of the loan flag, for the harness. */
    static boolean settingsOpenForTest() {
        return settingsOpen;
    }

    /** Bring the diagnostics report up, rebuilt so it describes this moment, not an old one. */
    static void openDiagPage(final Activity activity) {
        if (settingsOpen) {
            releasePanel(activity);
        }
        closeDrawerFor(activity);
        View page = diagPage;
        ViewGroup content = (ViewGroup) activity.findViewById(android.R.id.content);
        View found = findTagged(content, "diag-page");
        if (found != null) {
            page = found;
            diagPage = found;
        }
        if (page == null) {
            SlothLog.error("no diagnostics page in this window");
            return;
        }
        // rebuilt on open: the report is a snapshot, and an old snapshot is a lie
        View fresh = SlothDiag.page(activity);
        if (page.getParent() instanceof ViewGroup) {
            ViewGroup parent = (ViewGroup) page.getParent();
            int index = parent.indexOfChild(page);
            parent.removeViewAt(index);
            parent.addView(fresh, index, page.getLayoutParams());
        }
        diagPage = fresh;
        fresh.bringToFront();
        fresh.setVisibility(View.VISIBLE);
        syncBrowsingChrome();
        SlothPages.opened(layer("diagnostics", fresh, false, new Runnable() {
            @Override
            public void run() {
                if (diagPage != null) {
                    diagPage.setVisibility(View.GONE);
                }
                syncBrowsingChrome();
            }
        }));
        SlothCover.probe(activity, "diagnostics opened");
    }

    /** The shell's own state, one line each: what the report says about the frame. */
    /**
     * The shell's health against its budgets, one line each: what it costs the phone to run,
     * and what it set aside. The test harness cannot feel a phone; these are how a phone says
     * how it is doing.
     */
    static String health() {
        StringBuilder out = new StringBuilder("health:\n");
        out.append(budget("shell build", lastBuildMs, 50f, "ms"));
        out.append(budget("slowest tick", maxTickMs, 2f, "ms"));
        int frames = SlothSheet.settleFrames;
        float late = frames == 0 ? 0f : 100f * SlothSheet.slowFrames / frames;
        out.append(budget("late settle frames", late, 5f, "% of " + frames));
        out.append("  page relayouts: ").append(pageRelayouts).append('\n');
        out.append("  caught by the backstop: ").append(backstopCatches).append('\n');
        out.append("  errors set aside: ").append(SlothLog.swallowedTotal()).append('\n');
        out.append(SlothLog.swallowedTop(5));
        return out.toString();
    }

    private static String budget(String name, float value, float limit, String unit) {
        if (value < 0) {
            return "  " + name + ": not measured yet\n";
        }
        return "  " + name + ": " + String.format(java.util.Locale.US, "%.1f", value) + unit
                + (value <= limit ? "  ok" : "  OVER " + limit + unit.split(" ")[0]) + '\n';
    }

    static String diagLines(Activity activity) {
        StringBuilder out = new StringBuilder();
        try {
            out.append("window: ").append(screenWidth(activity)).append("x")
                    .append(activity.getResources().getDisplayMetrics().heightPixels)
                    .append(" status=").append(statusInset)
                    .append(" nav=").append(navInset(activity)).append('\n');
            out.append("window mode: ").append(edgeFellBack ? "fitted (edge-to-edge reverted)"
                    : edgeToEdge ? "under the bars" : "fitted").append('\n');
            out.append("bar: ").append(barWrapView == null ? -1 : barWrapView.getHeight())
                    .append("px  surface: ").append(surfaceView == null ? -1
                            : surfaceView.getLayoutParams().height)
                    .append("px  drawer: ").append(drawer == null ? -1
                            : drawer.getLayoutParams().height).append("px\n");
            out.append("seats: peek=").append(peekPx).append(" expanded=").append(expandedPx)
                    .append(" full=").append(fullHeight(activity)).append('\n');
            out.append("state: peekShowing=").append(peekShowing)
                    .append(" settingsPage=").append(settingsOpen)
                    .append(" dockH=").append(dockH).append(" mainH=").append(mainH).append('\n');
            // what the last drag cost. A drag that writes the sheet sixty times and
            // re-lays-out the page sixty times is smooth only if the phone can afford it,
            // and this is the number that says which
            // the events keep the bar current; the tick only checks. Every change it still
            // finds is one the events missed, and this is the number that says how many
            out.append(health());
            out.append("layers: ").append(SlothPages.describe()).append('\n');
            out.append("sync: ").append(syncsForTest).append(" syncs, ").append(backstopCatches)
                    .append(" changes caught by the backstop tick\n");
            out.append("drag: ").append(dragWrites).append(" sheet writes, ")
                    .append(pageRelayouts).append(" page relayouts, since the app started\n");
            out.append("last drag: ").append(sheet == null ? "none yet" : sheet.describe())
                    .append('\n');
            View url = resolve(activity, "urlBar");
            out.append("url: ").append(url instanceof TextView
                    ? SlothLog.scrub(String.valueOf(((TextView) url).getText())) : "(no omnibox)")
                    .append('\n');
            out.append("tabs: ").append(tabCount(activity)).append('\n');
        } catch (Throwable t) {
            SlothLog.swallow("SlothShell.diagLines", t);
            out.append("shell state failed: ").append(t.getClass().getSimpleName()).append('\n');
        }
        return out.toString();
    }

    /** Bring the shell's own settings page to the front, over the browser. */
    static void openSettingsPage(Activity activity) {
        if (settingsOpen) {
            // our page is about to cover the browser; its loaned panel goes away with it
            releasePanel(activity);
        }
        closeDrawerFor(activity);
        // ask this activity's window for its page rather than trusting a static that may
        // belong to a window that is gone - the page is in the tree it was built into
        View page = settingsPage;
        ViewGroup content = (ViewGroup) activity.findViewById(android.R.id.content);
        View found = findTagged(content, "settings-page");
        if (found != null) {
            page = found;
            settingsPage = found;
        }
        if (page == null) {
            SlothLog.note("no settings page in this window");
            return;
        }
        page.bringToFront();
        page.setVisibility(View.VISIBLE);
        syncBrowsingChrome();
        SlothPages.opened(layer("settings", page, false, new Runnable() {
            @Override
            public void run() {
                if (settingsPage != null) {
                    settingsPage.setVisibility(View.GONE);
                }
                syncBrowsingChrome();
                checkLayers("back closed settings");
            }
        }));
        checkLayers("opened settings");
    }

    /** Open find in page, over the top of the page and under the bar. */
    static void openFind(Activity activity) {
        if (findBar == null || findBar.getContext() != activity) {
            SlothLog.note("no find bar in this window");
            return;
        }
        closeDrawerFor(activity);
        // find searches the page: a page of ours covering it would hide every match
        for (View cover : new View[]{settingsPage, libraryPage, diagPage, homePage}) {
            if (cover != null && cover.getVisibility() == View.VISIBLE) {
                cover.setVisibility(View.GONE);
            }
        }
        placeFind();
        findBar.bringToFront();
        findBar.setVisibility(View.VISIBLE);
        setToolbarHidden(activity, false);
        syncBrowsingChrome();
        SlothPages.opened(layer("find", findBar, false, new Runnable() {
            @Override
            public void run() {
                closeFind(activity);
            }
        }));
        View field = findBar.findFocus() == null ? null : findBar.findFocus();
        View input = field;
        if (input == null) {
            input = ((ViewGroup) findBar).getChildAt(0) instanceof ViewGroup
                    ? ((ViewGroup) ((ViewGroup) findBar).getChildAt(0)).getChildAt(0) : null;
        }
        if (input != null) {
            input.requestFocus();
            Object ime = activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (ime instanceof InputMethodManager) {
                ((InputMethodManager) ime).showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
            }
        }
        SlothLog.note("find opened");
    }

    /** Find sits directly under the bar, whose bottom edge includes the status bar. */
    private static void placeFind() {
        if (findBar != null && surfaceBarPx > 0
                && findBar.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) findBar.getLayoutParams();
            int under = owner != null ? topChromePx(owner) : statusInset + 50;
            if (lp.topMargin != under) {
                lp.topMargin = under;
                findBar.setLayoutParams(lp);
            }
        }
    }

    /** Close find and take the highlights with it. */
    static void closeFind(Activity activity) {
        if (findBar != null && findBar.getContext() == activity) {
            findBar.setVisibility(View.GONE);
            if (surfaceView != null) {
                surfaceView.animate().cancel();
                surfaceView.setTranslationY(0f);
            }
            toolbarHidden = false;
            syncEngineChrome(activity);
            syncBrowsingChrome();
            SlothFind.clear(activity);
            Object ime = activity.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (ime instanceof InputMethodManager && activity.getCurrentFocus() != null) {
                ((InputMethodManager) ime).hideSoftInputFromWindow(
                        activity.getCurrentFocus().getWindowToken(), 0);
            }
            SlothLog.note("find closed");
        }
    }

    /** The address the browser is showing, for the library's save action. */
    static String currentUrl(Activity activity) {
        String url = pageAddress(activity);
        return url.length() > 0 ? url : null;
    }

    /**
     * While the app's welcome screen is up, the shell stays out of its way: the panel is
     * hidden and the drawer stays shut. Returns true when the caller should not open it.
     */
    static boolean blockForFirstRun(Activity activity) {
        boolean showing = firstRunShowing(activity);
        if (showing) {
            if (surfaceView != null && surfaceView.getVisibility() != View.GONE) {
                surfaceView.setVisibility(View.GONE);
                SlothLog.note("stepped aside for first run");
            }
            if (identityBar != null && identityBar.view().getVisibility() != View.GONE) {
                identityBar.view().setVisibility(View.GONE);
            }
        } else {
            syncBrowsingChrome();
        }
        if (showing && drawer != null && drawer.getLayoutParams().height > 0) {
            setDrawerHeight(activity, 0);
        }
        return showing;
    }

    /** Set once the app's onboardingDone flag is true, so the tick stops walking the tree. */
    private static boolean onboardingFinished;

    /** How many times the tree was walked for the welcome screen. The harness reads it. */
    static int firstRunScansForTest;

    /**
     * The app's welcome screen, answered by {@link SlothFirstRun}. Once the app's own
     * {@code onboardingDone} flag is set the answer is no, and the tree is not walked again.
     */
    static boolean firstRunShowing(Activity activity) {
        if (activity == null || onboardingFinished) {
            return false;
        }
        if (onboardingDone(activity)) {
            onboardingFinished = true;
            return false;
        }
        firstRunScansForTest++;
        return SlothFirstRun.showing(activity.findViewById(android.R.id.content));
    }

    /** The app's settings flag. A missing one means the screen has to be looked at. */
    private static boolean onboardingDone(Activity activity) {
        Object settings = settingsObject(activity);
        if (settings == null) {
            return false;
        }
        try {
            Object value = call(settings, "getOnboardingDone", new Class<?>[0], new Object[0]);
            return value instanceof Boolean && (Boolean) value;
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothShell.onboardingDone", ignored);
            try {
                java.lang.reflect.Field field = settings.getClass().getDeclaredField("onboardingDone");
                field.setAccessible(true);
                return field.getBoolean(settings);
            } catch (Throwable missing) {
                SlothLog.swallow("SlothShell.onboardingDone", missing);
                return false;
            }
        }
    }

    /* ---------------------------------------------------------------------- sync */

    /** A sync is waiting for the next turn of the loop. */
    private static boolean syncPosted;
    /** What the bar and drawer showed after the last sync, as one comparable line. */
    private static String synced = "";
    /** How long the last shell build took, and the last and slowest tick. For Health. */
    static float lastBuildMs = -1;
    static float lastTickMs = -1;
    static float maxTickMs;

    /** Changes the events missed and the tick found. Diagnostics shows it. */
    static int backstopCatches;
    /** Syncs run, for the harness. */
    static int syncsForTest;

    /**
     * Something the bar or drawer shows may have changed: bring them up to date on the next
     * turn of the loop. Any number of requests before then cost one sync.
     */
    static void requestSync() {
        if (syncPosted || owner == null) {
            return;
        }
        syncPosted = true;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                syncPosted = false;
                Activity activity = owner;
                if (activity != null && !activity.isFinishing()) {
                    sync(activity);
                }
            }
        });
    }

    /** After an action the app answers on its own time: look now, and again shortly after. */
    static void requestSyncAfterAction() {
        requestSync();
        MAIN.postDelayed(new Runnable() {
            @Override
            public void run() {
                requestSync();
            }
        }, 160);
    }

    /** Everything the bar and drawer show about the page and the tabs, in one place. */
    static void sync(Activity activity) {
        try {
            syncsForTest++;
            syncAddress(activity);
            syncHistory(activity);
            int count = tabCount(activity);
            if (topBar != null) {
                topBar.setTabCount(count);
            }
            if (identityBar != null) {
                identityBar.show(pageAddress(activity), currentTitle(activity));
            }
            syncHome(activity);
            if (board != null) {
                board.onTabCount(count);
                // the drawer's address line is the same fact as the bar's
                board.onSite(topBar == null ? pageAddress(activity) : topBar.pageAddress());
            }
            if (peekShowing && strip != null) {
                strip.fill(resolveStrip(activity));
            }
            synced = signature(activity);
        } catch (Throwable t) {
            SlothLog.warn("sync failed: " + t.getClass().getSimpleName());
        }
    }

    /** One line of what sync() shows, cheap enough for every tick. */
    private static String signature(Activity activity) {
        View back = resolve(activity, "btnBack");
        View forward = resolve(activity, "btnFwd");
        return pageAddress(activity) + '|' + tabCount(activity)
                + '|' + (back != null && back.isEnabled()) + (forward != null && forward.isEnabled())
                + '|' + System.identityHashCode(SlothLoad.showing());
    }

    /** The app's own address fields being watched, so a change there syncs at once. */
    private static final java.util.WeakHashMap<View, Boolean> watchedAddress =
            new java.util.WeakHashMap<>();

    /** Watch the app's address field: the app writes the page's address there first. */
    private static void watchAppAddress(Activity activity) {
        View real = resolve(activity, "urlBar");
        if (!(real instanceof EditText) || watchedAddress.containsKey(real)) {
            return;
        }
        watchedAddress.put(real, Boolean.TRUE);
        ((EditText) real).addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                requestSync();
            }
        });
    }

    /** Put the page's address on the bar: the host at rest, the whole URL to edit. */
    static void syncAddress(Activity activity) {
        if (activity != null) {
            String address = pageAddress(activity);
            if (topBar != null) {
                topBar.showAddress(address);
            }
            if (identityBar != null) {
                identityBar.show(address, currentTitle(activity));
            }
        }
    }

    /**
     * The page's address, as whole as it can be had.
     *
     * <p>The app's own field holds the host alone once a page is showing, so a tap there could
     * only ever reveal the host, and a bookmark saved from it lost the path. The engine reported
     * the whole URL when the page started, scheme and all. That URL is used when it is for the
     * host the app is showing; otherwise - a redirect underway, a page the engine has not
     * reported - the app's text stands, so the bar never shows a stale address.</p>
     */
    static String pageAddress(Activity activity) {
        View real = resolve(activity, "urlBar");
        String shown = "";
        if (real instanceof EditText && ((EditText) real).getText() != null) {
            shown = ((EditText) real).getText().toString().trim();
        }
        return addressFor(shown, SlothLoad.pageUrl(SlothLoad.showing()));
    }

    /** The app's text, or the engine's whole URL when both name the same host. */
    static String addressFor(String shown, String engine) {
        String app = shown == null ? "" : shown.trim();
        String whole = engine == null ? "" : engine.trim();
        if (app.isEmpty() || whole.isEmpty() || app.contains("://")) {
            // the app's field already names a whole address: it is the newer of the two
            return app;
        }
        String lower = whole.toLowerCase(java.util.Locale.UK);
        if (!(lower.startsWith("http://") || lower.startsWith("https://"))) {
            return app;
        }
        String appHost = SlothTopBar.display(app.contains("://") ? app : "https://" + app);
        String pageHost = SlothTopBar.display(whole);
        return appHost.equalsIgnoreCase(pageHost) ? whole : app;
    }

    /** The title of the page on screen, if the app keeps one we can read. */
    static String currentTitle(Activity activity) {
        for (String name : new String[]{"pageTitle", "titleText", "tabTitle"}) {
            View view = resolve(activity, name);
            if (view instanceof TextView) {
                CharSequence text = ((TextView) view).getText();
                if (text != null && text.toString().trim().length() > 0) {
                    return text.toString().trim();
                }
            }
        }
        return null;
    }

    /**
     * Put the typed address into the app's own omnibox before navigating.
     *
     * <p>Returns the app's field when it can be found, so the browser's routine reads the
     * same text the app's widget shows. Falls back to the mirror when there is no real
     * omnibox to write to.</p>
     */
    static EditText syncOmnibox(Activity activity, EditText typed) {
        CharSequence text = typed.getText();
        View real = resolve(activity, "urlBar");
        if (!(real instanceof EditText) || real == typed) {
            return typed;
        }
        EditText app = (EditText) real;
        if (text != null && !text.toString().contentEquals(app.getText() == null ? "" : app.getText())) {
            app.setText(text);
            app.setSelection(app.getText().length());
        }
        return app;
    }

    /**
     * Put the settings page away without rebuilding or closing the drawer.
     *
     * <p>The page is a full-screen layer on the overlay: left visible it covers whatever
     * loads underneath and eats the taps meant for it. Anything that navigates has to
     * clear it first.</p>
     */
    static void hideSettingsPage(Activity activity) {
        View page = settingsPage;
        View found = findTagged((ViewGroup) activity.findViewById(android.R.id.content), "settings-page");
        if (found != null) {
            page = found;
        }
        if (page != null && page.getVisibility() == View.VISIBLE) {
            page.setVisibility(View.GONE);
        }
        syncBrowsingChrome();
    }

    /** The first view under this root carrying a tag. */
    static View findTagged(View root, String tag) {
        if (root == null) {
            return null;
        }
        if (tag.equals(root.getTag())) {
            return root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                View found = findTagged(g.getChildAt(i), tag);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    /** The last pixels captured from the page on screen, for the current tab's card. */
    private static android.graphics.Bitmap pageShot;
    private static int pageShotGen;

    /** Show the dashboard: the menu that used to be the app's drawer is this now. */
    static android.graphics.Bitmap capturePage(Activity activity) {
        requestPageShot(activity);
        return pageShot;
    }

    /** Ask the engine for the page on screen. Gecko answers later; a Bitmap answers now. */
    static void requestPageShot(final Activity activity) {
        try {
            final View page = SlothCover.page(activity);
            if (page == null) {
                return;
            }
            Object result;
            try {
                result = call(page, "capturePixels", new Class<?>[0], new Object[0]);
            } catch (NoSuchMethodException missing) {
                result = null;
            }
            if (result instanceof android.graphics.Bitmap) {
                pageShot = (android.graphics.Bitmap) result;
                refreshTrayShot(activity);
                return;
            }
            if (result != null) {
                final int gen = ++pageShotGen;
                try {
                    SlothResult.listen(result, new SlothResult.Value() {
                        @Override
                        public void onValue(Object found) {
                            if (found instanceof android.graphics.Bitmap && gen == pageShotGen) {
                                pageShot = (android.graphics.Bitmap) found;
                                MAIN.post(new Runnable() {
                                    @Override
                                    public void run() {
                                        refreshTrayShot(activity);
                                    }
                                });
                            }
                        }
                    });
                    return;
                } catch (Throwable ignored) {
                    SlothLog.swallow("SlothShell.capturePage", ignored);
                }
            }
            android.graphics.Bitmap drawn = drawPage(page);
            if (drawn != null) {
                pageShot = drawn;
            }
        } catch (Throwable t) {
            SlothLog.swallow("SlothShell.capturePage", t);
        }
    }

    private static android.graphics.Bitmap drawPage(View page) {
        int width = page.getWidth();
        int height = page.getHeight();
        if (width <= 0 || height <= 0) {
            return null;
        }
        android.graphics.Bitmap shot = android.graphics.Bitmap.createBitmap(
                width, height, android.graphics.Bitmap.Config.ARGB_8888);
        page.draw(new android.graphics.Canvas(shot));
        return shot;
    }

    private static void refreshTrayShot(Activity activity) {
        if (tabsTray != null && tabsTray.getVisibility() == View.VISIBLE && activity != null) {
            SlothTabsTray.fill(activity, tabsTray, trayHost(activity));
        }
    }

    static boolean isPrivateTab(Activity activity, View chip) {
        if (chip != null) {
            Object tag = chip.getTag();
            if (mentionsPrivate(tag == null ? null : String.valueOf(tag))
                    || mentionsPrivate(chip.getContentDescription() == null
                    ? null : chip.getContentDescription().toString())) {
                return true;
            }
            try {
                Object flag = call(chip, "isPrivate", new Class<?>[0], new Object[0]);
                if (Boolean.TRUE.equals(flag)) {
                    return true;
                }
            } catch (Throwable ignored) {
                SlothLog.swallow("SlothShell.isPrivateTab", ignored);
            }
            // The activity and the session on screen describe the current tab only.
            // A private page must not drag every other tab onto the Private switch.
            if (!chip.isSelected()) {
                return false;
            }
        }
        try {
            Object mode = call(activity, "isPrivate", new Class<?>[0], new Object[0]);
            if (Boolean.TRUE.equals(mode)) {
                return true;
            }
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothShell.isPrivateTab", ignored);
        }
        try {
            Object session = SlothFind.session(activity);
            Object settings = session == null ? null
                    : call(session, "getSettings", new Class<?>[0], new Object[0]);
            Object flag = settings == null ? null
                    : call(settings, "getUsePrivateMode", new Class<?>[0], new Object[0]);
            if (Boolean.TRUE.equals(flag)) {
                return true;
            }
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothShell.isPrivateTab", ignored);
        }
        return false;
    }

    private static boolean mentionsPrivate(String text) {
        return text != null && text.toLowerCase(java.util.Locale.UK).contains("private");
    }

    static void switchToTab(Activity activity, String indexText) {
        try {
            int index = Integer.parseInt(indexText);
            ViewGroup strip = resolveStrip(activity);
            if (strip != null && index >= 0 && index < strip.getChildCount()) {
                strip.getChildAt(index).performClick();
                requestSyncAfterAction();
            }
        } catch (NumberFormatException ignored) {
            SlothLog.swallow("SlothShell.switchToTab", ignored);
        }
    }

    static void openSearchPage(final Activity activity) {
        showLayer(activity, searchPage, "search", new Runnable() {
            @Override
            public void run() {
                if (searchPage != null) {
                    searchPage.setVisibility(View.GONE);
                }
                syncBrowsingChrome();
            }
        });
        String current = topBar == null ? pageAddress(activity) : topBar.address();
        SlothSearch.open(searchPage, current);
        syncBrowsingChrome();
    }

    static void openTabsTray(final Activity activity) {
        showLayer(activity, tabsTray, "tabs", new Runnable() {
            @Override
            public void run() {
                if (tabsTray != null) {
                    tabsTray.setVisibility(View.GONE);
                }
                syncBrowsingChrome();
            }
        });
        if (tabsTray != null) {
            ViewGroup strip = resolveStrip(activity);
            boolean priv = false;
            if (strip != null) {
                for (int i = 0; i < strip.getChildCount(); i++) {
                    View chip = strip.getChildAt(i);
                    if (chip.isSelected() && isPrivateTab(activity, chip)) {
                        priv = true;
                    }
                }
            }
            requestPageShot(activity);
            SlothTabsTray.showPage(priv);
            SlothTabsTray.fill(activity, tabsTray, trayHost(activity));
        }
        syncBrowsingChrome();
    }

    static void openMenu(final Activity activity) {
        if (menuPage != null && menuPage.getParent() instanceof ViewGroup) {
            ((ViewGroup) menuPage.getParent()).removeView(menuPage);
            menuPage = SlothMenu.build(activity, menuHost(activity));
            ((ViewGroup) overlay).addView(menuPage, match());
        }
        showLayer(activity, menuPage, "menu", new Runnable() {
            @Override
            public void run() {
                if (menuPage != null) {
                    menuPage.setVisibility(View.GONE);
                }
            }
        });
    }

    static void openAbout(final Activity activity) {
        showLayer(activity, aboutPage, "about", new Runnable() {
            @Override
            public void run() {
                if (aboutPage != null) {
                    aboutPage.setVisibility(View.GONE);
                }
                syncBrowsingChrome();
            }
        });
        syncBrowsingChrome();
    }

    private static void showLayer(Activity activity, View page, String name, final Runnable close) {
        if (page == null || blockForFirstRun(activity)) {
            return;
        }
        closeDrawerFor(activity);
        for (View cover : new View[]{settingsPage, libraryPage, diagPage, searchPage,
                tabsTray, menuPage, aboutPage}) {
            if (cover != null && cover != page && cover.getVisibility() == View.VISIBLE) {
                cover.setVisibility(View.GONE);
            }
        }
        page.bringToFront();
        page.setVisibility(View.VISIBLE);
        SlothPages.opened(layer(name, page, false, close));
    }

    private static void syncHome(final Activity activity) {
        if (homePage == null) {
            return;
        }
        String address = pageAddress(activity);
        boolean home = address.length() == 0 || "about:blank".equals(address)
                || "about:home".equals(address);
        boolean covered = visible(settingsPage) || visible(libraryPage) || visible(diagPage)
                || visible(searchPage) || visible(tabsTray) || visible(aboutPage) || visible(menuPage)
                || visible(findBar);
        if (home && !covered) {
            SlothHome.fill(activity, homePage, new SlothHome.Host() {
                @Override
                public void open(String url) {
                    gotoUrl(activity, url);
                }
            });
            homePage.setVisibility(View.VISIBLE);
            homePage.bringToFront();
            if (surfaceView != null) {
                surfaceView.bringToFront();
            }
        } else if (homePage.getVisibility() == View.VISIBLE) {
            homePage.setVisibility(View.GONE);
        }
    }

    private static SlothSearch.Host searchHost(final Activity activity) {
        return new SlothSearch.Host() {
            @Override
            public void go(String text) {
                if (searchPage != null) {
                    searchPage.setVisibility(View.GONE);
                }
                syncBrowsingChrome();
                if (text != null && text.startsWith("tab:")) {
                    switchToTab(activity, text.substring(4));
                    return;
                }
                gotoUrl(activity, text);
            }

            @Override
            public void close() {
                SlothPages.closeTop();
            }

            @Override
            public String current() {
                return pageAddress(activity);
            }

            @Override
            public String engine() {
                try {
                    Object name = call(activity, "searchName", new Class<?>[0], new Object[0]);
                    if (name != null && String.valueOf(name).trim().length() > 0) {
                        return String.valueOf(name).trim();
                    }
                } catch (Throwable ignored) {
                    SlothLog.swallow("SlothShell.engine", ignored);
                }
                return "the search engine";
            }

            public java.util.List<String[]> tabs() {
                java.util.ArrayList<String[]> out = new java.util.ArrayList<>();
                ViewGroup strip = resolveStrip(activity);
                if (strip == null) {
                    return out;
                }
                for (int i = 0; i < strip.getChildCount(); i++) {
                    View chip = strip.getChildAt(i);
                    out.add(new String[]{SlothTabsTray.titleOf(chip), "tab:" + i});
                }
                return out;
            }
        };
    }

    private static SlothTabsTray.Host trayHost(final Activity activity) {
        return new SlothTabsTray.Host() {
            @Override
            public ViewGroup strip() {
                return resolveStrip(activity);
            }

            @Override
            public void pick(View chip) {
                chip.performClick();
                requestSyncAfterAction();
                SlothPages.closeTop();
            }

            @Override
            public void close(View chip) {
                View close = byTagDeep(chip, "close");
                if (close != null) {
                    close.performClick();
                } else {
                    chip.performLongClick();
                }
                requestSyncAfterAction();
                if (tabsTray != null) {
                    SlothTabsTray.fill(activity, tabsTray, trayHost(activity));
                }
            }

            @Override
            public void newTab() {
                tap(activity, "btnPlus");
                requestSyncAfterAction();
                SlothPages.closeTop();
            }

            @Override
            public void closeAll() {
                ViewGroup strip = resolveStrip(activity);
                if (strip != null) {
                    for (int i = strip.getChildCount() - 1; i >= 0; i--) {
                        View chip = strip.getChildAt(i);
                        View close = byTagDeep(chip, "close");
                        if (close != null) {
                            close.performClick();
                        } else {
                            chip.performLongClick();
                        }
                    }
                }
                tap(activity, "btnPlus");
                requestSyncAfterAction();
                if (tabsTray != null) {
                    SlothTabsTray.fill(activity, tabsTray, trayHost(activity));
                }
            }

            @Override
            public void dismiss() {
                SlothPages.closeTop();
            }

            @Override
            public android.graphics.Bitmap thumbnail(View chip) {
                if (chip == null || !chip.isSelected()) {
                    return null;
                }
                if (pageShot == null) {
                    requestPageShot(activity);
                }
                return pageShot;
            }

            @Override
            public boolean privateTab(View chip) {
                return isPrivateTab(activity, chip);
            }
        };
    }

    private static SlothMenu.Host menuHost(final Activity activity) {
        return new SlothMenu.Host() {
            @Override
            public void back() {
                SlothPages.closeTop();
                tap(activity, "btnBack");
            }

            @Override
            public void forward() {
                SlothPages.closeTop();
                tap(activity, "btnFwd");
            }

            @Override
            public void share() {
                String url = currentUrl(activity);
                if (url == null) {
                    return;
                }
                try {
                    android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(android.content.Intent.EXTRA_TEXT, url);
                    activity.startActivity(android.content.Intent.createChooser(send, "Share"));
                } catch (Throwable t) {
                    SlothLog.swallow("SlothShell.share", t);
                }
            }

            @Override
            public void reload() {
                SlothPages.closeTop();
                tap(activity, "btnReload");
            }

            @Override
            public void bookmark() {
                android.widget.Toast.makeText(activity, SlothLibrary.saveCurrent(activity),
                        android.widget.Toast.LENGTH_SHORT).show();
            }

            @Override
            public void find() {
                SlothPages.closeTop();
                openFind(activity);
            }

            @Override
            public void desktop() {
                try {
                    call(activity, "toggleDesktop", new Class<?>[0], new Object[0]);
                } catch (Throwable t) {
                    android.widget.Toast.makeText(activity,
                            "Desktop site is not available in this build",
                            android.widget.Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void history() {
                SlothPages.closeTop();
                openLibrary(activity, "history");
            }

            @Override
            public void bookmarks() {
                SlothPages.closeTop();
                openLibrary(activity, "bookmarks");
            }

            @Override
            public void downloads() {
                SlothPages.closeTop();
                openLibrary(activity, "downloads");
            }

            @Override
            public void settings() {
                SlothPages.closeTop();
                openSettingsPage(activity);
            }

            @Override
            public void about() {
                SlothPages.closeTop();
                openAbout(activity);
            }

            @Override
            public void tools() {
                SlothPages.closeTop();
                openDrawer(activity);
            }

            @Override
            public void close() {
                SlothPages.closeTop();
            }

            @Override
            public boolean toolbarAtBottom() {
                return !barAtTop(activity);
            }
        };
    }

    private static SlothAbout.Host aboutHost(final Activity activity) {
        return new SlothAbout.Host() {
            @Override
            public void close() {
                SlothPages.closeTop();
            }

            @Override
            public void diagnostics() {
                SlothPages.closeTop();
                openDiagPage(activity);
            }

            @Override
            public void note(String message) {
                android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_LONG).show();
            }
        };
    }

    static void openDrawer(Activity activity) {
        if (drawer == null || blockForFirstRun(activity)) {
            return;
        }
        hideSettingsPage(activity);
        if (drawer.getLayoutParams().height <= 0) {
            // the menu is the way to everything, so it opens everything: the top seat
            animateTo(activity, fullSeat(activity));
        }
    }

    static void openPalettePicker(Activity activity) {
        if (settingsPage != null) {
            settingsPage.setVisibility(View.GONE);
        }
        // the list lives in the drawer, and a drawer that is shut has no room for it
        ensureDrawerOpen(activity);
        if (drawer == null || drawer.getLayoutParams().height <= 0) {
            return;
        }
        if (paletteSheet != null) {
            paletteSheet.bringToFront();
            paletteSheet.setVisibility(View.VISIBLE);
            hideCovered();
            SlothPages.opened(layer("the palette list", paletteSheet, true, new Runnable() {
                @Override
                public void run() {
                    if (paletteSheet != null) {
                        paletteSheet.setVisibility(View.GONE);
                    }
                    hideCovered();
                }
            }));
            checkLayers("opened the palette list");
        }
    }

    static void openWidgetChooser(Activity activity) {
        ensureDrawerOpen(activity);
        if (drawer == null || drawer.getLayoutParams().height <= 0) {
            return;
        }
        if (widgetSheet != null) {
            widgetSheet.bringToFront();
            widgetSheet.setVisibility(View.VISIBLE);
            SlothPages.opened(widgetLayer());
            hideCovered();
            checkLayers("opened the widget list");
        }
    }

    /**
     * Keep the app's panel shut.
     *
     * <p>It was lent to the app so its own screens had somewhere to draw. Nothing draws
     * there now that the settings page is ours, and a lent panel is an empty box over the
     * page - visible, bordered, with nothing in it.</p>
     */
    static void releasePanel(Activity activity) {
        boolean wasOpen = settingsOpen;
        settingsOpen = false;
        for (String name : PANEL) {
            View v = resolve(activity, name);
            if (v != null) {
                collapseView(v);
                collapseLonelyAncestors(v);
            }
        }
        if (wasOpen) {
            // the app collapses its page while a panel is up; without this the page stays
            // zero-height and the window is black with an address in it
            closeAppPanel(activity);
        }
    }

    private static boolean stop(Activity activity) {
        // the engine's own stop first; the app's routine is the fallback for a build without one
        if (SlothLoad.stop(activity)) {
            return true;
        }
        try {
            java.lang.reflect.Method m = Class.forName("com.sloth.browser.BarUnion")
                    .getDeclaredMethod("stop", Activity.class);
            m.setAccessible(true);
            m.invoke(null, activity);
            return true;
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothShell.stop", ignored);
            return false;
        }
    }

    /**
     * A sideways flick across the bar moves to the next or previous tab.
     *
     * <p>The bar is the widest, always-present thing in this browser and it already owns the
     * vertical gesture, so it is where a thumb arrives for a tab change. It presses the
     * browser's own tab tile rather than re-implementing a switch, and it stops at the ends
     * instead of wrapping: a flick that lands you on the tab you were trying to leave is
     * worse than one that does nothing.</p>
     */
    /** The engine's progress, drawn on the bar. Reads topBar at call time: a rebuild replaces it. */
    private static final SlothLoad.Listener PROGRESS = new SlothLoad.Listener() {
        @Override
        public void changed(Object session) {
            if (topBar != null) {
                // drawn from the session's own state, so a tab switch shows that tab's load
                SlothLoad.State load = SlothLoad.state(session);
                if (identityBar != null) {
                    identityBar.showLoad(load.loading, load.progress);
                }
                if (topBar != null) {
                    topBar.showLoad(load.loading, load.progress);
                }
                requestSync();
            }
        }
    };

    /** What the bar asks of the browser, answered through the app's own controls. */
    private static SlothTopBar.Host barHost(final Activity activity) {
        return new SlothTopBar.Host() {
            @Override
            public void back() {
                if (!backOneLayer(activity)) {
                    tap(activity, "btnBack");
                }
            }

            @Override
            public void go(EditText field) {
                // DrawerFace.go is the app's own routine: it trims, hides the keyboard and decides
                // between an address and a search. The activity's private go is the fallback.
                if (!navigate(activity, field)) {
                    try {
                        call(activity, "go", new Class<?>[]{String.class},
                                new Object[]{field.getText().toString().trim()});
                    } catch (Throwable t) {
                        SlothLog.warn("nowhere to send the address: " + t.getClass().getSimpleName());
                    }
                }
            }

            @Override
            public void showTabs() {
                if (blockForFirstRun(activity)) {
                    return;
                }
                openTabsTray(activity);
            }

            @Override
            public boolean showSwitcher() {
                try {
                    call(activity, "showSwitcher", new Class<?>[0], new Object[0]);
                    return true;
                } catch (Throwable ignored) {
                    SlothLog.swallow("SlothShell.showSwitcher", ignored);
                    return false;
                }
            }

            @Override
            public void showMenu() {
                if (blockForFirstRun(activity)) {
                    return;
                }
                openMenu(activity);
            }

            @Override
            public void openSearch() {
                if (blockForFirstRun(activity)) {
                    return;
                }
                openSearchPage(activity);
            }

            @Override
            public void switchTab(int direction) {
                SlothShell.switchTab(activity, direction);
            }
        };
    }

    /** What the strip of tabs asks of the browser. */
    private static SlothStrip.Host stripHost(final Activity activity) {
        return new SlothStrip.Host() {
            @Override
            public void close() {
                animateTo(activity, 0);
            }

            @Override
            public void pick(View chip) {
                chip.performClick();
                requestSyncAfterAction();
                animateTo(activity, 0);
            }

            @Override
            public void newTab() {
                tap(activity, "btnPlus");
                requestSyncAfterAction();
                animateTo(activity, 0);
            }

            @Override
            public boolean closeTab(View chip) {
                View close = byTagDeep(chip, "close");
                if (close == null) {
                    SlothLog.warn("this browser offers no close on a tab");
                    return false;
                }
                close.performClick();
                requestSyncAfterAction();
                SlothLog.note("closed a tab from the strip");
                if (strip != null) {
                    strip.fill(resolveStrip(activity));
                }
                return true;
            }
        };
    }

    static boolean swipeTab(Activity activity, boolean forward) {
        ViewGroup chips = resolveStrip(activity);
        if (chips == null || chips.getChildCount() < 2) {
            return false;
        }
        int current = -1;
        for (int i = 0; i < chips.getChildCount(); i++) {
            View chip = chips.getChildAt(i);
            if (chip.isSelected() || chip.isActivated()) {
                current = i;
                break;
            }
        }
        if (current < 0) {
            return false;
        }
        int target = current + (forward ? 1 : -1);
        if (target < 0 || target >= chips.getChildCount()) {
            return false;
        }
        chips.getChildAt(target).performClick();
        SlothLog.note("swiped to tab " + (target + 1) + " of " + chips.getChildCount());
        return true;
    }

    /** Whether the field holds something with a host in it, rather than a search phrase. */
    static boolean looksLikeAddress(String text) {
        if (text == null) {
            return false;
        }
        String value = text.trim();
        if (value.length() == 0 || value.contains(" ")) {
            return false;
        }
        int host = value.indexOf("://") >= 0 ? value.indexOf("://") + 3 : 0;
        String rest = value.substring(host);
        int slash = rest.indexOf('/');
        String name = slash < 0 ? rest : rest.substring(0, slash);
        return name.startsWith("localhost") || (name.contains(".") && !name.startsWith(".")
                && !name.endsWith("."));
    }

    /** The padding that puts the page's top edge at the bar's bottom edge. */
    static int pagePaddingFor(int appRootTop, int surfaceBottom) {
        // the surface already includes the drawer: adding its height again pushed the page
        // a whole drawer further down than the bar
        return Math.max(0, surfaceBottom - appRootTop);
    }

    static void alignPageToBar(Activity activity, int drawerHeight) {
        alignPageToBar(activity, drawerHeight, dragging() || animating());
    }

    /** The shell's own settings, apart from the app's: an app update cannot clear them. */
    static final String SHELL_PREFS = "sloth_shell";

    /** Cached, because alignPageToBar asks on every frame of a drag. */
    private static Boolean overPage;
    private static boolean toolbarHidden;
    private static int lastScrollY;
    /** Last dynamic-toolbar height handed to Gecko, so a layout pass does not reset clipping. */
    private static int engineToolbarMax = -1;
    /** True when the interactive pill sits at the top. Default is the bottom pill. */
    private static Boolean barTop;

    static boolean barAtTop(Activity activity) {
        if (barTop == null) {
            try {
                barTop = activity.getSharedPreferences(SHELL_PREFS, Context.MODE_PRIVATE)
                        .getBoolean("barAtTop", false);
            } catch (Throwable t) {
                SlothLog.swallow("SlothShell.barAtTop", t);
                return false;
            }
        }
        return barTop;
    }

    /** Page scroll from the engine: down hides the toolbar, up brings it back. */
    static void notePageScroll(int y) {
        notePageScroll(null, y);
    }

    /** Ignore a background tab: its scroll must not hide the toolbar on screen. */
    static void notePageScroll(Object session, int y) {
        Activity activity = owner;
        if (activity == null || surfaceView == null) {
            return;
        }
        if (session != null) {
            try {
                Object current = SlothFind.session(activity);
                if (current != null && current != session) {
                    return;
                }
            } catch (Throwable ignored) {
                SlothLog.swallow("SlothShell.notePageScroll", ignored);
            }
        }
        if (visible(findBar)) {
            lastScrollY = y;
            setToolbarHidden(activity, false);
            return;
        }
        int dy = y - lastScrollY;
        lastScrollY = y;
        if (dy > dp(activity, 12)) {
            setToolbarHidden(activity, true);
        } else if (dy < -dp(activity, 8) || y <= dp(activity, 4)) {
            setToolbarHidden(activity, false);
        }
    }

    /** A different tab is on screen: keep its own scroll, and put the toolbar back. */
    static void notePageSession() {
        lastScrollY = 0;
        Activity activity = owner;
        if (activity != null) {
            setToolbarHidden(activity, false);
        }
    }

    static void setToolbarHidden(Activity activity, boolean hidden) {
        if (surfaceView == null || toolbarHidden == hidden) {
            return;
        }
        if (hidden && drawer != null && drawer.getLayoutParams() != null
                && drawer.getLayoutParams().height > 0) {
            return;
        }
        toolbarHidden = hidden;
        float away = hidden ? (barAtTop(activity) ? -surfaceBarPx : surfaceBarPx) : 0f;
        surfaceView.animate().translationY(away).setDuration(160).start();
        alignPageToBar(activity, 0, false);
        syncEngineChrome(activity);
    }

    static boolean toolbarHiddenForTest() {
        return toolbarHidden;
    }

    static String barPositionLabel(Activity activity) {
        return barAtTop(activity) ? "Top" : "Bottom";
    }

    /** Persist the choice and rebuild so the bars move at once. */
    static void setBarAtTop(Activity activity, boolean top) {
        barTop = top;
        try {
            activity.getSharedPreferences(SHELL_PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean("barAtTop", top).apply();
        } catch (Throwable t) {
            SlothLog.swallow("SlothShell.setBarAtTop", t);
        }
        SlothLog.note(top ? "the bar is at the top" : "the bar is at the bottom");
        boolean settingsWereOpen = settingsPage != null
                && settingsPage.getVisibility() == View.VISIBLE;
        rebuild(activity);
        if (settingsWereOpen) {
            openSettingsPage(activity);
        }
    }

    /**
     * Whether the drawer opens over the page instead of pushing it down.
     *
     * <p>Over the page, the page sits under the bar and stays there: opening and shutting the
     * drawer moves nothing under it and lays nothing out again. It is the app's own rule ("the
     * drawer pulls down over the page") and the model Mozilla recommends for a toolbar over
     * GeckoView. On by default; pushing the page down is the other choice in Settings.</p>
     */
    static boolean drawerOverPage(Activity activity) {
        if (overPage == null) {
            try {
                overPage = activity.getSharedPreferences(SHELL_PREFS, Context.MODE_PRIVATE)
                        .getBoolean("drawerOverPage", true);
            } catch (Throwable t) {
                SlothLog.swallow("SlothShell.drawerOverPage", t);
                return true;
            }
        }
        return overPage;
    }

    /** Switch it, and put the page where the new mode wants it at once. */
    static void setDrawerOverPage(Activity activity, boolean on) {
        overPage = on;
        try {
            activity.getSharedPreferences(SHELL_PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean("drawerOverPage", on).apply();
        } catch (Throwable t) {
            SlothLog.swallow("SlothShell.setDrawerOverPage", t);
        }
        SlothLog.note(on ? "the drawer opens over the page" : "the drawer pushes the page down");
        alignPageToBar(activity, drawer == null ? 0 : drawer.getLayoutParams().height, false);
    }

    /**
     * Put the page under the bar.
     *
     * <p>While the sheet is moving, the page is <em>translated</em> rather than padded: a
     * padding write is a layout pass, and the app's page root holds the whole browser
     * (GeckoView included), so padding it every frame resized the engine surface on every
     * frame of every drag - the single most expensive thing a drag did. A translation is a
     * compositor move: the surface keeps its size and follows the sheet. On release the real
     * padding is committed once and the translation returns to zero, so rest is exact and
     * nothing drifts.</p>
     */
    static void alignPageToBar(Activity activity, int drawerHeight, boolean live) {
        if (appRoot == null || surfaceView == null || appRootPadTop < 0) {
            return;
        }
        if (drawerOverPage(activity)) {
            // the sheet opens over the page: the page sits between the two bars and neither
            // moves nor is laid out again while the sheet does
            drawerHeight = 0;
            live = false;
        }
        int top;
        int bottom;
        // The pill floats over the page. Padding the page away from it left a band
        // wider than the pill, in a different colour from the page.
        int lift = imeInset > navInset(activity) ? imeInset : 0;
        top = statusInset;
        if (barAtTop(activity)) {
            bottom = navInset(activity) + Math.max(0, drawerHeight);
        } else {
            bottom = navInset(activity) + Math.max(0, drawerHeight) + lift;
        }
        if (live) {
            // a padding write every frame resizes GeckoView; the sheet covers the page
            // until the finger lifts, then the real offset is committed once
            return;
        }
        int padTop = Math.max(appRootPadTop, top);
        int padBottom = Math.max(appRootPadBottom < 0 ? 0 : appRootPadBottom, bottom);
        if (appRoot.getPaddingTop() != padTop || appRoot.getPaddingBottom() != padBottom) {
            appRoot.setPadding(appRoot.getPaddingLeft(), padTop,
                    appRoot.getPaddingRight(), padBottom);
            pageRelayouts++;
        }
        if (appRoot.getTranslationY() != 0f) {
            appRoot.setTranslationY(0f);
        }
        syncEngineChrome(activity);
    }

    /**
     * Keep the page drawing behind the pill, and tell Gecko how much of it the pill
     * covers. Padding the page away from the pill left a band wider than the pill.
     */
    static void syncEngineChrome(Activity activity) {
        if (activity == null) {
            return;
        }
        View page = SlothCover.page(activity);
        if (page == null) {
            return;
        }
        boolean top = barAtTop(activity);
        boolean shown = !toolbarHidden && surfaceView != null
                && surfaceView.getVisibility() == View.VISIBLE;
        int lift = imeInset > navInset(activity) ? imeInset : 0;
        int clip = navInset(activity) + lift;
        int shift = 0;
        if (shown && surfaceBarPx > 0) {
            if (top) {
                shift = Math.max(0, surfaceBarPx - statusInset);
                clip = navInset(activity) + lift;
            } else {
                clip = surfaceBarPx + lift;
            }
        }
        int max = Math.max(0, surfaceBarPx);
        if (engineToolbarMax != max) {
            try {
                call(page, "setDynamicToolbarMaxHeight", new Class<?>[]{int.class},
                        new Object[]{max});
                engineToolbarMax = max;
            } catch (Throwable ignored) {
                SlothLog.swallow("SlothShell.syncEngineChrome", ignored);
            }
        }
        try {
            call(page, "setVerticalClipping", new Class<?>[]{int.class}, new Object[]{clip});
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothShell.syncEngineChrome", ignored);
        }
        if (page.getTranslationY() != shift) {
            page.setTranslationY(shift);
        }
    }

    /* --------------------------------------------------------------- drawer ops */
    /**
     * The bar and the drawer are one panel. Closed, the bar is a capsule floating on the
     * page. Open, its bottom corners open out and its side insets close in, the drawer's
     * top corners are square, and the two share a fill - so the seam disappears instead
     * of reading as two stacked boxes.
     */
    private static void applyUnion(Activity activity, boolean open) {
        if (barView == null) {
            return;
        }
        if (open == unionOpen) {
            // the drag calls this on every frame, and the open branch allocates four
            // drawables: the shape only changes when the state does
            return;
        }
        unionOpen = open;
        // the floating pill keeps its own fill whether the sheet is shut or open
        if (surfaceView != null && owner != null) {
            surfaceView.setElevation(open ? dp(owner, 10) : 0);
            surfaceView.setClipToOutline(open);
        }
    }


    private static void setDrawerHeight(Activity activity, int h) {
        int was = drawer == null || drawer.getLayoutParams() == null
                ? 0 : drawer.getLayoutParams().height;
        if (h == 0) {
            // the pickers live in the drawer; a shut drawer must not leave them showing
            if (paletteSheet != null && paletteSheet.getVisibility() == View.VISIBLE) {
                paletteSheet.setVisibility(View.GONE);
            }
            if (widgetSheet != null && widgetSheet.getVisibility() == View.VISIBLE) {
                widgetSheet.setVisibility(View.GONE);
            }
            // only on the way shut: this walks the tree and reads the log, and a drag held
            // at zero called it on every frame
            if (was > 0) {
                checkLayers("closed the drawer");
            }
        }
        if (h > 0 && settingsOpen) {
            // pulling the drawer down means the errand moved on: the loan is over
            releasePanel(activity);
        }
        if (h > 0 && settingsPage != null && settingsPage.getVisibility() == View.VISIBLE) {
            // pulling the drawer down means the errand moved on
            settingsPage.setVisibility(View.GONE);
        }
        // not at the peek: there the sheet is deliberately shorter than the board it hides,
        // and capping it against that content would stretch it back into empty paper
        // not while a settle is running either: an animation to the full seat would be capped
        // back to the content height on its own frames, which is how a full pull ended up with
        // the panel dropping back down onto the tab strip
        if (h > 0 && measuredContentH > 0 && !peekShowing && !dragging() && !animating()) {
            // a sheet does not need to be taller than what it holds - the light render
            // showed the drawer stretched past its content into a band of empty paper
            // a little air under the last row, not a band: the panel must not open taller
            // than what it holds or the extra reads as an empty strip
            int contentCap = measuredContentH + dp(activity, 30) + navInset(activity) + dp(activity, 6);
            if (contentCap < h) {
                h = Math.max(dp(activity, 200), contentCap);
            }
        }
        int room = fullHeight(activity);
        if (h > room) {
            if (imeInset > 0 && keyboardHomePx <= 0 && h >= peekPx) {
                keyboardHomePx = h;
            }
            if (imeInset > 0) {
                shrunkForKeyboard = true;
            }
            h = room;
        }
        applyUnion(activity, h > dp(activity, 6));
        if (topBar != null) {
            topBar.setSheetOpen(h > dp(activity, 6));
        }
        if (h > dp(activity, 6) && topBar != null && topBar.field() != null
                && topBar.field().hasFocus()) {
            topBar.field().clearFocus();
        }
        if (gripBar != null) {
            // the band is the sheet's bottom edge: at the strip it would sit on the tab
            // squares, so it only exists once the panel is open past them
            gripBar.setVisibility(h > peekPx + dp(activity, 8) ? View.VISIBLE : View.GONE);
        }
        dragWrites++;
        if (barWrapView == null) {
            return;
        }
        ViewGroup.LayoutParams lp = drawer.getLayoutParams();
        lp.height = h;
        drawer.setLayoutParams(lp);
        drawer.setVisibility(h > 0 ? View.VISIBLE : View.GONE);
        // the surface follows the drawer exactly; a wrapping surface measures the painted
        // backdrop against the whole window and covers the page with the scene
        applySurfaceHeight(activity, h);
        if (board != null) {
            // at the peek the sheet is a strip - close, the open tabs, and nothing else.
            // Two thresholds, not one: with a single line the sheet flipped between strip
            // and dashboard every few pixels of a slow drag, and the drawer appeared to
            // stutter and fight the finger at exactly the height most drags pass through
            int enterAt = peekPx + dp(activity, 8);
            int leaveAt = peekPx + dp(activity, 44);
            boolean peek = h > 0 && (peekShowing ? h <= leaveAt : h <= enterAt);
            showPeek(activity, peek);
        }
        // and the scene slides as the sheet comes out, so the sheet is in front of it
        if (backdropView != null) {
            backdropView.setVisibility(h > 0 ? View.VISIBLE : View.GONE);
            backdropView.setDepth(h / (float) Math.max(1, expandedPx));
            // the content ends where the board does, or where the drawer does if it is shorter
            int shown = measuredContentH > 0 ? Math.min(h, measuredContentH) : h;
            backdropView.setContentBottom(surfaceBarPx + shown);
        }

        if (was == 0 && h > 0 && board != null) {
            // the cards arrive in sequence rather than all at once
            board.reveal();
        }
        if (was == 0 && h > 0 && scroller != null) {
            // the drawer always appears at its top: tabs first, widgets below
            scroller.scrollTo(0, 0);
        }
        if (appRoot != null) {
            // the page dims as the bar grows, instead of a scrim appearing over it
            float cap = Math.max(1f, peekPx * 1.2f);
            float fraction = Math.min(1f, h / cap);
            appRoot.setAlpha(1f - 0.22f * fraction);
        }
        // One height drives both, but the bar does not vanish under the finger: it holds
        // its weight through the first half of the drag, then steps back. The drawer's
        // content fades up with it, so a half-open drawer reads as part of the bar
        // rather than as a separate sheet with a footer floating in it.
        float span = Math.max(1f, peekPx);
        float fraction = Math.min(1f, h / span);
        // the bar does not fade out when the dashboard opens: it is the dashboard's header.
        // Dimming it to a fifth said "this is a different surface underneath".
        chromeFade = 1f;
        applyChromeFade();
        if (drawer instanceof ViewGroup && ((ViewGroup) drawer).getChildCount() > 0) {
            ((ViewGroup) drawer).getChildAt(0).setAlpha(Math.min(1f, 0.35f + fraction));
        }
        if (appRoot != null && appRootPadTop >= 0) {
            // push, not overlay: the page starts where our bar ends, and moves down by
            // however much drawer is showing
            alignPageToBar(activity, h);
        }
    }

    /** Turning animations off in system settings means no animation here either. */
    private static boolean motionOff(Activity activity) {
        try {
            float scale = android.provider.Settings.Global.getFloat(activity.getContentResolver(),
                    android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            return scale == 0f;
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothShell.motionOff", ignored);
            return false;
        }
    }

    /**
     * Frame-counted, not clock-counted: a wall-clock animation depends on how
     * fast frames arrive, which makes it untestable and jittery on a slow phone.
     */
    private static void animateTo(final Activity activity, final int target) {
        if (drawer == null) {
            SlothLog.warn("animated without a drawer");
            return;
        }
        final int from = drawer.getLayoutParams().height;
        openIntent = target > 0;
        // a rest between seats is the person's choice, kept until a seat is chosen
        restPx = (target == 0 || target == peekPx || target == fullSeat(activity)) ? 0 : target;
        if (openIntent && from < dp(activity, 8) && scroller != null) {
            scroller.post(new Runnable() {
                @Override
                public void run() {
                    scroller.scrollTo(0, 0);
                }
            });
        }
        if (sheet == null) {
            setDrawerHeight(activity, target);
            return;
        }
        sheet.settle(target);
    }

    /**
     * The app still binds a pull gesture to a view tagged "sloth-pull" that opens
     * its own drawer. With that drawer gone the gesture opens nothing and eats the
     * swipe; DrawerFace.free does exactly this cleanup, and doing it here means a
     * re-claim on the next pass is undone too.
     */
    private static void freeLegacyPull(Activity activity) {
        try {
            ViewGroup content = (ViewGroup) activity.findViewById(Window.ID_ANDROID_CONTENT);
            freePullIn(content);
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothShell.freeLegacyPull", ignored);
        }
    }

    private static void freePullIn(View view) {
        if (view == null) {
            return;
        }
        Object tag = view.getTag();
        if (tag != null && "sloth-pull".equals(tag.toString())) {
            view.setOnTouchListener(null);
            view.setTag(null);
            view.setClickable(false);
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                freePullIn(group.getChildAt(i));
            }
        }
    }

    /** Settings is done with the panel; put the old surface away again. */
    private static void leaveSettings(Activity activity) {
        if (!settingsOpen) {
            return;
        }
        settingsOpen = false;
        for (String name : new String[]{"panel", "panelBody"}) {
            View v = resolve(activity, name);
            if (v != null) {
                collapseView(v);
            }
        }
    }
/**
     * Dim a direction the browser has run out of history for. The app keeps its own back and
     * forward buttons and knows when they are dead, so it is asked rather than guessed at.
     */
    static void syncHistory(Activity activity) {
        if (board != null) {
            board.syncHistory(resolve(activity, "btnBack"), resolve(activity, "btnFwd"));
        }
    }

    /** The peek shows the strip instead of the board; it is one sheet, two faces. */
    private static void showPeek(Activity activity, boolean peek) {
        if (strip == null) {
            return;
        }
        if (peek == peekShowing) {
            // the drag calls this on every frame; rebuilding the strip, or flipping the
            // scroller's visibility, mid-gesture is what made the drawer stutter
            return;
        }
        if (peek) {
            strip.fill(resolveStrip(activity));
        }
        strip.view().setVisibility(peek ? View.VISIBLE : View.GONE);
        if (!peek) {
            strip.forget();
        }
        if (scroller != null) {
            scroller.setVisibility(peek ? View.GONE : View.VISIBLE);
        }
        if (drawer != null) {
            // at the peek the sheet is at the top of the screen, so the navigation bar's
            // strip of padding would be empty paper inside it
            drawer.setPadding(0, 0, 0, peek ? 0 : navInset(activity));
        }
        peekShowing = peek;
    }

    /**
     * The height of a fully open sheet: its content plus a little air, never past 85% of
     * the screen. Cached while the peek is showing, because a peeking board measures as a
     * strip and the seats would collapse to nothing.
     */
    private static int expandedHeight(Activity activity) {
        int cap = Math.round(activity.getResources().getDisplayMetrics().heightPixels * 0.85f);
        // measured now, at the width it will be shown at: a height remembered from an earlier
        // layout - or from while the strip had the list hidden - is how the whole drawer opened
        // cut off halfway through its own shortcuts
        int content = measureBoard(activity);
        if (content > 0) {
            measuredContentH = content;
            // the list keeps a 30 dp band clear for the bottom handle, and the sheet keeps the
            // navigation bar's height clear below that
            expandedPx = Math.min(cap, content + dp(activity, 30) + navInset(activity) + dp(activity, 6));
        }
        if (expandedPx <= 0) {
            // a fallback that is still a sheet: the strip alone would be a sliver
            expandedPx = Math.min(cap, Math.max(Math.round(peekPx * 1.85f),
                    Math.round(activity.getResources().getDisplayMetrics().heightPixels * 0.55f)));
        }
        return Math.min(expandedPx, cap);
    }

    /** The board's height at the sheet's width, whatever is on show at the moment. */
    private static int measureBoard(Activity activity) {
        if (board == null) {
            return 0;
        }
        View view = board.view();
        int width = view.getWidth();
        if (width <= 0) {
            // not laid out yet: the screen less the surface's side insets and the list's padding
            width = screenWidth(activity) - dp(activity, 6) * 2 - dp(activity, 16) * 2;
        }
        try {
            view.measure(View.MeasureSpec.makeMeasureSpec(Math.max(1, width), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        } catch (RuntimeException e) {
            SlothLog.warn("could not measure the drawer: " + e.getClass().getSimpleName());
            return 0;
        }
        return view.getMeasuredHeight();
    }

    /**
     * The tallest the drawer can be: the whole surface below the status bar and above
     * the navigation bar. This is what a drag may reach, and the seat it lands on when
     * thrown all the way down.
     */
    private static int fullHeight(Activity activity) {
        int screen = activity.getResources().getDisplayMetrics().heightPixels;
        int top = barAtTop(activity)
                ? (surfaceBarPx > 0 ? surfaceBarPx : statusBarHeight(activity) + dp(activity, 70))
                : statusBarHeight(activity);
        int bottom;
        if (barAtTop(activity)) {
            // the sheet sits on the window bottom and pads the navigation bar itself,
            // so the outer height may reach the top bar. The keyboard lifts the sheet.
            bottom = imeInset > navInset(activity) ? imeInset : 0;
        } else {
            // the surface is lifted by the whole keyboard, and its own height already
            // includes the navigation pad, so both belong in the room below the sheet
            int pill = surfaceBarPx > 0 ? surfaceBarPx : dp(activity, 76) + navInset(activity);
            bottom = pill + (imeInset > navInset(activity) ? imeInset : 0);
        }
        return Math.max(0, screen - top - bottom);
    }

    /** Sit the bottom surface above the keyboard, so the address field stays reachable. */
    private static void liftForKeyboard(Activity activity) {
        if (surfaceView == null || !(surfaceView.getLayoutParams() instanceof FrameLayout.LayoutParams)) {
            return;
        }
        int lift = imeInset > navInset(activity) ? imeInset : 0;
        if (activity != null && barAtTop(activity)) {
            // the address sits at the top; only the sheet has to clear the keyboard
            if (drawer != null && drawer.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams sheetLp =
                        (FrameLayout.LayoutParams) drawer.getLayoutParams();
                if (sheetLp.bottomMargin != lift) {
                    sheetLp.bottomMargin = lift;
                    drawer.setLayoutParams(sheetLp);
                }
            }
            return;
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) surfaceView.getLayoutParams();
        if (lp.bottomMargin != lift) {
            lp.bottomMargin = lift;
            surfaceView.setLayoutParams(lp);
        }
    }

    /** The keyboard's height, 0 while it is down. */
    static int imeInset;
    /** The drawer was made shorter for the keyboard and goes back to its seat when it goes. */
    private static boolean shrunkForKeyboard;
    /** The drawer height from before the keyboard shortened it. */
    private static int keyboardHomePx;

    /**
     * Where the person left the drawer when they put it between seats, or 0 when it rests on
     * one. The keyboard and the widgets folding give it back this height, not the top seat.
     */
    static int restPx;

    /** The seat to give back after the keyboard shortened the drawer. */
    private static int keyboardSeat(Activity activity, int h) {
        if (restPx > peekPx) {
            return restPx;
        }
        if (openIntent || h > peekPx + dp(activity, 8)) {
            return Math.max(expandedHeight(activity), peekPx + dp(activity, 40));
        }
        return peekPx;
    }

    /** The height an open drawer returns to: the person's own, or else the top seat. */
    private static int homeHeight(Activity activity) {
        if (restPx > peekPx) {
            return Math.min(restPx, fullHeight(activity));
        }
        return fullSeat(activity);
    }

    /**
     * The keyboard came up or went down.
     *
     * <p>A field in the drawer - the note, the tab filter - brings the keyboard up over the
     * drawer's lower half, which is where those fields are. The drawer now ends above the
     * keyboard and the field being typed in is scrolled into sight; when the keyboard goes,
     * a drawer that was shortened for it returns to its seat.</p>
     */
    static void onKeyboard(final Activity activity, int ime) {
        if (ime == imeInset) {
            return;
        }
        imeInset = Math.max(0, ime);
        liftForKeyboard(activity);
        alignPageToBar(activity, drawer == null || drawer.getLayoutParams() == null
                ? 0 : drawer.getLayoutParams().height, false);
        if (drawer == null || drawer.getLayoutParams() == null) {
            return;
        }
        int h = drawer.getLayoutParams().height;
        if (imeInset > 0) {
            int room = fullHeight(activity);
            if (h > 0 && keyboardHomePx <= 0) {
                keyboardHomePx = keyboardSeat(activity, h);
            }
            if (h > room) {
                shrunkForKeyboard = true;
                setDrawerHeight(activity, room);
            } else if (h > 0 && h < room && (shrunkForKeyboard || h < peekPx)) {
                // give back the seat the keyboard shortened: the strip stays a strip
                int seat = keyboardHomePx > 0 ? keyboardHomePx
                        : (h <= peekPx ? peekPx : fullSeat(activity));
                if (seat < peekPx && room >= peekPx) {
                    seat = peekPx;
                }
                setDrawerHeight(activity, Math.min(seat, room));
            } else if (restPx == 0 && h > peekPx + dp(activity, 8) && h != fullSeat(activity)) {
                // the keyboard changed height while up - a suggestion strip came or went: an
                // open drawer follows it rather than keeping the room the old keyboard left
                setDrawerHeight(activity, fullSeat(activity));
            }
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    View typing = drawer == null ? null : drawer.findFocus();
                    if (typing != null) {
                        android.graphics.Rect area = new android.graphics.Rect();
                        typing.getDrawingRect(area);
                        typing.requestRectangleOnScreen(area, true);
                    }
                }
            });
        } else {
            // whatever happened while the keyboard was up - the drawer shortened for it, or
            // opened at the room it left - an open drawer goes back to its real top seat
            boolean wasShrunk = shrunkForKeyboard;
            shrunkForKeyboard = false;
            keyboardHomePx = 0;
            int home = homeHeight(activity);
            // a keyboard can leave less room than the peek strip; that shortened drawer
            // still has to come back when the keyboard goes
            if ((wasShrunk || h > peekPx + dp(activity, 8) || (h > 0 && h < peekPx))
                    && home > 0 && h != home) {
                animateTo(activity, home);
            }
        }
    }

    /** The top seat: the whole drawer, fitted to what it holds. */
    private static int fullSeat(Activity activity) {
        int seat = Math.max(expandedHeight(activity), peekPx + dp(activity, 40));
        // the seat never asks for more room than the screen has above the toolbar
        return Math.min(seat, fullHeight(activity));
    }

    /**
     * Where a released drag lands. The finger's own speed decides first - a flick
     * should go where it was thrown - and a slow release past the strip stays where the
     * finger left it. Only a slow release on or under the strip snaps, to the strip or shut.
     */
    private static void finishDrag(Activity activity, float velocity) {
        if (drawer != null && sheet != null) {
            sheet.land(velocity);
        }
    }

    /** A release chose a seat: a tick under the finger if it is a new one, then the settle. */
    private static void landOn(Activity activity, int target) {
        // a seat change is worth a tick under the finger: the drag already ends where the
        // person meant, but without it the sheet appears to stop somewhere on its own
        if (target != lastSeat) {
            lastSeat = target;
            try {
                drawer.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            } catch (Throwable ignored) {
                SlothLog.swallow("SlothShell.landOn", ignored);
                // a device without haptics is not a fault
            }
        }
        animateTo(activity, target);
    }

    /** What the sheet asks of the shell. */
    private static SlothSheet.Host sheetHost(final Activity activity) {
        return new SlothSheet.Host() {
            @Override
            public int height() {
                return drawer == null || drawer.getLayoutParams() == null
                        ? 0 : drawer.getLayoutParams().height;
            }

            @Override
            public void apply(int height) {
                setDrawerHeight(activity, height);
            }

            @Override
            public int limit() {
                return fullHeight(activity);
            }

            @Override
            public int[] seats() {
                // three seats: shut, the strip of tabs, the whole drawer
                return new int[]{0, peekPx, fullSeat(activity)};
            }

            @Override
            public int peek() {
                return peekPx;
            }

            @Override
            public int slop() {
                return dp(activity, 8);
            }

            @Override
            public int px(int dp) {
                return dp(activity, dp);
            }

            @Override
            public boolean reducedMotion() {
                return motionOff(activity);
            }

            @Override
            public void released() {
                if (appRootPadTop >= 0) {
                    alignPageToBar(activity, height(), false);
                }
            }

            @Override
            public void landing(int target) {
                landOn(activity, target);
            }

            @Override
            public void settled(int target) {
                if (appRootPadTop >= 0) {
                    alignPageToBar(activity, target, false);
                }
            }

            @Override
            public void abandoned() {
                if (appRoot != null) {
                    appRoot.setAlpha(1f);
                }
            }
        };
    }

    private static void collapse(Activity activity, String bindingName) {
        View v = bound(activity, bindingName);
        if (v == null) {
            return;
        }
        if (!legacyState.containsKey(bindingName)) {
            ViewGroup.LayoutParams slp = v.getLayoutParams();
            int h = slp == null ? ViewGroup.LayoutParams.WRAP_CONTENT : slp.height;
            int top = 0, bottom = 0;
            if (slp instanceof ViewGroup.MarginLayoutParams) {
                top = ((ViewGroup.MarginLayoutParams) slp).topMargin;
                bottom = ((ViewGroup.MarginLayoutParams) slp).bottomMargin;
            }
            legacyState.put(bindingName, new int[]{h, top, bottom,
                    v.getPaddingLeft(), v.getPaddingRight(), v.getVisibility()});
        }
        if ("chromeDock".equals(bindingName)) {
            dock = v;
            ViewGroup.LayoutParams dlp = v.getLayoutParams();
            if (dlp != null && dockH < 0) {
                dockH = dlp.height;
                if (dlp instanceof ViewGroup.MarginLayoutParams) {
                    dockTop = ((ViewGroup.MarginLayoutParams) dlp).topMargin;
                    dockBottom = ((ViewGroup.MarginLayoutParams) dlp).bottomMargin;
                }
                dockPadL = v.getPaddingLeft();
                dockPadR = v.getPaddingRight();
            }
        }
        if ("chromeMain".equals(bindingName)) {
            main = v;
            ViewGroup.LayoutParams mlp = v.getLayoutParams();
            if (mlp != null && mainH == 0) {
                mainH = mlp.height;
            }
        }
        v.setVisibility(View.GONE);
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp != null) {
            lp.height = 0;
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) lp).topMargin = 0;
                ((ViewGroup.MarginLayoutParams) lp).bottomMargin = 0;
            }
            v.setLayoutParams(lp);
        }
        if (v instanceof ViewGroup) {
            ((ViewGroup) v).setPadding(0, 0, 0, 0);
        }
    }

    /** Put the browser's own bar back, or take it away again. */


    private static void collapseView(View v) {
        v.setVisibility(View.GONE);
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp != null) {
            lp.height = 0;
            if (lp instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) lp).topMargin = 0;
                ((ViewGroup.MarginLayoutParams) lp).bottomMargin = 0;
            }
            v.setLayoutParams(lp);
        }
        if (v instanceof ViewGroup) {
            ((ViewGroup) v).setPadding(0, 0, 0, 0);
        }
    }

    /** The pill's own height: 64 dp at the bottom, 66 dp at the top so the loading line fits. */
    private static int barFacePx(Activity activity) {
        if (barView != null && barView.getLayoutParams() != null
                && barView.getLayoutParams().height > 0) {
            return barView.getLayoutParams().height;
        }
        return dp(activity, 66);
    }

    /** Applied whenever the window reports its insets, which is after the shell is built. */
    static void applyBottomInset(Activity activity, int inset) {
        if (inset < 0) {
            return;
        }
        navSeen = inset;
        if (surfaceView != null) {
            boolean top = barAtTop(activity);
            int bottom = top ? 0 : inset + dp(activity, 8);
            int topPad = top ? statusInset : 0;
            if (surfaceView.getPaddingBottom() != bottom || surfaceView.getPaddingTop() != topPad) {
                surfaceView.setPadding(0, topPad, 0, bottom);
            }
            int barHeight = barFacePx(activity);
            int wrapPad = barWrapView == null ? 0
                    : barWrapView.getPaddingTop() + barWrapView.getPaddingBottom();
            surfaceBarPx = barHeight + wrapPad + bottom + topPad;
            applySurfaceHeight(activity, drawer == null || drawer.getLayoutParams() == null
                    ? 0 : drawer.getLayoutParams().height);
        }
        if (sheetView != null) {
            // the strip deliberately has no nav band inside it; writing it back here put a
            // nav-height stripe of empty paper inside the 72dp strip on the next inset dispatch
            sheetView.setPadding(0, 0, 0, peekShowing ? 0 : inset);
        }
    }

    /**
     * Decide whether the edge-to-edge window actually worked, and put it back if it did not.
     *
     * <p>Asking the window to draw under the bars is a request, and on a device where the answer
     * is different the panel can end up under the strip: a bar with the clock printed on it. The
     * request cannot be checked before the fact, so it is checked after the first real layout, on
     * evidence - the panel's own measured position - and reverted rather than argued with.</p>
     */
    static boolean needsEdgeFallback(int statusInsetPx, int surfaceTopPx, int surfacePadTopPx) {
        if (statusInsetPx <= 0) {
            // a device with no status bar cannot fail this way, and knows nothing yet
            return false;
        }
        // Two ways this can be wrong, and both are visible from the panel's screen position:
        //  - its content starts under the strip (the clock printed on our bar);
        //  - it has been pushed down, which is what a window still fitting its content does to a
        //    Gravity.TOP child.
        // The rim alone is not evidence: in the correct case it sits at 0 by design.
        return surfaceTopPx > 0 || surfaceTopPx + surfacePadTopPx < statusInsetPx;
    }

    static void checkEdgeWindow(Activity activity) {
        if (!edgeToEdge || edgeChecked || surfaceView == null || activity == null) {
            return;
        }
        // Bottom mode's toolbar sits on the bottom edge, so its screen position is not
        // evidence about the status strip. Judge the strip at the top instead.
        View judge = barAtTop(activity) || statusScrim == null ? surfaceView : statusScrim;
        if (judge.getHeight() <= 0) {
            // not laid out yet: the next tick will have a real position to judge
            return;
        }
        edgeChecked = true;
        int[] at = new int[2];
        judge.getLocationOnScreen(at);
        int top = at[1];
        int padTop = judge.getPaddingTop();
        // The status scrim has no padding of its own. Sitting on the top of the screen
        // is enough: the padded identity bar used to be the thing this check measured.
        if (judge == statusScrim) {
            if (top <= 0) {
                return;
            }
        } else if (!needsEdgeFallback(statusInset, top, padTop)) {
            return;
        }
        edgeFellBack = true;
        edgeToEdge = false;
        SlothLog.error("the panel sat under the status strip, so the window stopped drawing under "
                + "the bars: content starts " + (top + padTop) + "px, strip " + statusInset + "px");
        try {
            Window window = activity.getWindow();
            if (window != null) {
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    window.setDecorFitsSystemWindows(true);
                } else {
                    View decor = window.getDecorView();
                    decor.setSystemUiVisibility(decor.getSystemUiVisibility()
                            & ~(View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION));
                }
            }
        } catch (RuntimeException e) {
            SlothLog.error("could not restore the fitted window");
        }
        rebuild(activity);
    }

    /** Paint the status bar strip in the panel's colour and point the glyphs the right way. */
    static void paintStatusBar(Activity activity) {
        int colour = SlothTheme.surface();
        if (statusScrim != null) {
            statusScrim.setBackgroundColor(colour);
            ViewGroup.LayoutParams lp = statusScrim.getLayoutParams();
            if (lp != null && lp.height != statusInset) {
                lp.height = Math.max(0, statusInset);
                statusScrim.setLayoutParams(lp);
            }
        }
        // a light panel needs dark glyphs, and the other way round
        double l = 0.2126 * ((colour >> 16) & 0xFF) / 255.0
                + 0.7152 * ((colour >> 8) & 0xFF) / 255.0
                + 0.0722 * (colour & 0xFF) / 255.0;
        boolean darkGlyphs = l > 0.55;
        statusIconsLight = darkGlyphs;
        Window window = activity.getWindow();
        if (window == null) {
            return;
        }
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.view.WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
                controller.setSystemBarsAppearance(darkGlyphs ? mask : 0, mask);
            }
        } else {
            View decor = window.getDecorView();
            int flags = decor.getSystemUiVisibility();
            if (darkGlyphs) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    /** How much of the screen the system navigation bar owns. */
    static int navInset(Activity activity) {
        if (testNavInset >= 0) {
            return testNavInset;
        }
        if (navSeen >= 0) {
            return navSeen;
        }
        try {
            android.view.WindowInsets insets = activity.getWindow().getDecorView().getRootWindowInsets();
            if (insets != null) {
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    return insets.getInsets(android.view.WindowInsets.Type.navigationBars()).bottom;
                }
                return insets.getSystemWindowInsetBottom();
            }
        } catch (RuntimeException ignored) {
        }
        return 0;
    }

    /** Tests set this instead of inventing a window; -1 means read the real window. */
    static int testNavInset = -1;
    private static int navSeen = -1;
    private static View sheetView;
    private static View surfaceView;

    /**
     * Height of the bar inside the surface, in pixels, from the last build.
     *
     * <p>The surface is sized from this and the drawer's height rather than left to wrap.
     * A FrameLayout that wraps its content measures a MATCH_PARENT child against the whole
     * window, and the painted backdrop is exactly that child - so a wrapping surface came
     * out full-screen and the scene sat over the page. It showed only until the drawer had
     * been given an explicit height once, which is why it looked intermittent.</p>
     */
    private static int surfaceBarPx;

    /** Whether the surface has been given a real height yet. */
    private static boolean surfaceSized;

    /** The surface is the bar plus however much drawer is showing, and nothing else. */
    static void applySurfaceHeight(Activity activity, int drawerHeight) {
        if (surfaceView == null || surfaceBarPx <= 0) {
            return;
        }
        ViewGroup.LayoutParams lp = surfaceView.getLayoutParams();
        if (lp == null) {
            return;
        }
        int height = barAtTop(activity) ? surfaceBarPx
                : surfaceBarPx + Math.max(0, drawerHeight);
        if (lp.height != height) {
            lp.height = height;
            surfaceView.setLayoutParams(lp);
        }
        surfaceSized = true;
    }

    /**
     * The status bar sits on the same colour as the drawer, so the surface reads as one
     * piece up to the top of the screen, and its icons flip to dark on the light themes.
     */
    static void tintStatusBar(Activity activity) {
        // the strip is a view of ours now. Setting a window colour as well would be a second
        // writer for the same band, and on Android 15 it is a writer the platform ignores.
        paintStatusBar(activity);
    }

    private static int screenWidth(Activity activity) {
        try {
            return activity.getResources().getDisplayMetrics().widthPixels;
        } catch (RuntimeException ignored) {
            return 1080;
        }
    }

    /** Hide browsing chrome while a full-screen in-app page owns the window. */
    static void syncBrowsingChrome() {
        boolean modal = visible(settingsPage) || visible(libraryPage) || visible(diagPage)
                || visible(searchPage) || visible(tabsTray) || visible(aboutPage);
        boolean find = visible(findBar);
        if (owner != null && firstRunShowing(owner)) {
            return;
        }
        boolean top = owner != null && barAtTop(owner);
        int identity = View.GONE;
        // Find leaves the toolbar up. Full-screen pages hide it.
        int pill = modal ? View.GONE : View.VISIBLE;
        if (find && !top) {
            pill = View.VISIBLE;
        }
        if (identityBar != null && identityBar.view().getVisibility() != identity) {
            identityBar.view().setVisibility(identity);
        }
        if (surfaceView != null && surfaceView.getVisibility() != pill) {
            surfaceView.setVisibility(pill);
        }
        if (topBar != null && topBar.field() != null && (modal || find)
                && topBar.field().hasFocus()) {
            topBar.field().clearFocus();
        }
    }

    private static boolean visible(View view) {
        return view != null && view.getVisibility() == View.VISIBLE;
    }

    /** Status bar only: in-app pages hide the identity bar and own the top inset. */
    static int modalTopPx(Activity activity) {
        return statusBarHeight(activity);
    }

    /** Navigation inset only: in-app pages hide the bottom pill. */
    static int modalBottomPx(Activity activity) {
        return navInset(activity);
    }

    /** Status bar plus the identity bar, so a full-screen page can start below both. */
    static int topChromePx(Activity activity) {
        if (activity != null && barAtTop(activity)) {
            return surfaceBarPx > 0 ? surfaceBarPx : statusBarHeight(activity) + dp(activity, 70);
        }
        return statusBarHeight(activity);
    }

    /** The floating pill plus the navigation inset, so a page can end above both. */
    static int bottomChromePx(Activity activity) {
        if (activity != null && barAtTop(activity)) {
            return navInset(activity);
        }
        return surfaceBarPx > 0 ? surfaceBarPx : dp(activity, 76) + navInset(activity);
    }

    private static int statusBarHeight(Activity activity) {
        try {
            android.view.WindowInsets insets = activity.getWindow().getDecorView().getRootWindowInsets();
            if (insets != null) {
                // the typed inset is the one that stays correct under Android 15's
                // edge-to-edge window; the legacy getter is kept for the older API only
                if (android.os.Build.VERSION.SDK_INT >= 30) {
                    int top = insets.getInsets(android.view.WindowInsets.Type.statusBars()).top;
                    if (top > 0) {
                        return top;
                    }
                } else if (insets.getSystemWindowInsetTop() > 0) {
                    return insets.getSystemWindowInsetTop();
                }
            }
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothShell.statusBarHeight", ignored);
        }
        int id = activity.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? activity.getResources().getDimensionPixelSize(id) : dp(activity, 24);
    }

    /** What the address bar is showing, for the drawer's head line. */
    private static String thisSite(Activity activity) {
        try {
            View bar = resolve(activity, "urlBar");
            if (bar instanceof TextView) {
                CharSequence text = ((TextView) bar).getText();
                if (text != null && text.length() > 0) {
                    String value = text.toString().trim();
                    return value.length() > 48 ? value.substring(0, 47) + "\u2026" : value;
                }
            }
        } catch (Throwable ignored) {
            SlothLog.swallow("SlothShell.thisSite", ignored);
        }
        return "";
    }

    /** Swiping the address moves along the tab strip, the way every mobile browser does. */
    private static void switchTab(Activity activity, int direction) {
        View strip = resolveStrip(activity);
        if (!(strip instanceof ViewGroup)) {
            return;
        }
        ViewGroup tabs = (ViewGroup) strip;
        int count = tabs.getChildCount();
        if (count < 2) {
            return;
        }
        int active = 0;
        for (int i = 0; i < count; i++) {
            View chip = tabs.getChildAt(i);
            if (chip.isSelected() || chip.isActivated()) {
                active = i;
                break;
            }
        }
        int next = Math.max(0, Math.min(count - 1, active + direction));
        if (next != active) {
            tabs.getChildAt(next).performClick();
            requestSyncAfterAction();
        }
    }

    /** The browser's own counter if it has one, otherwise the strip itself. */
    private static int tabCount(Activity activity) {
        View counter = resolve(activity, "tabCount");
        if (counter instanceof TextView) {
            try {
                return Integer.parseInt(((TextView) counter).getText().toString().trim());
            } catch (NumberFormatException ignored) {
            }
        }
        View strip = resolveStrip(activity);
        if (strip instanceof ViewGroup) {
            return Math.max(1, ((ViewGroup) strip).getChildCount());
        }
        return 1;
    }

    /** History buttons fade when the browser says there is nowhere to go. */
    /** Each control's own alpha (disabled = 0.42), multiplied by the current fade. */
    private static final java.util.WeakHashMap<View, Float> chromeBase = new java.util.WeakHashMap<>();

    static void applyChromeFade() {
        for (View view : chromeViews) {
            if (view == null) {
                continue;
            }
            Float base = chromeBase.get(view);
            float wanted = base == null ? 1f : base;
            view.setAlpha(Math.max(0.06f, wanted * chromeFade));
        }
    }

    /* ---------------------------------------------------------------- refresh */
    /**
     * A light, steady tick.
     *
     * <p>refresh() is a full reconciliation and too heavy to run on a timer. But the page
     * changes without us - a tap on a link, a tab closed from the browser's own switcher -
     * and without a tick the address field and the tab count only caught up when the owner
     * touched something of ours. The bar has to follow the page on its own.</p>
     */
    static void tick() {
        // read the owner at tick time: a rotation replaces it, and a loop that captured the
        // old activity would go quiet for the rest of the session
        final Activity activity = owner;
        if (activity == null || activity.isFinishing()) {
            return;
        }
        long tickStarted = android.os.SystemClock.elapsedRealtimeNanos();
        try {
            blockForFirstRun(activity);
            // the app can leave the page at zero height on its own - a restart, a cleared
            // engine - and a black window with an address in it is the worst thing to hand
            // someone silently, so the tick checks rather than waits for a report
            ensurePageVisible(activity);
            // asked once the window is laid out: this is the only evidence the request worked
            checkEdgeWindow(activity);
            // the session changes with the tab, and the app may set its own delegate later
            SlothLoad.watch(activity, PROGRESS);
            watchAppAddress(activity);
            // the backstop: events should already have shown everything; a difference here is
            // one they missed, counted so Diagnostics can say whether the tick is still needed
            if (!signature(activity).equals(synced)) {
                backstopCatches++;
                sync(activity);
            }
            if (peekShowing && strip != null) {
                // the strip is the tabs: it cannot be a frame behind them
                strip.fill(resolveStrip(activity));
            }
            sweepTicks++;
            if (sweepTicks % 4 == 0) {
                // every few seconds, not every tick: the app can open its own panel or
                // bring its old chrome back after we last collapsed it, and a box left
                // over the page is the thing the owner keeps photographing
                sweepAppLeftovers(activity);
            }
        } catch (Throwable t) {
            SlothLog.warn("tick failed: " + t.getClass().getSimpleName());
        }
        float took = (android.os.SystemClock.elapsedRealtimeNanos() - tickStarted) / 1e6f;
        lastTickMs = took;
        maxTickMs = Math.max(maxTickMs, took);
    }

    private static void refresh(Activity activity) {
        try {
            ensurePageVisible(activity);
            if (board != null) {
                board.mirror(activity);
            }
            watchAppAddress(activity);
            sync(activity);
            tintStatusBar(activity);
            if (settingsOpen) {
                // the app closes its own panel on back; if it did, stop lending it
                View panelNow = resolve(activity, "panel");
                if (panelNow != null && panelNow.getVisibility() != View.VISIBLE) {
                    leaveSettings(activity);
                }
            }
            // the app's own bar is never allowed back, loan or no loan
            for (String name : CHROME) {
                View chromeNow = resolve(activity, name);
                if (chromeNow != null && chromeNow.getVisibility() != View.GONE) {
                    collapseView(chromeNow);
                }
            }
            hideAppTabs(activity);
            if (!settingsOpen) {
                freeLegacyPull(activity);
                if (!dragging() && !openIntent && drawer != null
                        && drawer.getVisibility() == View.VISIBLE
                        && drawer.getLayoutParams().height > 0) {
                    // nothing asked for the drawer to be open: a leftover height is debris
                    setDrawerHeight(activity, 0);
                }
                for (String name : CHROME) {
                    View legacy = resolve(activity, name);
                    if (legacy != null && legacy.getVisibility() != View.GONE) {
                        collapseView(legacy);
                    }
                }
                for (String name : PANEL) {
                    View legacy = resolve(activity, name);
                    if (legacy != null && legacy.getVisibility() != View.GONE) {
                        collapseView(legacy);
                    }
                }
            }
            syncHistory(activity);
        } catch (Throwable t) {
            // this method touches the app's own view tree, which changes under us. Swallowed
            // silently it hid every failure it ever had; a line in the log costs nothing
            SlothLog.warn("refresh failed: " + t.getClass().getSimpleName()
                    + (t.getMessage() == null ? "" : " " + t.getMessage()));
        }
    }

    /** A tab chip carries its title in a TextView somewhere inside it. */
    static CharSequence label(View v) {
        if (v instanceof TextView) {
            CharSequence t = ((TextView) v).getText();
            if (t != null && t.length() > 0) {
                return t;
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                CharSequence found = label(g.getChildAt(i));
                if (found != null && found.length() > 0) {
                    return found;
                }
            }
        }
        return v.getContentDescription();
    }

}
