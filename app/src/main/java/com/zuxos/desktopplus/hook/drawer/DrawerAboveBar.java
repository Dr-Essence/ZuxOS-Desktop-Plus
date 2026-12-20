package com.zuxos.desktopplus.hook.drawer;

import android.content.res.Configuration;
import android.graphics.Canvas;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;

import com.zuxos.desktopplus.core.Cfg;
import com.zuxos.desktopplus.core.Health;
import com.zuxos.desktopplus.core.L;
import com.zuxos.desktopplus.core.Reflect;
import com.zuxos.desktopplus.hook.Windows;
import com.zuxos.desktopplus.hook.taskbar.TaskbarTray;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The tablet taskbar drawer's app list ends at the bar instead of running on under its icons.
 *
 * <p>ZUI pads the list's bottom by the bar's height ({@code AdapterHolder} in
 * {@code ActivityAllAppsContainerView}), so its last row stops above the bar, but the list draws
 * into that padding: with three-button navigation ZUI also zeroes the list's bottom margin and
 * draws its cover over the bar only in the home screen's drawer, so scrolled rows passed under the
 * bar's icons. Clipped to its padding, the list ends at the bar's top edge - what ZUI's other
 * navigation modes get from that margin. Set once as each drawer opens; nothing of ZUI's sets it
 * back. The monitor's drawer is left as it is. ZUI's focus mark is clipped the same way
 * ({@link #clipMark}).
 */
final class DrawerAboveBar {

    private static final String SHEET =
            "com.android.launcher3.taskbar.allapps.TaskbarAllAppsSlideInView";
    private static final String LIST = "com.android.launcher3.allapps.AllAppsRecyclerView";

    private DrawerAboveBar() {
    }

    static void install(ClassLoader loader) {
        try {
            Class<?> sheet = Reflect.findClass(SHEET, loader);
            Class<?> list = Reflect.findClass(LIST, loader);
            if (sheet == null || list == null) {
                L.w("drawer above bar: ZUI's drawer sheet or list not found, left as it is");
                return;
            }
            int hooked = XposedBridge.hookAllMethods(sheet, "onAttachedToWindow",
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            clip((View) param.thisObject, list);
                        }
                    }).size();
            hooked += clipMark(loader);
            Health.hooked("drawer: list ends above the bar", hooked,
                    Cfg::drawerAboveBar);
            L.i("drawer above bar: the taskbar drawer's list ends at the bar x" + hooked);
        } catch (Throwable t) {
            L.w("drawer above bar: not installed (" + t + ")");
        }
    }

    private static void clip(View sheet, Class<?> list) {
        try {
            if (!Cfg.enabled() || !Cfg.drawerAboveBar() || sheet.getDisplay() == null
                    || sheet.getDisplay().getDisplayId() != Display.DEFAULT_DISPLAY) {
                return;
            }
            int clipped = clipIn(sheet, list);
            if (L.once("DrawerAboveBar")) {
                L.i("drawer above bar: " + clipped + " list(s) clipped to the bar");
            }
            // Once the sheet has slid in.
            sheet.postDelayed(() -> trace(sheet, list), TRACE_DELAY_MS);
        } catch (Throwable t) {
            L.d("drawer above bar: not clipped (" + t + ")");
        }
    }

    private static final long TRACE_DELAY_MS = 800;

    /** The lists clipped as their drawer opened, told apart from any made after. */
    private static final Set<View> CLIPPED =
            Collections.newSetFromMap(new WeakHashMap<View, Boolean>());

    /**
     * Read-only, at every opening: what decides whether the list's rows stop at the bar. In
     * portrait a whole row can show under the bar's icons, though ZUI pads the list's bottom by
     * the bar's height and the list is clipped to its padding as the drawer opens. Each list's
     * clip, padding and edge on screen, whether it is one clipped at the opening, the sheet, and
     * the tablet bar's drag layer - inside its window's root, which can wrap it - and icon row.
     * Written once per orientation while the rows end at the bar, and once for each different
     * way they do not.
     */
    private static void trace(View sheet, Class<?> list) {
        try {
            if (!sheet.isAttachedToWindow()) {
                return;
            }
            int orientation = sheet.getResources().getConfiguration().orientation;
            StringBuilder out = new StringBuilder("drawer above bar: trace, ")
                    .append(orientation == Configuration.ORIENTATION_PORTRAIT ? "portrait"
                            : "landscape");
            int[] at = new int[2];
            List<View> lists = new ArrayList<>();
            listsIn(sheet, list, lists);
            int rowsEnd = -1;
            boolean clipped = true;
            for (View view : lists) {
                ViewGroup group = (ViewGroup) view;
                view.getLocationOnScreen(at);
                int end = at[1] + view.getHeight() - group.getPaddingBottom();
                out.append(" | list ").append(idOf(view))
                        .append(CLIPPED.contains(view) ? ", clipped at the opening"
                                : ", made since")
                        .append(", shown ").append(view.isShown())
                        .append(", clip ").append(group.getClipToPadding())
                        .append(", padding bottom ").append(group.getPaddingBottom())
                        .append(", top ").append(at[1])
                        .append(", height ").append(view.getHeight())
                        .append(", rows end ").append(end);
                if (view.isShown()) {
                    rowsEnd = Math.max(rowsEnd, end);
                    clipped &= group.getClipToPadding();
                }
            }
            sheet.getLocationOnScreen(at);
            out.append(" | sheet top ").append(at[1]).append(", height ")
                    .append(sheet.getHeight()).append(", moved ").append(sheet.getTranslationY())
                    .append(", window height ").append(sheet.getRootView().getHeight());
            int iconsTop = -1;
            for (View root : Windows.roots()) {
                ViewGroup bar = root.getDisplay() == null
                        || root.getDisplay().getDisplayId() != Display.DEFAULT_DISPLAY
                        ? null : TaskbarTray.dragLayerOf(root);
                if (bar == null) {
                    continue;
                }
                bar.getLocationOnScreen(at);
                out.append(" | bar ").append(bar.getClass().getSimpleName())
                        .append(root == bar ? "" : " in " + root.getClass().getSimpleName())
                        .append(", top ").append(at[1]).append(", height ")
                        .append(bar.getHeight()).append(", shown ").append(bar.isShown());
                View icons = named(bar, ".TaskbarView");
                if (icons != null) {
                    icons.getLocationOnScreen(at);
                    out.append(", icon row top ").append(at[1]).append(", height ")
                            .append(icons.getHeight()).append(", shown ")
                            .append(icons.isShown());
                    if (icons.isShown()) {
                        iconsTop = iconsTop < 0 ? at[1] : Math.min(iconsTop, at[1]);
                    }
                }
            }
            String state = !clipped ? "a list shown unclipped"
                    : iconsTop < 0 ? "no icon row of the bar shown"
                    : rowsEnd > iconsTop ? "rows end " + rowsEnd + ", under the icon row at "
                            + iconsTop
                    : "rows end at the bar";
            if (L.once("DrawerAboveBar.trace " + orientation + " " + state)) {
                L.i(out.append(" | ").append(state).toString());
            }
        } catch (Throwable t) {
            L.d("drawer above bar: no trace (" + t + ")");
        }
    }

    private static void listsIn(View view, Class<?> list, List<View> out) {
        if (list.isInstance(view)) {
            out.add(view);
            return;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                listsIn(group.getChildAt(i), list, out);
            }
        }
    }

    /** The first view under {@code view} whose class name ends with {@code suffix}, or null. */
    private static View named(View view, String suffix) {
        if (view.getClass().getName().endsWith(suffix)) {
            return view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = named(group.getChildAt(i), suffix);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static String idOf(View view) {
        try {
            return view.getId() == View.NO_ID ? "(no id)"
                    : view.getResources().getResourceEntryName(view.getId());
        } catch (Throwable t) {
            return "#" + Integer.toHexString(view.getId());
        }
    }

    /** The canvas's save count while ZUI's focus mark is drawn clipped; -1 when not. */
    private static int sMarkSaved = -1;

    /**
     * ZUI's mark for the icon a keyboard or controller is on is a decoration of the list
     * ({@code FocusedItemDecorator.onDrawOver}), drawn after its rows and not clipped to its
     * padding as the rows are: for a row half under the search bar or the taskbar, the mark was
     * drawn whole over them. Clipped as the list clips its rows, it is cut where the row is.
     */
    private static int clipMark(ClassLoader loader) {
        Class<?> decorator = Reflect.findClass(
                "com.android.launcher3.keyboard.FocusedItemDecorator", loader);
        if (decorator == null) {
            L.w("drawer above bar: ZUI's focus mark not found - drawn as ZUI draws it");
            return 0;
        }
        return XposedBridge.hookAllMethods(decorator, "onDrawOver", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                sMarkSaved = -1;
                if (!Cfg.enabled() || !Cfg.drawerAboveBar() || param.args.length < 2
                        || !(param.args[0] instanceof Canvas)
                        || !(param.args[1] instanceof ViewGroup)) {
                    return;
                }
                ViewGroup list = (ViewGroup) param.args[1];
                if (!list.getClipToPadding()) {
                    return;
                }
                Canvas canvas = (Canvas) param.args[0];
                sMarkSaved = canvas.save();
                canvas.clipRect(list.getPaddingLeft(), list.getPaddingTop(),
                        list.getWidth() - list.getPaddingRight(),
                        list.getHeight() - list.getPaddingBottom());
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (sMarkSaved >= 0 && param.args[0] instanceof Canvas) {
                    ((Canvas) param.args[0]).restoreToCount(sMarkSaved);
                }
                sMarkSaved = -1;
            }
        }).size();
    }

    private static int clipIn(View view, Class<?> list) {
        if (list.isInstance(view)) {
            ((ViewGroup) view).setClipToPadding(true);
            CLIPPED.add(view);
            return 1;
        }
        int clipped = 0;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                clipped += clipIn(group.getChildAt(i), list);
            }
        }
        return clipped;
    }
}
