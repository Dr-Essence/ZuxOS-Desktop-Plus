# ZUI notes

What ZUI's own apps do, read from the owner's firmware (decompiled 2026-10-09). Read this before
hooking anything of ZUI's. It records facts - class roles, settings keys, behaviour - never ZUI's
code; the decompiled sources stay outside the repo.

**Where the firmware is:** the owner's private repo `Dr-Essence/Test` (`Tiimoo-debug/Test` before
the owner's GitHub rename on 2026-10-20). Its releases (tags `Test` and `Test1`) hold the APKs and
jars as pulled from the tablet - ZUX Home is `default.apk` - and its
`decompiled/` folder holds each one decompiled with jadx 1.5.1 (sources and text resources,
2026-10-18). A new session clones that repo (or downloads a release asset through the GitHub API
with the session's token) instead of asking the owner. It stays private: nothing of it is ever
copied into this public repository.

## The apps

| APK | Package | Version | What it is |
|-----|---------|---------|------------|
| ZUX Home | `com.zui.launcher` | 18.2.0.0375 | `NormalLauncher`, `DrawerLauncher` (tablet), `CustomModeLauncher` (tablet desktop mode), `SecondaryDisplayLauncher` + the `...Dp` classes (monitor), `tianjiao.LearningLauncher`, quickstep recents. Every probe so far was taken here. |
| Work Launcher | `com.zui.desktoplauncher` | 18.0.0.0178 | A second, complete Launcher3 fork in `/system/priv-app/ZuiLauncherPC`: `workmode.WorkLauncher`, its own `DrawerLauncher` / `NormalLauncher` / `SecondaryDisplayLauncher`, `workmode.pcallapps.PcAllAppsActivity`, `WorkSearchService`, its own quickstep (`com.zui.quickstep.*`). Always running. **The module does not load into it.** |
| ZUX Performance Service | `com.zui.pp` | 3.1.4.4 | Runs as the system uid. ZUI's heat, refresh-rate and app-killing policy (below). |
| Game Assistant | `com.zui.game.service` | 2.3.0.4834 | Game profiles, its thermal and game-mode switches (below). |
| SystemUI | `com.android.systemui` | 16 | Window decorations and menus, the WM shell, and work mode's own bar (below). Decompiled in full. |
| HomeSettings | `com.zui.homesettings` | 18.1.0.0054 | Fonts and app badges only - nothing about the desktop. |
| "Android System" | `android` (framework-res) | 16 | Resources only, no code. |
| System server | `services.jar` | 16 | The system's own code, with ZUI's additions: app killing, window placement, refresh-rate boosts (below). |
| Framework | `framework.jar` | 16 | The API side: `IActivityManager` with ZUI's whitelist calls, `com.lgsi.config.LgsiFeatures` (ZUI's feature switches), `OvFreeformManager`, `OVDesktopManager`. |

## Which mode is on: three settings, exact

All three are `Settings.System` integers, 1 for on. ZUI reads them itself; they are the exact
answer to "which mode is this", where the module has been inferring it from views.

| Key | On means | Read by |
|-----|----------|---------|
| `zui_ov_desktop_mode` | The tablet's desktop mode: ZUX Home's `CustomModeLauncher`, the bar with the search box | `com.zui.launcher.utils.ZuiDesktopModeManager` (observes it), `utils.TaskbarUtilities` |
| `zui_dp_display_pc_mode` | The desktop on the external display ("DP mode"): ZUX Home's `SecondaryDisplayLauncher` and `...Dp` classes | `com.zui.launcher.dpmode.DpModeManager` (`ZUI_DP_MODE_NAME`), `Utilities.isInDpMode` |
| `zui_pc_mode` | **Work mode** (ZUI calls it PC mode): Work Launcher's `com.zui.desktoplauncher/.workmode.WorkLauncher` becomes the home | Work Launcher's `Utilities`, `PcAllAppsManager`; ZUX Home's `Utilities.SYSTEM_WORK_MODE` and `OverviewComponentObserver` |

- ZUX Home's `OverviewComponentObserver` knows Work Launcher's `WorkLauncher` as a possible
  default home and stops treating itself as the recents target when it is.
- Work Launcher returns to its normal home when both `zui_pc_mode` and `zui_dp_display_pc_mode`
  are 0.
- Also seen in the code: `force_desktop_mode_on_external_displays`,
  `freeform_active_in_desktop_mode`, `desktop_mode_visible_tasks`, `close_button_from_pcmode`.

**For the module:** `TaskbarScope` tells the tablet's desktop mode from its bar by the search box;
`zui_ov_desktop_mode` says it exactly. Work mode is a fourth mode the module does not cover.

## Work mode is ZUI's PC mode

Read from the strings in SystemUI's code and in framework-res; SystemUI's code itself is not read
yet.

- **What it is:** a full-screen mode on the tablet's own screen. framework-res names its home
  (`config_pcmode_launcher_package` / `config_pcmode_launcher_class`): Work Launcher's
  `WorkLauncher`. SystemUI replaces the bar with its own (`pcmode.nav.WorkNavLayout`,
  `NavigationBarViewPcMode`): pinned apps plus Wi-Fi, volume, notification and search icons.
  Window decorations are SystemUI's own too (`OvPcMode`, the `decor_*_pcmode` buttons). None of
  it is ZUX Home, so none of the module's hooks apply.
- **Ways in:** a PC-mode quick-settings tile (`qPCModeTileProvider`), a Settings page
  (`com.zui.settings.PC_MODE_SETTINGS`), attaching a keyboard (`enter_work_mode_from_keyboard`,
  `startPcModeByInputKeyguard`), and the broadcast `com.zui.intent.action.SWITCH_PC_MODE`.
- **What turns it off:** `zui_pcmode_not_support`, `persist.sys.csdk.disallowSetPcMode`, and
  ZUI's "OV" desktop features all disabled ("pcMode can not use"). Other keys:
  `zui_pc_mode_switch`, `zui_pc_mode_trigger`, `zui_pcmode_cannot_switch`, `zui_test_pcmode`,
  `zux_pcmode_ui_style`, `current_pc_mode_state`, `persist.sys.zui.pcmode`.
- **Old or current:** "PC mode" is ZUI's name from before ZUX, but Work Launcher is version 18.0
  next to ZUX Home's 18.2, so it is maintained. Whether this tablet offers it is open: the probe
  reads the keys above.
- **Not PC mode:** SystemUI's `WorkModeTile` is AOSP's work-profile tile.

## Heat and app killing: ZUX Performance Service (`com.zui.pp`)

- **Overheat cleaning** (`com.zui.power.overheat.OverHeatCleanService`): when the temperature
  passes the config's start temperature, apps on its clean list are **force-stopped**
  (`ActivityManager.forceStopPackage`), some at once and some after a notification. Spared: the
  one "top" package (`SystemInterface.TOP_PACKAGE`, ZUX Home by default, then the foreground
  app), apps with a foreground service, apps used within the last `bgTime`, games under game mode,
  and the overheat whitelist.
- **Stubborn cleaning** (`StubbornCleanService`): the same force-stop for apps it marks as
  stubborn (high background power), with the same exemptions.
- **Config**: `system/etc/zuipp_powercfg.xml` (`SystemInterface.SYS_CONFIG_POWER_CFG`) holds
  `startCleanTemp`, `cancelCleanTemp`, `timeInterval`, `bgTime`, `cycle`, `bigPower` and the
  overheat whitelist. The probe reads it.
- **For #12 (apps on the monitor are never closed):** an app on the monitor is not the "top"
  package, so overheat and stubborn cleaning can force-stop it. The disable-don't-fight route is
  to put the monitor's apps into what these cleaners already spare - decided once the config is
  read.
- **Refresh rate** (`com.zui.performance.refreshratecenter.RefreshRateManager`): rates are
  votes with priorities - settings, app requests, games, game power-save, battery, and a
  full-screen state (`Settings.Global key_top_full_screen_state`) that votes 60 Hz - kept in
  `pp.refreshrate.db`, alongside `peak_refresh_rate`.
- **Thermal** (`com.zui.performance.thermalcenter`): policies as code, through the thermal HAL,
  through perf locks and through the vendor thermal engine.

## App killing inside the system (`services.jar`)

Each of these runs only when ZUI's switch for it (`com.lgsi.config.LgsiFeatures`) is on for this
firmware; the probe lists them.

- **Memory cleaner** (`com.android.server.am.ZuiMemoryCleaner`, switch `ZuiMemoryAcceleration`):
  on memory pressure reported by lmkd, it force-stops whole packages or kills processes, lowest
  importance first. A package is skipped if **any** of its processes is more important than the
  config's minimum adj (`/system/etc/ZuiMemCleanerConfig.xml`, picked by RAM size), so holding a
  monitor app's adj low - what the module's system keep-alive does - keeps it out. Also skipped:
  the permanent list (`/data/system/zui/zui_zmc_whitelist` plus the config's), Lenovo's
  performance center list (`content://com.lenovo.performancecenter.provider.querywhitelist/...`),
  and the most-used apps (`ZuiAppPersistenceRanking`, `/system/etc/zui_app_ranking_config.xml`).
  Its kills carry the reason `ZuiMemoryCleaner[...]`.
- **Kill whitelists, ZUI's own API:** `IActivityManager.addZmcLmkWhiteList(packages, type)`,
  `removeZmcLmkWhiteList`, `getZmcLmkWhiteList` - type `"1"` is lmkd's list
  (`/data/system/zui/zui_lmkd_whitelist`, switch `ZuiLmkWhiteList`), `"2"` the memory cleaner's
  (switch `ZuiMemoryAcceleration`). No permission check in the stub or the service. This is the
  disable-don't-fight route for #12: ask ZUI itself to spare the monitor's apps, and take them off
  again when their window closes. Read in full on 2026-10-09:
  - lmkd's add appends to its file and then tells lmkd (`ProcessList.updateLmkWhitelist`, lmkd
    command 101); remove rewrites the file without them and tells lmkd again. Add **deletes from
    the list it is given** the names already on file, so a caller passes a copy. Its get returns
    null, not an empty list, until the file exists.
  - The memory cleaner's add and remove change its permanent list in memory, which also holds the
    config's `PermanentPackageName` entries; its get shows only the file. So a caller must read
    the config too, or it may take one of ZUI's own off.
  - The module uses both from 1.0.165 (`hook/KeepAlive`): it adds only names on neither list,
    records what it added in the launcher's own `zux_keep_alive` preferences, and removes only
    those.
- **Fixed importance per app** (`ZuiAdjCustomize`, `/system/etc/adj_customize_config.xml`): the
  oom adjuster gives listed packages a computed adj.
- `ZuiDesktopKeepLiveUtil` is misnamed: it places new desktop windows so they do not cover each
  other, nothing to do with keeping apps alive.
- SystemUI's `ZuiDesktopModeKeepAlived` decides, on entering ZUI's desktop mode, which windows
  turn into floating ones and which tasks are killed (`ZuiMemoryCleaner_PcMode`).

## Refresh rate inside the system

With `ZuiAutoRefreshRate` on, `DisplayPolicy` asks the power HAL for a boost (ids 106, 107, 201)
on every touch-down and fling, and on touches of `DrawerLauncher` and a few listed apps.
`ZuiAutoRefreshRateForVideo` picks other boosts while video plays. What each boost does is the
vendor power HAL's, not in these jars.

## Maximize: what ZUI's own window button does (SystemUI's WM shell)

- **Tablet desktop mode on** (the system sets it from `zui_ov_desktop_mode`, also
  `persist.sys.zui.ovdesktop`; SystemUI holds it in one flag for every display): the button turns
  a floating window into a **full-screen task** (`DesktopTasksController.moveToFullscreen`), or
  shows a toast when the app does not allow it; on a full-screen task it goes back to floating.
  The module's Maximize on the tablet does the same.
- **On the monitor, as the device does it** (1.0.166's system trace, 2026-10-10; the monitor's
  desktop on, `zui_dp_display_pc_mode=1`, tablet desktop mode off): the button also makes the
  window **full screen**. SystemUI starts a transition of type **1106** (Android's "leave desktop
  mode by the window's button") that sets windowing mode full screen, empty bounds, not always on
  top, and moves it in front; the window then covers the whole display (0,0-2560,1440). Restore
  starts type **1101** ("enter desktop mode by the window's button"): windowing mode undefined,
  which a desktop display makes floating again, at the bounds it had, in front.
- **What the code also has, but the device did not run:** a toggle that keeps the window
  floating at the display's **stable bounds** (`DesktopModeUtils.calculateMaximizeBounds`), with
  the old bounds kept for restore. Stable bounds are the display minus the cutout, minus the
  status bar at the top, and minus max(navigation-bar inset, a fixed bar height) at the bottom.
  An app that cannot resize keeps its aspect ratio, as large as fits, centred, its title bar not
  counted in the ratio (`maximizeSizeGivenAspectRatio`; jadx's plain output of it is wrong, the
  raw instructions match Android's source). A window counts as maximised when its bounds are the
  stable bounds, or for an app that cannot resize, when it has their full width or height
  (`isTaskMaximized`); restore puts back the size it remembered, or, for a window it never saw
  before, 3/4 of the display each way, centred (`calculateDefaultDesktopTaskBounds`). 1.0.165
  shipped this (`logic/WindowMath`); from 1.0.167 it is only the fallback when the system refuses
  the transition.
- The launcher's desktop interface (`IDesktopMode`) has no maximize or full-screen call (it has
  `moveTaskToDesktop` and launch and show calls). So from 1.0.167 the module's Maximize on the
  monitor starts the same two transitions itself (`WindowOrganizer.startNewTransition`); its
  menus call the way back "Floating" (1.0.169). SystemUI
  follows them like its own: its request handler (`DesktopTasksController.handleRequest`, read
  from the raw instructions) only steps in for "open" and "to front" transitions and lets others
  pass as they are. 1.0.133 instead applied the change directly (`applyTransaction`), which
  SystemUI did not follow, and its window menu then opened on the tablet.
- **The window menu ("…")** is `OvHandleMenu`. It opens on the display of the window
  decoration's own copy of the task (`mTaskInfo.getDisplayId()`), not where the task is now. A
  menu on the wrong screen means SystemUI's copy had the wrong display.
- SystemUI logs each decoration relayout with that display - tag `OVC`, "WindowDecoration
  pre_relayout taskId:… displayId:…" (`android.util.OvcLog.i`) - **only while its debug switch
  is on**: `OvcLog.isDebuggable()`, which is `Log.isLoggable("OVC", DEBUG)`, so the property
  `log.tag.OVC`. It is off on this device, which is why the probe's section came back empty on
  1.0.166. `setprop log.tag.OVC D` (root, until reboot) turns it on.

## Full screen on the monitor: the bar, the window menu, the title bar (read 2026-11-22)

What Full screen (0.0.305) stands on. ZUX Home 18.2.0.0375, System UI 16.

- **ZUI's game mode on a bar.** `TaskbarActivityContext.enterGameMode()` sets
  `TaskbarInsetsController.gameMode` and re-applies the window's insets
  (`onTaskbarOrBubblebarWindowHeightOrInsetsChanged`). In `k()`, the navigation-bar inset a bar
  reports to apps is then 1 px (`IMEERSIVE_NAVR_INSETS`), so apps lay out to the screen's edge.
  `exitGameMode()` clears the flag but does not re-apply, so the caller re-applies. Nothing in ZUX
  Home calls either, and each bar has its own, so the monitor's bar can be in game mode alone.
  Tappable and gesture insets are not changed.
- **No usable stash on the monitor.** In DP mode `TaskbarStashController` takes the bar as
  stashed only with `FLAG_STASHED_IN_TASKBAR_ALL_APPS` (32), and stashing then only fades the
  icons (`getTaskbarIconAlphaDp`). `forceHideTaskbar` (`FLAG_STASHED_IN_APP_FORCE_HIDE_ZUI`) does
  nothing there. ZUI's only full hide of the monitor's bar is
  `TaskbarDragLayerController.updateSysuiStateFlags_dp`, which sets the drag layer `GONE` for the
  lock screen and shade states. That hides the whole window, so it can feel no pointer.
- **The monitor's bar window** is the drag layer itself (`TaskbarActivityContext` adds
  `mDragLayer` to the window manager). A window's root is not moved for input by its own
  translation, only for drawing, so the bar's views keep their touch places while it is slid
  away. Its touchable region is ZUI's, set in `TaskbarInsetsController.updateInsetsTouchability`
  on every traversal.
- **The window menu's size** is worked out in `OvHandleMenu`'s constructor:
  - its second group is `ovc_wd_handle_menu_group2_item_height_pad` per row (smart connect when
    on, replace app for a split);
  - when it has any rows, it adds two `ovc_wd_handle_menu_group2_empty_bar_height_pad` and the
    `ovc_wd_handle_menu_groups_space_pad` above it;
  - plus twice the reserved space for the window.
  - On the monitor (`OvcWinDecorUtils.isOnExtensionDisplay`), the first group has 4 buttons, not
    5, because split screen is hidden.
- **The window menu's build.** `DesktopModeWindowDecoration.ovOnAssistContentReceived` builds
  the view (`OvHandleMenu.HandleMenuView`, layout `ov_desktop_mode_window_decor_handle_menu_pad`)
  with those sizes. It binds the first group's buttons and shows the second group's rows. A row
  is shown by setting `ovc_handle_menu_group2_layout`, `..._select_bg` and both empty bars
  visible. Clicks go through `DesktopModeWindowDecorViewModel.DesktopModeTouchEventListener`, by
  view id. `closeHandleMenu()` closes it with ZUI's animation.
  - With `OV_MULTI_WINDOWS_HANDLE_MENU_ENABLED`, ZUI uses `OvMultiWindowsHandleMenu` instead.
    Its row layout is `ov_desktop_mode_window_decor_handle_menu_pad_group_two`, with the same
    row as the pad layout's.
- **ZUI's fullscreen button** in that menu calls `DesktopTasksController.moveToFullscreen` for a
  floating window, then `OvfDc.ZOV106`. For a split it sends `OneModeManager` route 0. For a
  window already full screen it only shakes it.
- **A full-screen window's title bar** shows only while the decoration's `mIsStatusBarVisible`
  is set (`relayout` → `updateRelayoutParams`). `OvCaptionBarObserver.mInstance` holds the view
  model (`mDesktopModeWindowDecorViewModel`). On unlock, ZUI relays out every visible decoration
  with `relayout(mTaskInfo, mHasGlobalFocus, mExclusionRegion)`.
  - Whether a shown full-screen title bar takes room from the app: in
    `updateRelayoutParams`, `mIsInsetSource = !(z11 || z5) || ...`, and then, with
    `OvcPcModeUtils.isInZuiDesktopModeStatus()` and a full-screen window,
    `mIsInsetSource = false`. So in ZUI's desktop mode a full-screen window's title bar floats
    over the app, in the status bar's strip. `WindowDecoration.updateCaptionInsets` adds the
    caption inset (`captionBar`, and `mandatorySystemGestures`) only when the title bar is shown
    and `mIsInsetSource` is set. A full-screen window's inset is not kept across relayouts
    (`mIsNotRemoveOvCaptionSource` is for floating and split windows only), but it is not taken
    off either while the decision stands. 0.0.306 sets it on the monitor without a status bar;
    the trace logs whether it applied (`mWindowDecorationInsets`).
- **How the system lays a window out** (`services.jar`, `framework.jar`):
  `DisplayPolicy.layoutWindowLw(WindowState, WindowState, DisplayFrames)` calls
  `WindowLayout.computeFrames(attrs.forRotation(rotation), win.getInsetsState(), ...,
  win.getBounds(), ...)`. That takes the frame in from the bounds by
  `state.calculateInsets(bounds, attrs.getFitInsetsTypes(),
  attrs.isFitInsetsIgnoringVisibility())` on the sides `getFitInsetsSides()` names. An
  edge-to-edge app fits none, so its frame runs under the taskbar. `WindowManager.LayoutParams`
  keeps the types in `mFitInsetsTypes` (`setFitInsetsTypes` also sets a private flag);
  `WindowState.mAttrs` is public final.
- **The keyboard's window** (`framework.jar`, read 2026-11-22). `InputMethodService.onCreate`
  makes it type 2011, height wrap, gravity bottom, fit types status and navigation bars, fit
  sides all but the bottom (`Side.all() & ~BOTTOM`): it reaches the screen's edge, and its
  window's padding (`decorFitsSystemWindows`) kept the keys above the bar. A keyboard that
  targets SDK 35 or later has edge to edge forced on it (`PhoneWindow.isEdgeToEdgeEnforced`,
  in `generateLayout`; ZUI's own opt-outs, `PhoneWindowDelegate.forceDisalbeE2e` and
  `MotoDisplayPolicyManager.isOptOutEdgeToEdgeEnforced`, are off), and `setDecorFitsSystemWindows`
  is then ignored. HeliBoard (SDK 37) adds no padding of its own (`InputView`, `KeyboardSwitcher`,
  `updateSoftInputWindowLayoutParameters`: no insets listener), so its strip and bottom row lay
  under the taskbar, whose window is above the keyboard's. ZUI tells the keyboard window the
  bar's size through an override for type 2011 on its providers
  (`TaskbarInsetsController.k()`): `taskbar_ime_size`, 60 dp, as tall as `taskbar_size`, in
  three-button navigation, kept in game mode, where apps are told 1 px. A keyboard's height to
  an app is its frame inside the app's (`InsetsSource.calculateInsets`, IME case: the
  intersection's height). 0.0.307 had the keyboard fit the bottom in the system only, and it fell
  back under the bar after a while: a window also works out its own frame on the app side
  (`ViewRootImpl`: `WindowLayout.computeFrames` from its own attributes, then `relayoutAsync`)
  and keeps the one it worked out. 0.0.308 changes the attributes in HeliBoard itself
  (`HeliWindow`), and in game mode has ZUX Home give the type-2011 override the size apps get.
- **Which screen a launch goes to with the monitor's desktop on** (`services.jar`, read
  2026-11-22). `ActivityStarter.resolveReusableTask`, under
  `OVDesktopController.isUnderExternalDisplayDesktopMode()`, reads the screen the system has
  focused (`getTopFocusedDisplayContent()`): focus on the tablet and the app's task on the
  monitor, it removes that task ("do not use extenddisplay task", unless the focus is ZUI's
  touchpad) and starts a new one; focus on the monitor and the task on the tablet, it removes
  the tablet's ("do not use paddisplay task"). `startActivityInner` logs the chosen screen
  ("gotoDisplayId:", from `mPreferredTaskDisplayArea`) and can abort (`return 102`) for an app
  ZUI does not allow in that mode (a toast). A launch from no window (the shell, a
  notification) goes to the focused screen. The focus moves with a key aimed at a screen
  (`PhoneWindowManager.interceptKeyBeforeQueueing`: "Attempting to move non-focused display")
  and with a touch on a window that can take focus (`onPointerDownOutsideFocusLocked`); a touch
  on the taskbar, whose window takes none, leaves it where it was - so ZUI's own Back and Home on
  the tablet's bar acted on the monitor after the monitor was used.
- **Taps that ZUI's taskbar drops** (ZUX Home, read 2026-11-22). A drawer app (`a1`) or a folder
  app (`Z0`) tapped on the tablet's bar goes to `TaskbarActivityContext.launchFromTaskbar(
  RecentsView, View, List)`; outside ZUI's desktop mode (`isInDesktopMode`, its field `Y`) and
  with no app in front it launches through the recents view (`n1`), and with none returns at
  once ("launchFromOverviewTaskbar, force return"); with an app in front it calls `m1`, which
  launches through `w1` (startItemInfoActivity: a plain `startActivity` with the bar's display)
  only with a recents view, desktop mode or `ENABLE_TASKBAR_CONNECTED_DISPLAYS`. The recents view
  comes from the bar's UI controller; when the activity holding it is destroyed, `TaskbarManager`
  sets `TaskbarUIController.DEFAULT`, whose `getRecentsView()` is null. With the monitor
  connected the taps first pass `DpItemClickHelper.processClickItemInNormal`, which asks to
  restart an app already running on the monitor ("dpmode_restart_app"), else goes on.
- **ZUI's "two high-performance apps" prompt** (`services.jar`, read 2026-11-22).
  `ActivityStartInterceptor.intercept` first calls `interceptGameTipIfNeeded`: when
  `OvGameTipDialogManager.canShowOvGameDialog(package, display area)` says so - a game (ZUI's
  compat list) opened while another visible app is also flagged, once per pair, persisted - the
  start becomes SystemUI's `SHOW_OV_GAME_TIP` ("Opening %1$s and %2$s, two high-performance
  apps, at the same time may cause your device to lag or overheat. Do you want to continue?").
  Continue sends the original intent with `setGameTipConfirmed(true)` and windowing mode 5
  (`createGameIntentSenderForOriginalIntent`), unless in split: the app opens floating.
- **ZUI's "Association Launch App Prompt"** (`services.jar`, read 2026-11-23).
  `ActivityTaskManagerService.startActivityAsUser`, while `mAutorunEnabled`, returns 102 when
  `ZuiWmAutoRunManager.isAllowRelativeStart(...)` says no. That passes test mode, no white list
  or Security Center not ready, a white-listed target (`ZuiSecurityManager.getAutorunWhiteList`),
  a system app on either side, the default home app as caller, and a self-start; otherwise it
  reads `ZuiSecurityManager.getRelativeAppStatus(caller, target)` (a call to Security Center,
  1 on any failure): 1 allowed; 0 ask - `notifyRelativeStarted(..., 0)`, then on its
  "AutoRunAlertWindow" thread a `MessageDialog` on the window manager's UI context
  (framework-res `auto_run_title`, `auto_run_alert_message`), returning false and starting the
  intent itself on Allow; 2 denied - its blocked alert. `ZuiAmAutoRunManager.isAllowStart` reads
  the same status for process starts by services and broadcasts (0 allowed only from the app in
  front). 0.0.309 reads 0 as 1 inside `isAllowRelativeStart` only.
- **Title bars on each screen** (SystemUI, read 2026-11-23). `DesktopModeWindowDecoration.updateRelayoutParams`
  picks the layout: PC mode `pcmode_window_decor`, ZUI's tablet desktop mode
  `zui_desktop_window_decor(_freeform)` (both through `OvcPcModeUtils.getLayoutResId`, -1 in any
  other mode), otherwise in ZUI's normal mode the pill `ov_desktop_mode_window_decor_pad` - the
  tablet and the monitor alike. `relayout` builds the holder by that id and throws "Unexpected
  layout resource id" for a ZUI layout outside its mode; `OvPcModeAppControlsWindowDecorationViewHolder`
  makes its maximise button (`ZuiDesktopModeMaximizeButtonView`) only in tablet desktop mode and
  uses it in `bindData` otherwise. The pill bar's "…" menu items are view ids on the bar's own
  click listener (`DesktopModeTouchEventListener.onClick` → `OvDesktopModeWindowDecorViewModelInjector`):
  `ovc_wd_handle_menu_item_minimize` (`minimizeTask`), `_fullscreen` (floating → `moveToFullscreen`),
  `_freeform` (maximised → `onToDesktop`), `_close` (`onDesktopWindowClose`, the task closed); a
  disabled item gives ZUI's "not supported" toast. A maximised window's pill bar is the pill's width
  (`ov_window_decor_caption_bar_width_pad`), a floating one's the window's (width id 0). Its touches
  are limited to its occluding elements when the app asks for a see-through caption bar
  (`mLimitTouchRegionToSystemAreas`). 0.0.311 adds the three items as buttons on the monitor's bars.
  On the monitor (`OvcPcModeUtils.isOperationInExtendDisplay`) a click on the bar itself never
  opens the menu ("click consumed in extenddisplay"); a double-click maximises or restores. Only
  the pill (`caption_handle`) opens it. 0.0.312 hides the pill where the buttons are.
  A title bar's touches are limited to its occluding elements (`calculateLimitedTouchableRegion`,
  the rest given to the app) when the app asks for a see-through caption bar
  (`isTransparentCaptionBarAppearance`, `ENABLE_ACCESSIBLE_CUSTOM_HEADERS`) - Claude does.
  `RelayoutParams.OccludingCaptionElement` has no constructor at all in this build: its empty one
  was folded away when SystemUI was compiled, and ZUI's `new` calls `Object.<init>` (0.0.314
  allocates one with `Unsafe.allocateInstance`). The elements are also the title bar's controls
  reported to the app (`WindowInsets.getBoundingRects(captionBar)`), which Chrome keeps its tab
  strip clear of. An app that asks for a see-through title bar still draws under it, inset source
  or not; ZUI keeps an app out from under its bar with `RelayoutParams.mShouldSetAppBounds`
  (`WindowDecorationInsets.update` → `setAppBounds`, the bounds starting below the bar; given
  back in `remove` and `resetAppBoundsIfNeeded`), which 0.0.315 sets for such apps maximised. ZUI's resize corners reach `ovf_cornerSize_Inner` (22 dp) into a window
  (`DragResizeWindowGeometry.OvfTaskCorners`). A hidden title bar comes back with the status bar
  (`DisplayPolicy.onMouseHoverAtTop` → `mOnSwipeFromTop` after 500 ms → `requestTransientBars`),
  which the monitor no longer has.
- **The taskbar's drawer: how it opens** (ZUX Home, read 2026-11-23). Every way in - ZUI's
  all-apps button (`TaskbarViewCallbacks` → `uiController.toggleAllApps(false)`), the Windows key
  (`TaskbarManager.toggleAllAppsSearch` → `toggleAllApps(true)`), our start button and a
  controller's Home - ends at `TaskbarAllAppsController.toggle()` or `toggleSearch()`, then `e`,
  then `d`, which asks `TaskbarOverlayController.requestWindow` for its window: type 2038, titled
  "Taskbar Overlay", focusable. `init(…, true)` reopens it after a rebuild through `c`.
  0.0.310 brings our slid-away bar back before `toggle`/`toggleSearch` open it.
- **Who shows the taskbar while another window has the focus** (`services.jar`, read
  2026-11-23). The window holding the navigation bar decides whether it shows
  (`InsetsPolicy.updateBarControlTarget` → `getNavControlTarget` → `getNavControlTargetInner`,
  ZUI's `_ov` variant when `OvcFeatureFlags.enableOvStatusBar()`). In order: a visible keyboard
  (a showing holder), a transient show, the shade or the bar's own window, forced shown,
  forced transient, forced hidden; then, when the focused window cannot be a full-screen app
  window (`canBeTopFullscreenOpaqueWindow`: type 1-99, full screen, not transparent, not in
  multi-window) and the top full-screen app hides the bar (`DisplayPolicy.topAppHidesSystemBar`),
  the bar goes to that app - so a drawer or panel over a game that hides the bars comes without
  the bar. Only the notification shade is let off. A swipe from the edge, or the pointer resting
  on it for 500 ms (`onMouseHoverAtBottom` → `mOnSwipeFromBottom`), calls
  `DisplayPolicy.requestTransientBars` → `InsetsPolicy.showTransient`, which hands the bar to
  `mShowingTransientControlTarget` (requests the bars shown); `updateBarControlTarget` then gives
  the app a stand-in (`mFakeNavControlTarget`) so it is not laid out again. 0.0.310 gives the bar
  to that holder in the "top app hides it" branch while a ZUX Home overlay window has the focus.
- **ZUI's memory of each app's window** (`services.jar`, read 2026-11-22).
  `Task.saveLaunchingStateIfNeeded` (leaf task, has been visible, mode 1 or 5, a freeform
  display area or ZUI's desktop or PC mode) calls `LaunchParamsPersister.saveTask`, which keeps
  per app three slots: 0 the tablet, 1 PC mode or the monitor's desktop, 2 ZUI's tablet desktop
  mode - mode, `mLastNonFullscreenBounds` (or ZUI's scaled bounds), display - unless
  `OVDesktopController.canSaveTaskLaunchParam` refuses. `getLaunchParams` hands the slot back at
  the next launch. Only `clearLaunchParamsForPackages` (by the task permission) removes a record;
  a force stop does not. `getLaunchParams` looks a new task up by the launch's
  `mActivityComponent` - an alias's own name - while `saveTask` keeps it under the task's
  `realActivity`, the alias's target; and on the monitor's desktop it hands nothing back
  ("ZuiDesktop: outParams reset") when the screen the record was kept on is not the one in focus
  (unless the focus is ZUI's touchpad).
- **Permissions both sides hold:** `STATUS_BAR_SERVICE` (signature). SystemUI also holds
  `INJECT_EVENTS`, `MONITOR_INPUT` and `MANAGE_ACTIVITY_TASKS`. ZUX Home also holds
  `START_TASKS_FROM_RECENTS`, `MANAGE_ACTIVITY_TASKS` and `MONITOR_INPUT`.
- **The system's mouse at a screen's edge.** The owner's log (2026-11-22) has ZUI's own lines
  from `SystemGestures`: "onMouseHover has been Callbacks" and "WindowManager: onMouseHover, touch
  interaction!". Not read yet. The bar does not depend on them.

## Folders and menus in ZUI's drawers (read 2026-10-10)

- `OptionsPopupView.show(ActivityContext, RectF, List<OptionItem>, boolean)` is ZUI's popup with any
  items: each `OptionItem(CharSequence, Drawable, EventEnum, OnLongClickListener)` becomes a
  `system_shortcut` row - the same rows as ZUI's folder menu (`SystemShortcut.SwitchFolder`
  "Enlarge folder", the rename shortcut "Rename"). `ActivityContext.lookupContext(context)` gives
  the drawer's own activity context, Launcher or the taskbar overlay. `hook/ZuiMenu.show` uses it
  for our menus on the tablet. Over the taskbar, the bar's window only grows for a popup through
  `BaseTaskbarContext.onPopupVisibilityChanged(true)`; it is given back with `false` on close.
- ZUI's folder panel is the drawable `round_rect_folder`: `?attr/folder_fill_color` (`#fae5e5e5`),
  a `folder_border_color` stroke, corner `bg_round_rect_radius_folder`. Tablet folders use it.
- `FolderIcon.inflateFolderAndIcon(layout, ActivityContext, parent, FolderInfo)` builds ZUI's real
  folder for any activity context; ZUI's taskbar already hosts real folders (`TaskbarView`
  implements `FolderIcon.FolderIconParent`).
- A pressed icon's picture shrinks to 0.8 inside its drawable (`FastBitmapDrawable.onStateChange`).
  On touch down `BubbleTextView` holds itself pressed (`setStayPressed(true)`), and only ZUI's own
  handlers let go: `ItemClickHandler` (`setStayPressed(false)`, `resetIconScale()`), a hold that
  opens a popup without a drag (`clearPressedBackground()`, in `LauncherCustom.skipHotseatDrag`
  and `ZuiNavOverlayContext.onIconLongClick`), a drag (`prepareDrawDragView`). A rebuilt icon
  starts at its view's pressed state (`initState`), so an icon never let go is small for good.
  Every tap, hold or drag we take from ZUI calls `hook/IconPress.release`, the same calls.
- ZUI's app popup (`PopupContainerWithArrow`) puts deep shortcuts on top and its system shortcuts
  below, as an icon strip or as `deep_shortcut` rows (`addSystemShortcutsIconsOnly`).
  Every app popup - drawers, home, taskbar - goes through
  `ZuiPopupContainerWithArrow.populateAndShowRowsZui(view, deepCount, notifications, shortcuts)`:
  one shortcut is a row, more are an icon strip (`system_shortcut_icon_only_zui`, label as
  tooltip), more than five a 2x5 grid. `RemoteActionShortcut(RemoteAction, target, info, view)`
  is Launcher3's shortcut for outside actions (Wellbeing's); our actions join the list as those
  (`hook/taskbar/ZuiAppRows`). ZUI's shortcut icons are filled with `ic_system_shortcut_solid`
  (#666666, night #99fafafa); its own icons for ours: `ic_pin_zui`, `ic_unpin`,
  `desktop_mode_ic_taskbar_menu_new_window`, `ic_close_option`.
- ZUI's `Folder` runs outside `Launcher` too: `LauncherDelegate.d(context)` gives the taskbar a
  delegate (`LauncherDelegate.b`) with no drag (`h()` false) and the model's own writer.
  `FolderIcon.inflateFolderAndIcon(layout, ctx, parent, FolderInfo)` builds icon and folder; ZUI's
  taskbar opens one with `folder.animateOpen()` after making its window full screen
  (`TaskbarActivityContext.expandFolder` / `x0`, which also closes the drawer), `Launcher` with
  `ItemClickHandler.onClickFolderIcon`. A folder writes through `ModelWriter` only: positions on
  `bind` (`updateItemLocationsInDatabaseBatch` -> `moveItemsInDatabase`), its name
  (`FolderInfo.setTitle` -> `updateItemInDatabase`), moves and removals. `Folder.onLongClick` drags
  only when `LauncherDelegate.h()` allows. `FolderIcon` only needs `ShortcutAndWidgetContainer` /
  `CellLayout` parents for drag-over and resize, not to open or close.
- A folder's motion (`FolderAnimationManager.getAnimator`) is chosen by where it is: the bar
  (`TaskbarActivityContext` -> `getZuiTbFolderAnimator`) or else the home screen
  (`getZuiFolderAnimator`, which needs `Launcher` - null in the taskbar's drawer, a crash on
  close). `getAnimatorZui` checks `isFromLauncher()` and `instanceof TaskbarActivityContext` at
  each step; it is what our folders in the taskbar drawer use.
- In the taskbar's drawer (`TaskbarOverlayContext`) `showPopupMenuForIcon` does nothing (the
  `BaseTaskbarContext` default); ZUI shows a drawer icon's menu with
  `onClickIconWithRightMouse(view)`, which goes to the bar's `showPopupMenuForIcon`.
- The bar's `showPopupMenuForIcon(view)` makes the window full screen and posts
  `TaskbarPopupController.showForIcon(view)`, which reads the view's tag as an `ItemInfo`; the
  bar's own apps are an `AppInfo[]` on `TaskbarPopupController` (`setApps`).
- Outside `Launcher` ZUI's folder delegate (`LauncherDelegate$b`) answers no `Launcher` (`e()`),
  so a folder in the taskbar's drawer gets ZUI's context-checking motion; given ZUI's tablet
  Launcher (`Launcher.ACTIVITY_TRACKER.getCreatedContext()`, as `expandFolder` reads it) it is
  drawn and moves as in ZUX Home's drawer, its Launcher-only effects still behind
  `isFromLauncher()` (the folder's own context).
- The home motion (`getZuiFolderAnimator`) scales the stand-in apps (`w()` -> `B()`) by
  `Workspace.getNewScaleFolder()` (the workspace's state scale, about 0.89 while the taskbar
  drawer is up) from the icon to their place, and at its end (`a.onAnimationEnd`) scales the
  folder by the same only when `isFromLauncher()`; any other folder ends at 1.0. A folder of
  ours in the drawer's window therefore had its apps snap from 0.89 to 1.0 as the motion ended;
  the module reads that scale as 1.0 while ZUI builds the motion for one of ours (0.0.215).
- **Drag in the tablet drawers (read 2026-10-12, for "through ZUI's path" #2).** Both drawers
  share `BaseAllAppsAdapter`; its long press comes from the context
  (`getAllAppsItemLongClickListener()`).
  - ZUX Home's drawer (`Launcher`): the stock `ItemLongClickListener.INSTANCE_ALL_APPS` ->
    `Workspace.beginDragShared(view, appsView, new DragOptions())`, popup first and the drag
    once the finger moves, on `LauncherDragController`. On drag start the Workspace sends the
    Launcher to `SPRING_LOADED` (drawer closes, home shows); a drop lands through
    `Workspace.onDropExternal` (`o1`): new folder `y0`, into a folder `o0` ->
    `FolderIcon.acceptDrop` / `onDrop` -> `Folder.addFolderContent` ->
    `ModelWriter.addOrMoveItemInDatabase`. The drop-target bar (`DropTargetBar2`) holds Cancel
    and Uninstall. `FolderIcon` is no drop target of its own; an open `Folder` is.
  - The taskbar's drawer (`TaskbarOverlayContext`): `TaskbarDragController.startDragOnLongClick`
    drags only with ZUI's one-vision features on (`CommercialManager.isOVFeatureEnable`,
    `ENABLE_ONE_VISION_ALL_FEATURE`, 1 by default) outside desktop mode, else the popup only; on
    the monitor, the popup only. Its drag becomes a system drag (`startDragAndDrop` with an
    activity or shortcut clip) for split and floating windows; no drop target in the launcher
    (`getDefaultDropTarget()` null, folders refused), and the overlay closes at drag end.
  - ZUI's drawer never reorders: `AlphabeticalAppsList` always sorts by pinyin and label;
    `isZuiRow()` is only the region. The drawer is no drop target and has no folders of its own
    (no folder view type in the adapter) - drawer folders are only ours.
  - So "ZUI's path" for drag in the drawers exists only for drags out of ZUX Home's drawer onto
    the home screen. Reordering and moving apps in and out of our drawer folders has no ZUI path
    to follow: it would be ours, on the drawer's own `DragController` (ZUX Home) or the overlay's
    (taskbar), with a drop target of our own. The probe's "drawer drag" section reads both.
  - Where the taskbar drawer's system drag lands (read 2026-10-12): SystemUI's
    `DragAndDropController` window ("ShellDropTarget", type 2200 with ZUI's split, full screen,
    `PRIVATE_FLAG_INTERCEPT_GLOBAL_DRAG_AND_DROP`, so it gets the clip at the start) takes it
    for floating or split (`SplitDragPolicy`). ZUI's clip carries `DISALLOW_HIT_REGION` (its
    transient bar) which `getTargetAtLocation` skips - but the window still covers it, so
    nothing under it gets the drop. ZUX Home itself takes drags from other windows only for its
    own pin MIME (`BaseItemDragListener`: a `DragLayer` listener starting a `DragController`
    drag with `simulatedDndStartPoint`, every later event to `onDragEvent`). ZUI's
    `PinToTaskbarShortcut` exists but its flag (`enablePinningAppWithContextMenu`) is compiled
    off.
- **Who an app's drag reaches (read 2026-10-13, `services.jar` `DragState`).** A drag whose clip
  is an app, a shortcut or a task (`containsApplicationExtras`) is sent only to the window it
  started in and to windows that intercept global drags (SystemUI's "ShellDropTarget"):
  `isValidDropTarget` refuses every other window. So the taskbar drawer's drag never reaches the
  bar's window or ZUX Home's home screen - only the drawer's own window ("Taskbar Overlay") and
  the shell. And while any system drag is under way the bar's touch region can stand in the way
  of the window below it (Launcher3 empties it only for the bar's own drags,
  `TaskbarInsetsController.updateInsetsTouchability`). A drag of our own MIME is no app clip and
  reaches every window. ZUX Home takes a drag from elsewhere into its own `DragController` with
  `DragOptions.simulatedDndStartPoint` and `onDragEvent` (`DragDriver.b`, as
  `BaseItemDragListener` does), which works from any window of the same process once each event
  is moved to the home screen's coordinates (the drawer's window and the home screen's do not
  share their origin, log 15:46).
- **The drawer's window during a drag (read 2026-10-13).** While a system drag is under way ZUI
  makes "Taskbar Overlay" untouchable (`TaskbarOverlayDragLayer.onComputeInternalInsets` empties
  its touch region when `TaskbarOverlayContext.s()`, any system drag, is true), so the shell under
  it takes the drag; the window is then told only that a drag started. Its layer keeps the bar's
  height clear at its bottom. ZUI's own listener on that layer (`TaskbarDragController.i0` ->
  `W`) answers false to a drop. ZUX Home's drawer hold (`ItemLongClickListener`, the all-apps
  instance) returns false even after it started its drag with `beginDragShared`; whether
  `DragController.isDragging()` is true says whether it took the hold.
- **A drag out of ZUX Home's drawer (read 2026-10-13).** `ItemLongClickListener` (all apps) ->
  `Workspace.beginDragShared(view, appsView, options)`: ZUI's popup is the pre-drag; once the
  finger moves past `deep_shortcuts_start_drag_threshold`, `Workspace.onDragStart` -> `L0` closes
  the popup and goes to `SPRING_LOADED` for an all-apps source - that one step takes the drawer
  away. Nothing in the drawer is a `DropTarget`; `DragController` asks the newest target first.
  ZUI's list has no item animator (`setItemAnimator(null)`) and no order of its own. A drop target
  that animates keeps `deferDragViewCleanupPostAnimation` and ends the drag itself
  (`DragView.remove`, `callOnDragEnd`; ZUI's own is the obfuscated `DragController.g`).
- **Who owns the drag card after a drop (read 2026-10-13, `DragState`, `TaskbarDragController`).**
  ZUI's drawer drag uses flags 2816, among them `DRAG_FLAG_REQUEST_SURFACE_FOR_RETURN_ANIMATION`:
  Android skips its own return animation and hands the drag surface to the source in
  `ACTION_DRAG_ENDED` only when the drop was not taken (ZUI then animates it back,
  `TaskbarDragController.I`). A drop taken by a window that does not intercept global drags gets
  no surface either, so the card stays where it was let go until Android's timeout. The shell, an
  interceptor, normally takes the drop and the surface with it. ZUI redraws its card for 300 ms
  from the drag's start (`k0`, `updateDragShadow` each frame).
- **Drop targets on ZUI's drag controller (read 2026-10-13, for 0.0.252).**
  - `isInState` is a default method of the interface `StatefulContainer`: a search of the
    launcher's classes never finds it (`Reflect.call` returned null and the drawer drags of
    0.0.250/0.0.251 never began). ZUI's own `Launcher.isInAllAppsState()` is declared.
  - `DragController.drop` sets `dragComplete`, then calls `onDragExit` on the target, and only
    then `acceptDrop` and `onDrop`. A target that undoes its preview on exit has to tell a drop
    by `dragComplete`.
  - `DropTarget.getDropView()` is a default method, `return (View) this`; `DragController.e()`
    maps every move into it (`mapCoordInSelfToDescendant`), so a target that is not a view must
    answer one - null throws on the first move. Answered with ZUI's `DragLayer`, the move's
    `DragObject.x/y` stay in the layer's coordinates.
  - ZUI's drawer list takes a new order through `DiffUtil` without moves (`isSameAs` is the view
    type, contents never the same) and no item animator: every cell stays where it is and is
    bound again with its new entry.
- **The drag's end and the bar's touch (read 2026-10-13, owner's videos 20:16-20:20).**
  `ACTION_DRAG_ENDED` carries no clip description, so a listener that recognises a drag by its
  clip has to recognise its end by its own state. While the taskbar's drawer is open the bar
  still takes touches over its row (ZUI's region, and ours added by `TaskbarFollow`); a drop of
  ZUI's drawer drag there lands in the bar's window, which Android never told of the drag, and
  is lost. Proven: the bar's window (type 2024, layer 25) lies over the drawer's (2038, layer 11,
  `WindowManagerPolicy.getWindowLayerFromTypeLw`); our touch region runs after ZUI's
  (`TaskbarFollow` re-registers last) and adds our row, start button and tray, our row as high
  as the bar (2902-3040 in portrait, probe 20:21); every missed drop in the videos 20:16-20:20
  was let go over the bar; neither the drawer's window nor the shell logged one of them. Not
  yet seen: the window that got each drop - traced from 0.0.254 (`SystemDrag`, "let go over
  ... told of the drag").
- **Selecting on the home screen (read 2026-10-12).** ZUI's edit mode (`LauncherState.EDIT_MODE`,
  `PMRLauncher.getEditModePanel()` = `ZuiEditModePanel`) selects: a tap there goes to
  `ZuiEditModeCustom.onItemClick` -> `switchSelectedState(view)` (home-screen apps and shortcuts,
  `WorkspaceItemInfo` and app pairs only; check mark by `drawSelectedFlag`; 24 at most). A drag of
  a selected icon carries every selected one (`MultiDragSupport.initSelectedViewAndDragView`,
  from `LauncherDragController.startDrag`; drop slots by `MultiDragExt.getDropLocations`). It
  can also make a folder of them (`combineFolderBySelectedIcons`) or remove them. ZUI has no
  icon wiggle; Launcher3's nearest is the repeating reorder shake (`ReorderPreviewAnimation`,
  mode 1, kept per icon in a map it is handed). The drawers have no selection.
- **ZUI's bar overflow (read 2026-10-12).** Only in ZUI's desktop mode
  (`zui_ov_desktop_mode` = 1, `TaskbarView.B`): `updateRecents` counts hotseat plus recent apps
  plus one against `getMaxNumIconViews()` (field `v`, from the width left after the search box,
  nav keys and margins, per icon and gap) and puts the excess recent apps behind
  `TaskbarOverflowView` (`taskbar_overflow_view.xml`). Tapping it toggles `#overflow_rv`
  (`TaskbarViewController.toggleOverlayList`), a horizontal list fed by `ZuiOverflowAdapter`
  (`GroupTask`s, ZUI's own icon views, click and drag as on the bar). The regular tablet bar
  has no overflow. Our row is not ZUI's items, so it cannot be fed into it as it is; an
  overflow for our row would be ours, in ZUI's look. The probe's "bar overflow" section reads
  ZUI's count, whether its button is up, and how much of our row fits.
- The taskbar's drawer takes back by registering itself with its window's
  `OnBackInvokedDispatcher` (`TaskbarAllAppsSlideInView`); a `Folder` registers nothing there, so
  back skips it. `AbstractFloatingView` is an `OnBackAnimationCallback` whose `onBackInvoked`
  closes it.
- ZUI's app popup fills its app-shortcut rows (`loadAppShortcuts`) only for ZUI's own icons
  (`instanceof WorkspaceIconCompat`); on any other view they stay empty placeholders.
- ZUI's bar builds its row from item infos (`TaskbarView.updateHotseatItems`): an app as ZUI's
  icon, a `FolderInfo` as `FolderIcon` opened by `expandFolder`. Handed our pins there
  (1.0.193-1.0.198), ZUI laid them out centred over the navigation keys (which it moved to the
  left), repeated them after its divider, and our row of open apps sat on top: the bar's row
  is ZUI's whole layout, not a list to slot items into. Pins are our own row again (1.0.199).
- ZUI's own Uninstall is `Utilities.startUninstallActivity(launcher, item)` (`ic_delete_zui`,
  `uninstall_item_title`); its factory leaves items outside the home screen out.
- ZUI's folder "Add apps" (`Folder.createAddAppButton` -> `BigFolderIconSelectDialog`) moves apps
  between the folder and the home screen (`addOrMoveItemInDatabase(item, -100, ...)`,
  `launcher.removeItem`). Hidden in our folders until it is routed to our drawer.
- ZUI's drawer list: `AdapterItem.viewType` picks the cell; `isIconViewType` (mask 1538) gives
  the icon span; `onCreateViewHolder`/`onBindViewHolder` switch on exact types and throw for one
  nobody supports. Items are matched across rebuilds by type (`AdapterItem.isSameAs`), so a type
  has to be given as `AdapterItem.asApp` makes the item. Row heights are cached per type
  (`ScrollableLayoutManager.mCachedSizes`). Our drawer folders are ZUI's own this way
  (`hook/drawer/ZuiFolders`, writes kept out of ZUI's database by `ZuiFolderWrites`).
- The A-Z bar in both drawers is `com.zui.launcher.views.RecyclerViewLettersScroller`, from either
  `all_apps_fast_scroller` layout (chosen by `Utilities.isZuiRow()`); no setting turns it off.
  ZUI shows it again whenever a search starts or ends (`ActivityAllAppsContainerView.x()`); its
  letters are a fixed A-Z array drawn in `onDraw`, which also sets its back-gesture exclusion.
- ZUI's taskbar opens a popup with `BaseTaskbarContext.showPopupMenuForIcon`: the bar's window
  full screen first (`setTaskbarWindowFullscreen(true)`), the popup on a post. When the popup
  leaves the drag layer, `TaskbarDragLayerController.onDragLayerViewRemoved` shrinks the window
  back (`onDragEndOrViewRemoved`). Only `TaskbarActivityContext` has these methods.
- ZUI's popup look: panel `ic_popupcontainer_bg_new` (`popup_container_bg`, a
  `popup_container_stroke` hairline, `popup_container_radius`), row text
  `popup_container_text_color` (`hook/ZuiLook`).
- ZUI's taskbar menus (`TaskbarPopupController.showForIcon`, list from `s(isInDpMode)`): in
  desktop mode App info, Lock, Unlock, Hide and Cast (`SystemShortcut.APP_INFO` via `f7411h`,
  `ZuiSystemShortcuts.LOCK_APP` / `UNLOCK_APP` / `HIDE_APP`, `CASTING`); out of it only Float
  open, split and window entries - no App info in the tablet bar's menus or its drawer's. The
  App info factory also refuses the bar's own icons out of desktop mode ("long press for taskbar
  view not show"). `ZuiAppRows` hands ZUI's own factories' shortcuts to the popup there, and
  `SystemShortcut.AppInfo` directly where the factory refuses.
- ZUI's taskbar drawer is `TaskbarAllAppsSlideInView`, made by `TaskbarAllAppsController.d` on
  every open: attached when it opens, `handleClose` as it starts closing, detached when gone.
  The start button's eyes follow these (`TaskbarStart.install`).
- ZUI's popups, folders and menus (`AbstractFloatingView`) sit in the bar's drag layer while
  open, with the bar's window full screen; they are not part of the bar's row.
- ZUI's bar builds its row (`updateHotseatItems`) before it is handed its apps
  (`TaskbarPopupController.setApps`, from `bindAllApplications`): at start the bar's `AppInfo[]`
  is empty; items built from it at start come up short.
- A hold in the taskbar's drawer is `TaskbarOverlayContext.getAllAppsItemLongClickListener()`, the
  drawer's own `TaskbarDragController.startDragOnLongClick`: popup and drag in the drawer's
  window. `TaskbarOverlayContext.onClickIconWithRightMouse` goes through the bar
  (`TaskbarActivityContext.showPopupMenuForIcon`), whose window goes full screen over the drawer
  and takes its touches.
- Back in the drawer: ZUI's key path (`TaskbarOverlayDragLayer.dispatchKeyEvent`) closes
  `AbstractFloatingView.getTopOpenView`; only the sheet registers with `OnBackInvokedDispatcher`.
- Add apps (`BigFolderIconSelectDialog`): `Folder.createAddAppButton` needs the delegate's
  `Launcher` and an open folder; ZUX Home's tap is `ItemClickHandler` -> `showDialog(launcher,
  folder)`; in the taskbar's drawer the tap is the bar's app launch. The picker reports
  `getSelectedItemInfos()` (status 2 picked, 1 unpicked); its OK (`L`) moves apps between the
  folder and the home screen, its Cancel (`K(launcher, view, view)`) closes with its motion. It is
  a window of the home activity; the drawer is a `TYPE_APPLICATION_OVERLAY` window above it.
- In the tablet's desktop mode ZUI's all-apps button opens the home's own drawer
  (`LauncherState.ALL_APPS` on `CustomModeLauncher`), not the taskbar's; ZUI's own
  `expandFolder` checks for it and closes it with `getStateManager().goToState(NORMAL)`. The log
  of 12:44 shows the start button taking that for no drawer and opening the taskbar's as well.
- The home's dock (`ZuiHotseat`) hands its icons to the tablet's bar while the bar lines up
  with it (`TaskbarLauncherStateController`, `Hotseat.setIconsAlpha`, channel
  `ALPHA_CHANNEL_TASKBAR_ALIGNMENT`) and takes them back whenever the bar's icons step aside -
  the taskbar's drawer opening is one. With the dock's apps kept off our bar, they surfaced
  under it then. `TaskbarUtilities.isTaskbarSwitchOpen(context)` says whether ZUI's tablet bar
  is on (always in desktop mode).
- SystemUI loads a title bar's name and icons off the main thread
  (`DesktopModeWindowDecoration$$ExternalSyntheticLambda0`): the veil icon only after checking
  `isClosed`, the name and header icon without, and `WindowDecorTaskResourceLoader` throws for a
  closed one ("non-existent decoration") - a crash of SystemUI seen as the monitor was unplugged.
- `OvcLog` reads `log.tag.OVC` on every call, so `setprop log.tag.OVC D` takes effect at once.
- A touchscreen is tied to a screen by the system, not by ZUI: each display gets an input
  viewport by its `DisplayDeviceInfo.touch` (internal, external, virtual by unique id;
  `DisplayManagerService.getViewportType`), handed to the input system in
  `InputManagerService.setDisplayViewportsInternal`. An external touchscreen goes to the external
  viewport, and without a valid one to the internal screen. No ZUI app ties input to a display
  (`addPortAssociation`, `setDisplayIdForInputDevice` appear nowhere in them).
  The input system's own explicit tie is `InputManagerService.addUniqueIdAssociationByDescriptor`
  (input device descriptor -> display unique id), applied by `hook/system/TouchScreens` to each
  external touchscreen while there is one external screen (1.0.200).
- ZUI's compact popup works beside any view: `popup_container_zui` +
  `populateAndShowRowsZui(view, 0, [], shortcuts)` - no app shortcuts asked for, no placeholder
  rows (`ZuiNavPopupController` does the same for its buttons).
  With 0 app shortcuts ZUI loads no shortcut icons itself: each row's icon is exactly the
  bitmap handed in. ZUI loads an app shortcut's icon with `CacheableShortcutInfo.getIcon(ctx,
  info, dpi, true)` (Android's icon in ZUI's icon theme); when the app gives none its icon cache
  falls back to a default icon.
- Closing the taskbar drawer's window the ZUI way (`TaskbarOverlayController.hideWindow`) closes
  every view open in it (`AbstractFloatingView.closeAllOpenViews`), and the window stays while
  any view is open. Closing only the sheet (`TaskbarAllAppsSlideInView.close`) leaves a folder
  open in it over the home screen.
- ZUI's `FolderIcon` name (`folder_icon_name`, a `BubbleTextView`) is laid out for the home
  screen and does not shorten to its width; ZUI's own drawer names do (`all_app_item_text_color`,
  their own size, lines and ellipsis).
- The taskbar drawer's list with 3-button navigation: ZUI pads its bottom by the bar's height
  (`AdapterHolder.c`, `rect.bottom` outside `TaskbarActivityContext`) but sets its bottom margin
  to 0 and draws its nav-bar cover only in `Launcher`'s drawer, so rows scroll under the bar.
- Folder blur: in `Launcher` ZUI cuts the folder's shape out of the home's views
  (`makeFolderBlurClipOutRect`) and blurs the wallpaper behind it with a blur region on the
  home's window (`setWallpaperBlur` -> `LauncherBlurAreaData` -> `Launcher.updateAreaBlur` ->
  `setBlurRegions`); on the bar it is a region on the bar's window
  (`TaskbarActivityContext.setFolderBlurParams`). A folder in the drawer's overlay gets neither,
  and a window region could not blur the drawer anyway: the sheet is in the same window.
- ZUI's bar opens a folder with `TaskbarActivityContext.expandFolder(FolderIcon)`: bar window
  full screen, then `animateOpen` posted, then ZUI's own click and hold on every item inside
  (`x0`, `mapOverItems`). Nothing needs the icon to be in `TaskbarView` (parents are checked
  with `instanceof`; placement is `getDescendantRectRelativeToSelf`), and full screen ends by
  itself when the folder leaves the drag layer (`TaskbarDragLayer.onViewRemoved` -> `r1`).
  `createAddAppButton` needs a `Launcher` from the folder's delegate, so bar folders have no Add
  apps button.
- ZUI's folder blur animation (`FolderBlurBgAnim`, render blur 0 -> 70, wallpaper 0 -> 400, which
  drives `onFolderOpen/CloseBlurParamsChanged` -> `setWallpaperBlur`) is added in
  `FolderAnimationManager` only when the folder's own context is `Launcher` (`isFromLauncher`);
  bar folders get `FolderBlurBgTbAnim` instead. A folder in the taskbar drawer's overlay gets
  neither.
- The icon shape is a system overlay: `ShapeIconService` ("shape_icon") turns on one
  `com.lgsi.iconmask.overlay.*` overlay on `android` (`config_icon_mask`) and writes
  `persist.sys.iconmask`. The launcher hears it through `graphics.ThemeManager` (an
  OVERLAY_CHANGED receiver on `android`), which tells its `ThemeChangeListener`s
  (`addChangeListener`); ZUI's own clears its icon pool and `forceReload`s the model. The taskbar
  is not made again (the config change's assets flag goes to `onAssetsPathChange`). A ZUI icon
  theme comes through `LauncherModel.onZuiThemeChanged(Intent)`.
- Night mode reaches the bar as `TaskbarActivityContext.onUiModeChange()`;
  `NavbarButtonsViewController` colours the keys `taskbar_nav_icon_dark_color_on_home`
  (#ff333333) by day and `..._light_color_on_home` (#ccfafafa) at night
  (`Utilities.isDarkTheme`: uiMode night). The bar is `taskbar_background` (#f7f7f7 / #000000);
  ZUI's own running dot is `taskbar_running_app_dot_indicator_color` (#191919 / #fafafa).
- SystemUI never makes a window's title bar again when the window changes screen
  (`DesktopModeWindowDecorViewModel.onTaskInfoChanged` only relays it out); its copy
  (`mTaskInfo`) follows shell transitions. The "…" menu (`OvHandleMenu`) of a window its copy
  thinks full screen is added through the WindowManager of the screen the title bar was made on.
  ZUI moves a window to the monitor with `SystemUiProxy.moveToExternalDisplay(taskId)` ->
  `IDesktopMode` (transaction 13) -> `DesktopTasksController.moveToNextDisplay`, a CHANGE
  transition SystemUI follows.
- At boot ZUI's taskbar is built a moment before its drawer's list (and so its app store as we
  read it): our bar folders, made from that list, wait for it.
- A folder's popup is built from `Launcher.getSupportedShortcuts()`; with big folders supported
  it holds `SystemShortcut.SWITCH_FOLDER` ("Enlarge folder", factory `getShortcut(context,
  info, view)`) and `RENAME_FOLDER`. The factory makes `SwitchFolder` for any `FolderInfo` of
  item type 2 outside desktop mode, and its click casts the icon's layout params to the home
  grid's `CellLayoutLayoutParams` - a folder anywhere else stops ZUX Home. Rename only calls
  `folder.animateOpen`. Our folders reach this popup because `Workspace.beginDragShared` sets
  `FolderIcon.startLongPressAction()` (`PopupContainerWithArrow.showForIcon`) as the drag's
  `preDragCondition` for any `FolderIcon` when `BigFolderConfig.isSupportFeature()` (read
  2026-10-13).
- The drawer's list (`AlphabeticalAppsList`) is refilled from the app store by
  `onAppsUpdated()`, which then calls `updateAdapterItems()`; `updateAdapterItems` alone lays
  out the list it already has.
- ZUI's loader (`LoaderTask.run`) binds the home screen, then waits (`waitForIdle`: "step 1
  loading workspace complete") until the main thread is idle before `LoadAllApps`. The wait is
  `BaseLauncherBinder.newIdleLock(this)`, a `LooperIdleLock` - an idle handler on the main
  looper, waited on a second at a time with no limit (`while (!stopped &&
  lock.awaitLocked(1000))`). Its `queueIdle()` takes the loader's monitor, clears its waiting
  flag and notifies; the loader holds that monitor while it runs, so `queueIdle` must not be
  called from the main thread. With ZUX Home in front its main thread did not go idle for 14-23
  s after a boot (logs 18:59, 21:31, 21:58), and the drawer stayed empty until an app covered
  it.
- The icon a drag starts from is hidden by ZUI for the drag: `PopupContainerWithArrow`'s
  pre-drag (`onPreDragEnd` with the drag started) calls `mOriginalIcon.setVisibility(INVISIBLE)`
  (`mNotHideOriginalIcon` is never set). ZUI shows it again through its own drop targets (its
  home screen's) and `DragController.cancelDrag` (for a `FolderIcon` only); a drop handled
  elsewhere has to show it itself (read 2026-10-13).
- ZUI's own way in for a drag from outside its views: `DraggableView.ofType(int)` (a static
  interface method; `DRAGGABLE_ICON` 0) as the drag's `originalView`, as
  `PendingItemDragHelper` does; the `DragSource` is told the outcome in
  `onDropCompleted(target, dragObject, success)`. With `DragOptions.simulatedDndStartPoint` set
  the drag is driven by `SystemDragDriver` from `DragController.onDragEvent`: LOCATION moves,
  DROP moves and ends, EXITED leaves the drop target, ENDED cancels.
- ZUI lands a drop with `DragLayer.animateViewIntoPosition(DragView, x, y, alpha, scaleX,
  scaleY, Runnable onDone, completion, duration, View anchor)` -> `animateView`, which first
  cancels the `DragView`'s own animation and then runs its own animators (`View.SCALE_X/Y`,
  `VIEW_TRANSLATE_X/Y`, alpha). With completion 0 its end is `clearAnimatedView()` ->
  `DragController` removing the picture and, with `deferDragViewCleanupPostAnimation`,
  `callOnDragEnd()`. The target of an icon is worked out in `animateViewIntoPosition(DragView,
  View, int, View)`: `getDescendantCoordRelativeToSelf(view, pos)` gives the scale, the icon's
  `getWorkspaceVisualDragBounds`, then scale = bounds width / (picture width -
  `getBlurSizeOutline()`) x that scale, and x = pos + bounds.left x scale0 - blur x scale / 2 -
  width x (1 - scale) / 2 (y the same). A `View.animate()` on the picture is not followed
  (video 14:17, read 2026-10-14).
- `UserManager.getSerialNumberForUser` is a call into the system process each time; a key made
  per drawer cell per finger move made drags 17-47 ms of input per frame (0.0.260's frame
  trace). A user's serial does not change while the process lives.

## ZUX Home's home grid and its dock's band (read 2026-10-14)

- A grid is one of the `<grid-option>`s of `res/xml-sw480dp/device_profiles.xml` (ZUI forces the
  factory density, so the sw480 bucket): "6x4" (default), "5x4", "6x5" (`canBeShown=false`),
  and the custom 7x5 of its work and desktop modes. Names are columns x rows. ZUI's home
  settings (`ZuiLauncherFragment`) list `Utilities.queryGridOptions` (`GridCustomizationsProxy`
  over `parseAllGridOptions`, the shown ones); a choice goes through
  `GridCustomizationsProxy.update("/default_grid")` -> `IDP.setCurrentGrid` ->
  `onConfigChanged`, kept in `SettingsValue` "current_layout_config_key".
- A partner app may set the grid: `InvariantDeviceProfile.v(Context, DisplayMetrics)` reads
  `Partner` "grid_num_rows"/"grid_num_columns" into the public `numRows`/`numColumns` before
  any `DeviceProfile` is made (`HomeGrids` used it until 0.0.268). `CellLayout.onMeasure` sizes
  its cells from its own size (`calculateCellWidth/Height`).
- The picker's list is `IDP.parseAllDefinedGridOptions(Context, Info)`. A name is resolved by
  the static `IDP.F(Context, String name, Info, boolean, boolean)`, which returns the display
  options (`IDP$a`, its `GridOption` in field `f2381a`); `G`/`H` write
  `SettingsValue.setCurrentLayoutConfigKey` when the name it resolved differs from the one asked.
  `GridOption`'s `name`, `numRows`, `numColumns`, `canBeShown` are final but set by reflection.
  Since 0.0.269 `HomeGrids` appends copies of "6x4" resized to 8x5, 8x6, 10x7, 12x8, shows
  "6x5", and resolves those names in `F` to "6x4" with its options resized.
- Icon size on these grids: `DeviceProfile.I(Context)` sets `iconSizePx`/`iconTextSizePx` and
  calls `updateIconSize(float, Context)`; for a grid that is neither scalable nor responsive (all
  of ZUI's here) that only works the cell height out from the icon and never shrinks it
  (:1680-1694). `getCellSize()` gives the real cell; `Utilities.calculateTextHeight(float)` the
  name's height. The dots are made right after `I`, in the constructor:
  `DotRenderer(Context, iconSize, Path, pathSize, circleHeight, textSize, boolean)`, the
  workspace's and the drawer's through a cache keyed by icon size (`DeviceProfile.g`).
- Migration: `GridSizeMigrationTask$MultiStepMigrationTask.migrate(Point from, Point to)` holds
  an `SQLiteDatabase` field; the home screen's rows are table `favorites`, container -100,
  widgets itemType 4 and 5 with `spanX`/`spanY`.
- At load `GridSizeMigrationTask.migrateGridIfNeeded` compares `numColumns x numRows` (and the
  hotseat count) with the size it saved and moves the items (`MultiStepMigrationTask`, one row
  or column a step). Items that no longer fit go to new pages up to `getMaxPageCount()` (9);
  past that they are removed. ZUI treats exactly 7x5 as its work-mode grid (`DeviceProfile`
  :853, :2244).
- The dock's band is `DeviceProfile.hotseatAreaHeight` = `hotseat_bar_height_pad` +
  `launcherTaskBarOffset` (`L()` :801). `N(Context)` (the workspace padding) sets
  `workspacePadding.bottom` from it; the page dots and scrim follow the padding. In
  `Utilities.isUnlimitedWorkMode` (tablet desktop mode) `N` takes another path. No setting gives
  the band up. A drop goes to the dock only when `ZuiHotseat.getCustomBoundsView()` is not null
  (`Workspace.D1`, its only caller); ZUI's desktop mode has the dock stand aside for touches.

## Drags in the drawers, the taskbar's drag controller and edit mode (read 2026-10-14)

- **A folder opening under a drag:** `Folder.beginExternalDrag()` opens the folder with an empty
  place and adds the folder as a drop target on the Launcher's `DragController`; it reorders under
  the finger (`realTimeReorder`) and `Folder.onDrop` saves through
  `ModelWriter.addOrMoveItemInDatabase(item, folderId, ...)`, then goes to `NORMAL`. ZUI's home
  calls it from `FolderIcon`'s open alarm (800 ms). `TaskbarDragController.addDropTarget` ignores
  any `Folder`, so in the taskbar's drawer a folder never opens under a drag.
- **The taskbar's drag controller** (`com.android.launcher3.taskbar.TaskbarDragController`):
  `callOnDragStart()` keeps the drag in the drawer, on its own controller, when
  `mDisallowGlobalDrag` (dex field `o`, `setDisallowGlobalDrag`) is set or the bar is in desktop
  mode; otherwise it sets `startSystemDrag` and calls `o0(View)`, the system drag from the
  current `dragView` (floating window and split screen; the drawer closes). With the flag set,
  `endDrag` animates the picture back to its icon (300 ms) unless the drop succeeded (field `m`,
  from the source's `onDropCompleted`); `exitDrag` leaves the picture. `startDragOnLongClick`
  reads the flag too. Its fields: `mActivity` (the `TaskbarOverlayContext` for the drawer),
  `mDragObject` (`originalView`, `dragInfo`, `dragView`, `x`, `y`, `startSystemDrag`,
  `deferDragViewCleanupPostAnimation`, `dragComplete`). The drawer's sheet is
  `getVisibleContainerView()` of its `AllAppsContainerView`. The overlay's drag layer has no
  `animateViewIntoPosition`.
- **ZUI's Cancel target** (`DropTargetBar2`, `DeleteDropTarget2`, made only with ZUX Home's
  `Launcher`): drawables `ic_remove_target` and `ic_drop_target_bg`, colours
  `delete_target_background`/`_hover`, dimens `dynamic_grid_drop_target_size_2`,
  `..._margin_top`, `..._textsize`; it fades in 175 ms (`DropTargetBar.animateToVisibility`).
- **Edit mode's marks** (`ZuiEditModePanel`, up to `MAX_SELECTED_COUNT` 24): drawables
  `edit_mode_selected`/`edit_mode_unselected`, drawn at `iconBounds.right + offset - width`,
  `iconBounds.top - offset` (dimen `edit_mode_checkbox_offset`, `drawSelectedFlag`). Its Done:
  drawable `edit_view_drag_hint_bg`, colour `edit_mode_drag_hint_text_color`, dimens
  `edit_mode_complete_text_size`, `edit_mode_drag_hint_height`, `edit_mode_drag_hint_padding_h`,
  string `gesture_tutorial_action_button_label`.
- **The pickup:** `DragView` animates from the scale it is made at (`setScaleX`) to fields `g`
  (x) and `D` (y), `(width + extra) / width`, over 150 ms. Its start is the scale the held view
  is drawn at, so a view drawn scaled up (our drawer folders) starts near its end.

## More of ZUX Home's drag, folders and menus (read 2026-10-15)

- **A folder as a drop target:** `Folder.c0` (its open) adds itself to its controller's targets
  only when it has no parent; `isDropEnabled` is false while it animates (`mState == 1`). The
  taskbar's `TaskbarDragController.addDropTarget` refuses any `Folder`. `DragController.e` asks
  its targets newest first (list field of `DragController`, the one holding the targets).
- **A drag from inside a folder:** on the home screen `Folder.startDrag` sets `p` (the rank) and
  `t` (the view) and hands the drag to its delegate (`Workspace.beginDragShared`, the folder as
  the drag's source); `Folder.onDragStart` takes the app out of its pages only when the drag's
  source is the folder. Outside ZUX Home the delegate (`LauncherDelegate$b.b`) does nothing.
  `Folder.onDropCompleted` puts the app back when the drop failed.
- **The held icon:** `PopupContainerWithArrow`'s pre-drag hides it when the drag starts
  (`onPreDragEnd` → `INVISIBLE`); the taskbar's `TaskbarDragController.d0` brings back only its
  alpha. `n0` starts an app's taskbar drag: `DragPreviewProvider`, `getScaleAndPosition`,
  `startDrag(Drawable, View, DraggableView, x, y, DragSource, ItemInfo, Rect, startScale,
  dropScale, DragOptions)` with the icon's pressed scale as the start; its source sets field `m`
  (a drop that took it), and without it `endDrag` animates the picture back (300 ms).
- **Press:** app icons press through `FastBitmapDrawable` (0.8 in 200 ms accelerating, back in
  200 ms decelerating; `BubbleTextView.O`). `FolderIcon` has no press; its `dispatchDraw` draws
  the background, apps and dot before its name.
- **Multi-drag** (`MultiDragSupport`): each chosen icon gets a `DragView`; they gather under the
  finger in 150 ms (`initSelectedViewAndDragView`) and fly onto their target on drop (`x`:
  scale to the target's visual bounds, translate, linear, 300 ms).
- **Floating window and split screen in taskbar menus:** `TaskbarPopupController.s()` adds
  `FLOAT_OPEN` (`ZuiSystemShortcuts.FloatOpen`, only where `isPackageSupportZuiFreeform`) and the
  split options of `TaskbarUIController.d(controllers)` (`TaskbarSplitShortcut`, one per side).
  `SystemShortcut` keeps its label in `mLabelResId` and its icon in `j`.
- **No "remove folder" in ZUI:** a folder goes when one app is left
  (`FolderIcon.replaceFolderWithFinalItem`). Apps leave a folder by `Folder.removeFolderContent`;
  free cells from `CellLayout.findCellForSpan(int[], 1, 1)`; `ModelWriter.moveItemInDatabase`,
  `Launcher.createShortcut`, `Workspace.addInScreen` (a default method of
  `WorkspaceLayoutManager`).
- **The home screen's bands (tablet, portrait):** the page dots' band is added to the workspace's
  bottom padding in `DeviceProfile.N` (`workspacePageIndicatorHeight - r`,
  `workspace_page_indicator_height` 60 dp); each page's top band is `cellLayoutPaddingPx.top`
  (60 dp, `Utilities.getCellLayoutPaddingVertical`). The dots are alpha 0 at rest.
- **The taskbar's drag picture:** for drags from the bar's own window, ZUI turns it into the
  floating window card when it leaves the bar and back into the icon over it
  (`TaskbarDragController.W`, `p0`/`m0`, `updateDragShadow`); for the drawer's window it starts as
  the card (`b.onDrawShadow`). SystemUI's drop window (`DragAndDropController.onDrag`) hides its
  zones on leaving unless `mIsZuiSplit`, and shows them on entering (`DragLayout.show`).

## The taskbar's drag, drawer taps, folders held and the controller (read 2026-10-17/18)

From the owner's crash reports, then checked against ZUX Home and `services.jar` decompiled again
on 2026-10-18.

- **The drop's spoken announcement:** `TaskbarDragController.startDrag` gives the drag a
  `DragViewStateAnnouncer` (field `stateAnnouncer` of `DropTarget.DragObject`) unless it is an
  accessible drag; the announcer exists only while an accessibility service is on
  (`DragViewStateAnnouncer.createFor`). `Folder.onDrop` ends with its `completeAction`, which asks
  `Launcher.getLauncher` for the view's context: in the taskbar's windows that throws ("Cannot
  find BaseActivity in parent tree") and ZUX Home stops. ZUI never meets it - the taskbar's
  controller refuses folders as drop targets.
- **The taskbar's drag size:** `TaskbarDragController.g` is the size of the icon being dragged
  (the taskbar profile's `iconSizePx` at first), set by `n0` to the icon's `getIconSize()`;
  `startDrag` gives its `TaskbarDragView` a growth of
  `g` less the drag rect's width (`DragView`: from its start scale to
  `(width + growth) / width`). For an app the two are equal: no growth. Its flight back (`k0`)
  sizes the view by its whole width unless it is a `BubbleTextView` or `ActiveIconView`.
- **Where an app icon takes a touch:** `BubbleTextView.onTouchEvent` lets a touch down go when
  `CheckLongPressHelper.isContentRect(Context, View, x, y)` says it is off the icon's content
  (unless it is from a mouse or TalkBack is on). That area is a square of the home profile's
  `iconSizePx` (`LauncherAppState...getDeviceProfile(context)`), centred at the view's top
  padding - the name is never in it - for app icons, folders and app pairs alike, in the drawers
  too, whatever size they draw their icons at.
- **A folder held on the home screen:** no press of its own (`FolderIcon.onTouchEvent` only arms
  the long press). `Workspace.beginDragShared` picks it up at its own scale (an app's at its
  pressed scale), with ZUI's folder menu as the pre-drag (`FolderIcon.startLongPressAction` →
  `PopupContainerWithArrow.showForIcon`, which asks for `Launcher.getLauncher`: ZUX Home's
  window only); while the menu shows the picture grows by `pre_drag_view_scale`, 6 dp, in 150 ms
  (`LauncherDragController.startDrag`).
- **A drop into a folder** (`Folder.onDrop`): the folder's delegate's `Launcher` (`e()`; null
  for a folder outside ZUX Home, and `onDrop` then returns) makes ZUI's item
  (`WorkspaceItemFactory.makeWorkspaceItem(Context)`, an `AppInfo` from the drawer), adds it at
  the folder's empty place, and lands the drag picture on that Launcher's `DragLayer`
  (`animateViewIntoPosition(DragView, View, View)`; with a picture not drawn yet it shows the
  icon at once instead). The landing's end calls that layer's controller
  (`clearAnimatedView` → `DragController.g`), which reads its own drag object - null with no drag
  of its own. Then `multiDragSupport.onDropFolderSuccess` files ZUI's own chosen items.
  `Folder.addFolderContent(ItemInfo, rank, animate)` adds one item through ZUI's model writer.
- **Back keys:** ZUX Home sets `enableOnBackInvokedCallback="true"`, so a back key goes first to
  the window's top `OnBackInvokedCallback` (`ViewRootImpl.doOnBackKeyEvent`) and is then
  forwarded to the views marked cancelled. `TaskbarOverlayDragLayer.dispatchKeyEvent` closes the
  top open view on a back key's release without checking `isCanceled()`; Escape closes it on
  press. The drawer's sheet registers itself as a back callback (`TaskbarAllAppsSlideInView`).
- **The drawers' focus mark:** `FocusedItemDecorator` over the list, its listener set on each app
  icon by the adapter (`BaseAllAppsAdapter.mIconFocusListener`); it draws at the focused view's
  left and top in its parent (`SimpleFocusIndicatorHelper.viewToRect`). ZUI's folder focuses its
  first app on opening (`setFocusOnFirstChild`) and its icon again on closing.
- **ZUI's folder menu:** Enlarge (`SystemShortcut.SWITCH_FOLDER`, not in desktop mode) and Rename
  (`RENAME_FOLDER`). Rename closes the menu and after `config_popupOpenCloseDuration` (150 ms)
  calls `Folder.animateOpen(true)`, the folder opening with its name ready to edit.
- **The drawer's icon size:** `DeviceProfile.allAppsIconSizePx` (kept under its own name).
- **A game controller's buttons** (Android's `Generic.kcm`, unchanged by ZUI as far as the logs
  show): A falls back to DPAD_CENTER, B to BACK, X to DEL, Y to SPACE, Start to DPAD_CENTER,
  Select to MENU, Home (`BUTTON_MODE`) to HOME; L1/R1/L2/R2 to nothing. A fallback is pressed only
  when the app in front leaves the button unhandled. ZUI's `PhoneWindowManager
  .interceptKeyBeforeDispatching(IBinder, KeyEvent, int)` returns a `long`, -1 dropping the key
  before any window sees it; ZUI adds a pass-through of its own after the key combinations
  (`continueDispatchKeyByMotoPolicy`). Nothing in it treats a controller's buttons. A broadcast's
  sender (`BroadcastReceiver.getSentFromUid`) is told only when the sender shares it
  (`BroadcastOptions.setShareIdentityEnabled`); the system's own sends do not, so a receiver
  limits its senders by a permission instead.

## Folders in a drag, dissolving, popups and the home screen to the bar (read 2026-10-18)

For 0.0.277, from the owner's log of 11:00 and ZUX Home 18.2.0.0375 decompiled.

- **The taskbar keeps a drag in its drawer by closing everything else:**
  `TaskbarDragController.callOnDragStart`, with `setDisallowGlobalDrag` on (field `o`) or in
  desktop mode, calls `AbstractFloatingView.closeAllOpenViewsExcept(ctx, 262144)`
  (`TYPE_TASKBAR_ALL_APPS`); the 2-argument form calls `(ctx, boolean animate, int except)`. Any
  open folder of the drawer closes as a drag starts, and ZUI's popup with it.
- **A drag from inside a folder** (`Folder.onLongClick` → `startDrag(view, options)`: `p` the
  rank, `t` the view, `Z` adds the folder as a drag listener, `d0` → its delegate's `b` →
  `Workspace.beginDragShared(view, folder, options)`; the taskbar delegate's `b` does nothing).
  `onLongClick` asks `getIsLauncherDraggingEnabled` and `LauncherCustom.skipHotseatDrag` (popup
  only in OVERVIEW). `Folder.onDragStart` takes the icon off its pages and, inside `r0`, out of its
  `FolderInfo` (`removeFolderContent`, its dissolving skipped while `r0` runs). `onDragExit` closes
  the folder 400 ms after the drag leaves it (`completeDragExit`); `onDragOver` speaks each new
  place through the drag's announcer. `onDropCompleted(target, drag, success)`: not taken, the app
  goes back; taken elsewhere with one app left, `W0`.
- **Dissolving:** `Folder.a1` refuses to open a folder of one ("Couldn't animate folder open").
  `Folder.bind` posts `E0`: one item or none → `X0(true)`. `W0` is `X0(false)`. `X0` sets `B` from
  `mLauncherDelegate.i(folder, z)`: the taskbar delegate's `i` does nothing; ZUX Home's
  (`LauncherDelegate.i`, if `ZuiEditModeCustom.replaceFolderWithFinalItemEnable`) inflates the last
  item into the folder's cell layout, `addOrMoveItemInDatabase`, `Launcher.removeItem` of the
  folder (`deleteCollectionAndContentsFromDatabase`) and `addInScreenFromBind`.
- **Popups:** `PopupContainerWithArrow.showForIcon(View)` (ZUX Home's, needs `Launcher`) and
  `TaskbarPopupController.showForIcon(View)` (the bar and its drawer; reached from
  `TaskbarControllers.taskbarPopupController`, which `TaskbarDragController` holds) both
  `requestFocus()` the popup as it opens; `getOpen(ctx)` is `getOpenView(ctx, 2)`. A folder's own
  hold menu is `FolderIcon.startLongPressAction` → `showForIcon(this)`. The drawers' layers see
  every key first: `dragndrop.DragLayer.dispatchKeyEvent` (ZUX Home; overview's arrows aside, to
  its drag controller then up) and `TaskbarOverlayDragLayer.dispatchKeyEvent` (back and Escape).
  `ZuiSystemShortcuts.REMOVE_ITEM` shows only for an item with an id, or in the dock.
- **The home screen's drag:** a drag listener's `Workspace.onDragStart(DragObject, DragOptions)`
  sees every drag of ZUX Home's controller; the source is the `Workspace`, the `Hotseat`, a
  `Folder` or a drawer. ZUI's drop targets are asked newest first (`DragController.e`).
  `Launcher.removeItem(View, ItemInfo, boolean deleteFromDb, String)`: an item in a folder leaves
  it (`removeFolderContent`), any other leaves its cell; then the database row goes (for a folder,
  with its contents). `Workspace.onDropCompleted` takes the cell away itself for a drop taken
  elsewhere (`ZuiEditModeCustom.canRemoveWorkspaceItem`). A group dragged in edit mode is in
  `DragObject.multiDragSupport.selectedViews`.
- **Item types:** `ItemInfo.itemType` 0 is an app; ZUI's stand-ins for our folders' apps
  (`makeWorkspaceItem`) have no id (-1), so `REMOVE_ITEM` is never offered for them.

## A folder's app back in, the drag picture and what a home page draws itself (read 2026-10-18)

For 0.0.278, from the owner's material on 0.0.277 (LSPosed zip 21:30:29, probe 21:31:01, videos
21:24-21:31) and ZUX Home 18.2.0.0375 decompiled.

- **An app back into the folder it came from:** `Folder.beginExternalDrag` adds an empty place
  at the end and opens the folder - on ZUI's home screen the folder icon's open alarm does this
  for the app's own folder too. `Folder.onDrop` with the folder itself as the drag's source puts
  its own view (`t`, the one `onDragStart` took off its pages) back at the new rank (`p`).
- **The drag picture:** `DragPreviewProvider.createDrawable` draws the view at its `scaleX`
  through `drawDragView(Canvas, float)` (jadx shows `h`) into a hardware bitmap the size of
  `getSourceVisualDragBounds` plus `blur_size_medium_outline` (and, for a folder that is not big,
  `blur_size_medium_outline_folder_diff`), and returns it as a `FastBitmapDrawable`. `DragView`
  puts it in an `ImageView` of its intrinsic size and scales itself; `getPreviewBitmap` goes
  through `Utilities.drawableToBitmap`, which takes any `Drawable`. Nothing casts a folder's drag
  picture: `Workspace` and `TaskbarDragController` look only at a `BubbleTextView`'s icon.
- **Hardware bitmaps:** ZUI's icons are hardware bitmaps (`BitmapRenderer.USE_HARDWARE_BITMAP`),
  which a software `Canvas` cannot draw. `PreviewItemManager.drawParams` catches the error, so a
  folder drawn on a software canvas comes out as its background alone. ZUI draws its pictures
  through a `Picture` (`BitmapRenderer.createHardwareBitmap`): its canvas records hardware bitmaps
  (`onHwFeatureInSwMode`) and `Bitmap.createBitmap(Picture)` renders it on the GPU.
- **What a home page draws itself**, with no view of its own:
  - `CellLayout.onDraw`: its background; each `DelegatedCellDrawing` of its list (`j`,
    `drawUnderItem`) at the drawing's `mDelegateCellX/Y`; its folder leave-behind
    (`PreviewBackground` `k`, `drawLeaveBehind` in a translucent grey, `S`) while its
    `mDelegateCellX` is 0 or more. `dispatchDraw` draws the drawings' `drawOverItem`.
  - `visualizeGrid`, while flag `w` or `x` is set: the drop outlines (cells `o`, alphas `p`).
  - A `PreviewBackground` joins the list as a folder's accept ring (`n`,
    `addDelegatedCellDrawing`) and leaves it at rest (`m`). The leave-behind is set only in the
    dock (`ShortcutAndWidgetContainer.drawFolderLeaveBehindForIcon`, container type 1).
  - The probe lists all three for each page ("drawn over a cell", "leave-behind", "outline").

## The controller's focus mark and ZUI's popups (read 2026-10-18)

For 0.0.279, from ZUX Home 18.2.0.0375 decompiled.

- **The drawer's focus mark:**
  - `ActivityAllAppsContainerView` adds a `FocusedItemDecorator` to the list. It is a
    `SimpleFocusIndicatorHelper`, whose `viewToRect` is the view's left, top, right and bottom
    in its parent.
  - It hands the helper to its adapter (`setIconFocusListener`, kept in
    `BaseAllAppsAdapter.mIconFocusListener`), which sets it on each app it binds.
  - The mark is a stroke in `Utilities.getFocusRectColor` (`focused_background`, or the
    system's accent with Monet on), `focused_background_stroke_width` 2 dp, corners
    `focused_background_radius` 20 dp. `shouldDraw` needs the view attached.
- **Popup rows and focus:**
  - Text rows (`deep_shortcut_zui`: `DeepShortcutView` on `middle_item_primary_zui`;
    `system_shortcut` on `ic_popupcontainer_bg_new`) have plain shapes behind them, with no
    focused state.
  - The icon buttons (`system_shortcut_icon_only_zui`, style `PopupItemIconOnly`) have
    `selectableItemBackgroundBorderless`, a ripple that shows focus.
  - `PopupContainerWithArrow` makes itself focusable in touch mode as it opens.
- **A folder's hold menu** is `FolderIcon.startLongPressAction` → `showForIcon(this)`. Triangle
  on one of ZUI's own folders goes there: it is neither one of ours nor an app.
- **Recents and the pages:** in ZUI's recents the pages' icons are faded but the pages
  themselves still draw (`CellLayout.onDraw`: cell drawings, leave-behind, `visualizeGrid` with
  its outlines and `MultiDragExt` cells). A mark seen only in recents is the page's own
  drawing.
- **The dock's predictions:** `HotseatPredictionController.onDragStart` adds outline drawings for
  predicted icons. `onDragEnd` calls `h(true)`, which is empty in this build, so they are
  removed only at the next drag's start (`s` → `r`). None were in the dock in the 21:31 probe.

## The drag picture's constructors and the taskbar's focusable window (read 2026-10-18)

For 0.0.280, from ZUX Home 18.2.0.0375 decompiled.

- **`DragView` is built in three steps.** `DragView(ctx, Drawable, regX, regY, initial, onDrop,
  growth)` calls `DragView(ctx, View, w, h, regX, regY, initial, onDrop, growth)`, which calls
  `DragView(ctx, View, w, h, regX, regY, initial, onDrop, SizeF, boolean)`. The last one:
  - sets the end scales `g` and `D` (`(w + growth) / w`);
  - sets the scale to `initial`;
  - adds the 150 ms growth animator (`n`: from `initial` to `g`).

  A hook on all constructors runs after each of the three. `TaskbarDragView` is a `DragView`
  whose `animateTo` scales to `mScaleOnDrop`.
- **The taskbar's window and keys:**
  - `TaskbarActivityContext.setTaskbarWindowFocusable(focusable, ime)`:
    - true clears `FLAG_NOT_FOCUSABLE` and `FLAG_NOT_TOUCH_MODAL`, and with `ime` also
      `FLAG_ALT_FOCUSABLE_IM`, so the window then takes every touch;
    - false sets both back.
  - ZUI calls it from `onPopupVisibilityChanged`: still true while a folder of its is open
    (`getOpenView(this, 1)`). It also calls it from a folder's state (open → true) and for the
    IME.
  - `TaskbarDragLayer.dispatchKeyEvent` gives back's release to the top open view that can take
    it, and passes every other key on.
  - The bar's window is a navigation-bar panel (type 2024) above every app, so while it is
    focusable it keeps the keys from the app below.
- **Back over the taskbar's drawer:** ZUX Home takes back through callbacks, and in the
  taskbar's drawer the drawer's sheet registers one (`TaskbarAllAppsSlideInView`). ZUI's
  popups (`ArrowPopup.show`, closed by `handleClose`/`closeComplete`) register none, so back
  closes the drawer with a popup open in it.
- **Blur areas behind the launcher's window:**
  - `Launcher.updateAreaBlur` sends `SurfaceControl.Transaction.setBlurRegions` for every
    `LauncherBlurAreaProvider` (`addBlurAreaProvider`) whose `LauncherBlurAreaData` has a
    radius, an alpha, a non-empty rect and `isValidate`. SurfaceFlinger draws them behind the
    window, so no view or probe of the window's tree shows one.
  - Providers:
    - big folders (`FolderIcon.addBlurProvider`, only when `isBigFolder` and folder blur is on;
      areas on the current page only, `screenId == currentScreenId`, and all of them in
      overview);
    - ZUI's search widget;
    - the dock: `ZuiHotseat.getBlurAreaData`, updated in `B0`/`onOverlayScrollChange` when
      `BlurUtils.isDockDynamicBlurEnable`. Its rect is the pill rect `z0` moved by the dock's
      scale (pivot `H0`/`I0`) and its place on the screen (`getBlurRect`). Its alpha is the
      dock's alpha × the drag layer's (`getBlurAlpha`), not its drawing.
- **The list's focus mark is a decoration:** `FocusedItemDecorator.onDrawOver` draws after the
  rows and is not clipped by `clipToPadding`, which clips only the children.
- **Popup icon buttons:** the `PopupItemIconOnly` ripple (`selectableItemBackgroundBorderless`,
  `colorControlHighlight` `popupColorTertiary`) shows no visible focus on this build.

## App info, window options, the bar's focus and the controller's buttons (read 2026-10-19)

For 0.0.283, from ZUX Home 18.2.0.0375 and `services.jar` 16 decompiled.

- **App info closes ZUX Home's drawer only.** `SystemShortcut.AppInfo.onClick`:
  - in tablet desktop mode, on the bar (`TaskbarActivityContext.isInDesktopMode`), dismisses
    its menu after 500 ms, else at once (`dismissTaskMenuView`);
  - starts Settings (`PackageManagerHelper.startDetailsActivityForInfo`);
  - for a `Launcher` target in `ALL_APPS` or `OVERVIEW`, sets the rest state to `NORMAL` and
    calls `returnToHomescreen`.

  The taskbar's drawer (`TaskbarOverlayContext` target) is left open, and its window is above
  every app. `TaskbarOverlayController`'s task-stack listener, which in AOSP hides the drawer
  when a task changes, is empty here.
- **Floating window and split screen in ZUI's menus:**
  - ZUX Home: `QuickstepLauncher.getSupportedShortcuts` puts `ZuiSystemShortcuts.FLOAT_OPEN`
    first, then one `QuickstepSystemShortcut.getSplitSelectShortcutByPosition` factory per side
    (`n5`, tablets only). That factory makes a `SplitSelectSystemShortcut` (a `SplitShortcut`),
    and none in OV desktop mode or for apps in `QSS_NO_SPLIT`.
  - The bar (`TaskbarPopupController.s`): out of desktop mode `FLOAT_OPEN` (its `E` makes a
    `ZuiSystemShortcuts.FloatOpen` for an app that can float), then
    `TaskbarUIController.d` (`TaskbarSplitShortcut`, a `SplitShortcut`).
  - Both `showForIcon`s map the factories to a list and hand it to
    `ZuiPopupContainerWithArrow.populateAndShowRowsZui(View, int, List, List)`.
- **The bar's window on a popup or folder:**
  - `onPopupVisibilityChanged(b)` calls `setTaskbarWindowFocusable(true, true)` while a folder
    is open (`getOpenView(this, 1)`), else `(b, false)`. The popup's close posts
    `onPopupVisibilityChanged(false)` to the drag layer.
  - A folder's state listener (`TaskbarActivityContext.c`) calls `(true, true)` when it is
    open (state 2), and posts `setTaskbarWindowFocusableForIme(false)` when it is closed
    (state 0). That calls `(false, true)` unless a folder is still open.
  - A view removed with the focus in it hands the focus to the window's first focusable view.
- **Folders' names take the focus.** `Folder`'s name is an `ExtendedEditText`, and its focus
  starts the rename.
- **Full screen, in the system:**
  - `DisplayPolicy.topAppHidesSystemBar(int type)` is false with no top full-screen opaque
    window, or when the type is shown by force. With ZUI's OV freeform on the default display
    it reads the top non-freeform window. Otherwise it is whether the top window asks the bar
    hidden.
  - `PhoneWindowManager` keeps `mDefaultDisplayPolicy`, `mTopFocusedDisplayId` (volatile) and
    `isKeyguardShowingAndNotOccluded()`, all public.
- **Home:**
  - The bar's Home key runs `TaskbarNavButtonController.l` (navigateHome): ZUI's
    learning-launcher overlay, `closeSystemWindowsAsync(homekey)`, the callbacks'
    `onNavigateHome` and ZUI's `onHomeClick`.
  - `BaseActivityInterface.closeOverlay` hides the taskbar's drawer (`hideOverlayWindow`).
  - The system's `launchHomeFromHotKey(display)` starts home without any of that.
- **Joystick events:** no view of ZUX Home handles one (`onGenericMotionEvent` in
  `BubbleTextView`, `PagedView` and `Folder` reads pointers only). ZUI sets
  `OnGenericMotionListener`s on items and nav buttons, never on a window's root.
  `ActivityAllAppsContainerView.onAttachedToWindow` is declared there, and
  `getActiveRecyclerView` gives the list shown.

## HeliBoard, the owner's keyboard (read 2026-10-19)

For 0.0.285, from HeliBoard's public source (`Helium314/HeliBoard`, main at 2026-10-18,
4.3-beta1, GPL; read only, nothing copied). It is the keyboard in use on the tablet
(`helium314.keyboard/.latin.LatinIME`) and ZUI's `desktop_ime_default`.

- **Release builds** shrink with R8 (`proguard-android-optimize`) but `-dontobfuscate`: class,
  method and field names are kept. A small getter can still be inlined away, so each read falls
  back to its field: `Key.mX`, `mY`, `mWidth`, `mHeight`, `mCode`, `mBackgroundType`;
  `KeyboardView.mKeyboard`; `Keyboard.mSortedKeys`; `KeyboardSwitcher.mKeyboardView`;
  `Settings.sInstance.mSettingsValues`.
- **Keys reach it first.**
  - While a keyboard is up, every key goes to it before the app (`ImeInputStage`), the left
    stick's synthesized arrows included.
  - `LatinIME.onKeyDown` and `onKeyUp` hand them to `KeyboardActionListenerImpl`, which decodes
    only hardware keyboards (`mEnableHardwareKeyboard`).
  - Back, the fallback of a controller's B, closes the keyboard (`InputMethodService`).
- **Touch:**
  - `MainKeyboardView.onTouchEvent` passes to `processMotionEvent(MotionEvent)`, which hands each
    pointer id to its `PointerTracker` (`getPointerTracker(id)`, made on demand).
  - The tracker does the press, the preview, long-press popup keys (`mPopupKeysPanel`, a
    `PopupKeysKeyboardView` laid at `mOriginX`/`mOriginY`, which the same pointer's moves pick
    in) and repeats.
  - Its `KeyDetector` takes the view's padding off, and adds back `getVerticalCorrection`.
  - A down within `mTouchNoiseThresholdTime` of the last up, close by, is dropped as noise.
- **Keys:**
  - `Keyboard.getSortedKeys` lists them top-left to bottom-right, with `Key.Spacer`s among them.
  - `Key.getX/getY/getWidth/getHeight` are in the keyboard's coordinates.
  - The action key's code is Enter only for a plain Enter (`KeyLabel.getActionKeyCode`); its
    background type is always `Key.BACKGROUND_TYPE_ACTION` (3).
  - Codes: delete -7, the cursor arrows -21 and -22, space ' ', Enter '\n'.
- **The rest of its window:**
  - `LatinIME.mInputView` (an `InputView`, whose `onInterceptTouchEvent` sees every finger) holds
    `mSuggestionStripView` (word `TextView`s and toolbar `ImageButton`s, its own click and long
    click).
  - The toolbar sends codes through `KeyboardActionListener.onCodeInput(code, x, y, repeat)`.
- **Colours:** `Settings.getValues().mColors.get(ColorType.X)`; `ACTION_KEY_BACKGROUND` is the
  theme's accent.
- **Shift and caps lock:**
  - Shift (`KeyCode.SHIFT`, -11) is a key of its layouts. `KeyboardState` makes a tap shift
    once, a double tap lock, and a held shift chord with the next keys.
  - Caps lock (`KeyCode.CAPS_LOCK`, -13) is seldom on a layout; `KeyboardState.onReleaseKey`
    toggles the lock.
  - A key reaches the listener as `onPressKey(code, repeat, pointers, HapticEvent)`, then
    `onCodeInput(code, x, y, repeat)`, then `onReleaseKey(code, sliding)`.
- **Is the keyboard up, from the system:** `DisplayPolicy.mDisplayContent` (public final),
  `DisplayContent.mInputMethodWindow` (a public `WindowState`), and `WindowState.isVisible()`.

## ZUI's sidebar and its AI service (read 2026-10-15, from the owner's ANR traces)

- `com.zui.freeform.sidebar` listens to every drag (`FloatingOnDragListener.onDrag`) and on its
  main thread asks ZUI's AI service which apps take the drag: `TransferService.updateAIList` →
  `TransferUtils.getAIIntentList` → `AIServiceProxy`/`AIServiceHelper.getInteractTypeForSE`, which
  waits on a `CountDownLatch` with no time limit. Without `com.zui.ai.aiservice` (removed on the
  owner's tablet) no answer comes: every drag freezes the sidebar for 5 s and Android reports it
  not responding. The sidebar runs as uid 1000.

## Two USB-C ports: which one charges (`services.jar` 16)

- The kernel picks the port that powers the tablet; Android does not. With both ports in use it
  raises a uevent `DOU_USB=usb2port`, and `com.android.server.usb.DualPortUsbManager`
  (`ZuiDualPortDialogEventObserver`) only shows "The long side USB-C port takes priority when both
  ports are connected".
- `DualPortChargingObserver` only watches: both ports `sink` → broadcast
  `com.lenovo.action.CHARGE_INFO`, `dual_port_charging=true`. It sets nothing.
- `persist.sys.zui.usbport.status` names the port that is host and source, as information.
- Bypass charging (Game Assistant, `ItemBypassCharging`) writes
  `/sys/class/qcom-battery/batt_charge_bypass_en` (and `charging_enabled`,
  `lenovo_supply/bq2589h-charger/user_charging_enabled`). It applies to whichever port charges.
  On this build Game Assistant writes no file (`bypassWriteSetting` is true): it calls
  `android.hardware.battery.ZuiBatteryManager.setBypassChargingStatus(boolean)`, which
  `ZuiBatteryManagerService` turns into a charging-disabled vote. The service lets uid 0 or 1000,
  or any system app, call it, so ZUX Home can, and the tray's battery menu does
  (`hook/panel/Bypass`). The service turns bypass off at every boot (`init`).
- The kernel's dual-port driver is `/devices/virtual/douusb/usbc1c2`. Its uevents carry
  `DOU_USB=usb1or0port` when it re-arbitrates the ports, and `usb2port` / `c2dpin` for ZUI's
  dialogs. The owner's probes (2026-10-10, hub on the long-side port, 68 W charger on the USB 2.0
  port) show the result. Bypass turned on with the charger at 8.5 V × 2.5 A and the battery at
  0 A. About 15 s later the USB 2.0 port's input (`wireless`) went offline, and the tablet ran on
  the hub's 5 V at 0.4-1 A, with the battery making up the rest.
- On this tablet `BATTERY_PROPERTY_CURRENT_NOW` and the `battery` supply's `current_now` are
  positive when the battery gives current; the `qcom-battery` `fg*_current` nodes are the
  opposite.
- The driver's folder has no control: its only writable file is `uevent` (1.0.179's probe,
  three times). The port choice is the kernel's.
- The owner reports that bypass does hold with both cables in (0 mA, "Not charging AC"), so the
  5 V hand-over seen in the probes is not the whole story: what turns charging back on is
  traced from 1.0.182.
- The charger is held back by Qualcomm's thermal-engine, not by ZUI:
  `thermal-engine_battery_0.conf`, `[MON-BATTERY-USER]`, sensor `quiet-therm` (the skin),
  sampled every 2 s. It sets the `battery` cooling device to level 7 at 30 °C, then 11 at 32,
  13 at 34, 15 at 36, 16 at 38 and 20 at 49. Every probe of 2026-10-10 had it at 16 of 20, with
  quiet-therm near 44 °C. During 3DMark with bypass on, the input was 2-3 W (8.9 V × 0.35 A,
  then 5 V × 0.4 A) and the battery gave the rest, about 1.6 A.
- In bypass the battery status is 4 (not charging); ZUI's battery service logs it as
  `[bypass, bp]:[true, ...]` in `LongtimeChargingProtectController`.

## The module's hooks against ZUX Home 18.2.0.0375

Every class and method the module hooks by name is present in this version:

- `com.android.launcher3.taskbar.TaskbarView` - `updateItems`, `updateHotseatItems`
- `com.android.launcher3.taskbar.TaskbarModelCallbacks` - `bindRecentUsedApps`
- `com.android.launcher3.taskbar.NavbarButtonsViewController` - `setNavButtonContainerGravity`
- `com.android.launcher3.taskbar.TaskbarBackgroundRenderer` - `draw`, `getBackgroundHeight`
- `com.android.launcher3.taskbar.TaskbarActivityContext` - `createDefaultWindowLayoutParams`
  (the monitor's bar is the window titled `Taskbar_dp`); `TaskbarActivityContextDp` -
  `getDefaultTaskbarWindowSize`; `TaskbarInsetsController` - its two `Insets` answers for a side,
  found by shape (`e(int, int)`, `f(int, int, int)` here). Only with the bar set to the top.
- `com.android.launcher3.views.ScrimView` and the drawable `drag_handle_indicator`
- ZUI's start menu on the monitor is Launcher3's taskbar drawer (`TaskbarOverlayDragLayer`, the
  `bottom_sheet_background` sheet), in a full-screen window. It assumes a bar at the bottom twice:
  `AbstractSlideInView.setTranslationShift` slides the sheet down to close it, and
  `TaskbarAllAppsContainerView.setInsets` sets the foot to the bar's height when `isInDpMode`. With
  the bar at the top, both are decided the other way (`hook/drawer/DrawerFromTop`).
- The monitor's navigation keys: `DpModeNavbarButtonsViewController.init` lays `end_nav_buttons`
  at the start with a margin, once. Our Start sits in that margin and the keys move along by its
  width (`hook/taskbar/TaskbarStart`).
- `com.zui.launcher.uiextend.ZuiHotseat` - `dispatchDraw`, `onLayout`
- `com.zui.launcher.taskbar.ZuiTaskbarSearchContainer`, `com.zui.launcher.taskbar.TaskbarActivityContextDp`
- `com.zui.launcher.dpmode.secondarydisplaydp.RecentsDragLayerDp`
- `com.zui.launcher.secondarydisplay.SecondaryDisplayLauncher`
- 0.0.277: `com.android.launcher3.folder.Folder.X0(boolean)` (renamed in each build: found by name
  and parameter, logged when missing), `AbstractFloatingView.closeAllOpenViewsExcept(ActivityContext,
  boolean, int)`, `dragndrop.DragLayer.dispatchKeyEvent`,
  `taskbar.overlay.TaskbarOverlayDragLayer.dispatchKeyEvent`, `Workspace.onDragStart` and
  `onDragEnd` (the home screen to the bar).
- 0.0.278: `graphics.DragPreviewProvider.drawDragView(Canvas, float)` called (by name, else by
  its parameters) to draw a held drawer folder's picture at its shown size; `Folder.getItemCount`
  read when ZUI asks to dissolve one of our folders.
- 0.0.279: `BaseAllAppsAdapter.mIconFocusListener` read (by name, else by type);
  `Utilities.getFocusRectColor(Context)` called; `DragController.isDragging` and `Folder.isOpen`
  / `close(boolean)` at a drawer drag's end.
- 0.0.280: `taskbar.TaskbarDragLayer.dispatchKeyEvent` and `dispatchTouchEvent`,
  `TaskbarActivityContext.setTaskbarWindowFocusable(boolean, boolean)` (hooked and called),
  `onPopupVisibilityChanged(boolean)` called, `AbstractFloatingView.getTopOpenView` read.
- 0.0.281: `popup.ArrowPopup.show`, `handleClose`, `closeComplete`.
- 0.0.282: `ZuiHotseat.getBlurAreaData` (its result replaced while the dock's drawing is held
  back), `keyboard.FocusedItemDecorator.onDrawOver` (clipped), `Launcher.getBlurAreaProvider`
  read by the probe.
- 0.0.283: `popup.SystemShortcut$AppInfo.onClick` (after: its `mTarget` read),
  `ZuiPopupContainerWithArrow.populateAndShowRowsZui` (a key-opened menu's list without
  `ZuiSystemShortcuts$FloatOpen` and `splitscreen.SplitShortcut`),
  `ActivityAllAppsContainerView.onAttachedToWindow` and `getActiveRecyclerView`, `Folder.getOpen`,
  `TaskbarPopupController.showForIcon` from the bar's `mControllers`.
- 0.0.285, in HeliBoard's process: `LatinIME.onKeyDown`, `onKeyUp`, `onFinishInputView`,
  `onWindowHidden`; `MainKeyboardView.setKeyboard` and `processMotionEvent` (called);
  `InputView.onInterceptTouchEvent`; `PointerTracker.getPointerTracker` and `mPopupKeysPanel`.
- 0.0.287: HeliBoard's `KeyboardActionListener.onPressKey`, `onCodeInput`, `onReleaseKey` (caps
  lock); in the system, `DisplayPolicy.mDisplayContent`, `DisplayContent.mInputMethodWindow`,
  `WindowState.isVisible()` (read on L1/R1).
- 0.0.305 (Full screen on the monitor):
  - In ZUX Home: `TaskbarInsetsController.updateInsetsTouchability` (after: only the edge strip
    while the bar is away), `getContext`, `getGameMode`,
    `onTaskbarOrBubblebarWindowHeightOrInsetsChanged`. `TaskbarActivityContext.enterGameMode`,
    `exitGameMode`, `isTaskbarWindowFullscreen`, `getDragLayer`, `mControllers` and
    `TaskbarControllers.taskbarInsetsController` are called or read. All keep their names.
  - In SystemUI: `OvHandleMenu`'s constructors (after: `menuGroup2Height`, `menuWindowHeight`,
    `taskInfo`, `context`), `DesktopModeWindowDecoration.ovOnAssistContentReceived` (after:
    `mOvHandleMenu.handleMenuView.handleMenuRoot`), `closeHandleMenu` and the three-argument
    `relayout` called. `OvCaptionBarObserver.mInstance` is read. The seven-argument `relayout`
    already hooked by `WindowCaptions` gets an after-hook for the trace (`mRelayoutParams`,
    `mResult.mRootView`).

Class names like these survive ZUI's R8 pass; fields and most private methods are renamed in
every build, which is why the module finds those by type and shape, not by name.

Checked again on 2026-10-09, against every class and method name in the module's launcher-side
hooks:
- All found, except the alternative names some lookups try as fallbacks. Examples are the
  stock-unlock list's `com.zui.launcher.Launcher` and `com.zui.launcher.Workspace`, and Launcher3's
  `taskbar.customization.TaskbarBackgroundRenderer`. Those lookups move on to the next name.
- `IActivityTaskManager.setTaskWindowingMode`, which recents used to make a windowed recents full
  screen, is not in this firmware. The owner's logs said "no setTaskWindowingMode on this build".
  That fallback is gone; the launch options keep recents full screen.

## The mouse's screen and the lock screen on other screens (read 2026-11-23)

- **The mouse's screen** is ZUI's `InputManagerCallback.getPointerDisplayId()`: in work mode (PC mode) `OVDesktopController.getPcDesktopModeDisplayId()`, which is 0; otherwise 0 unless the window manager's `mForceDesktopModeOnExternalDisplays` is set, then the topmost screen that is on and freeform, else the first external one. Displays that are off are skipped, so Sleep, which turns the monitor off too, gives 0.
- `OVDesktopController.enterExternalDisplayDesktopMode()` sets that flag (with per-display focus, `force_resizable_activities` and `enable_non_resizable_multi_window`); `exitExternalDisplayDesktopMode()` clears them. Both run from its Settings observer on `zui_dp_display_pc_mode`. The path for a screen added after boot (`prepareEnterExternalDisplayDesktopModeInternal`) sets `sIsUnderExternalDisplayDesktopMode` but not the flag, and a screen there before boot is skipped until `sBootCompleted`.
- The input system asks that rule only when the screens change: `InputManagerService.setDisplayViewportsInternal` (from the display manager's thread) and ZUI's `updateProjectionMode`. Its `getNonOverriddenPointerDisplayId` looks first at Motorola desktop viewports (`MotoDesktopManager.isDesktopSupported()`).
- **The lock screen on other screens** is SystemUI's `KeyguardDisplayManager.showPresentation(Display)`, which ZUI extends (`ZuiKeyguardDisplayManager`). It uses Motorola's Smart Connect lock screen, `com.android.keyguard.smartconnect.MotoKeyguardPresentation`, when `SystemUIFeatures.isEnabled("feature_zui_smart_connect_keyguard")` and `MotoDesktopManager.isDesktopOrMobileUiMode(display)` both hold (the second needs `ro.product.motodesktop=1` and the display flags 0x200000 with 0x100000, 0x800000 or neither). Otherwise it uses Android's clock, `ConnectedDisplayKeyguardPresentation`.
- The Smart Connect one inflates `kg_password_view_presentation`, `kg_pin_view_presentation[_land]` or `kg_pattern_view_presentation` (`PtKgSecurityView`, `PresentationKg*View`). It unlocks through `KeyguardUpdateMonitor.onExternalUnlockAuthenticated`, which `RDPUnlockController` turns into wake and unlock, or the bouncer. AOSP's `ShadeWindowGoesAround` and `ShadeDisplaysRepositoryImpl` are there too.

## The mouse after the screens wake, the tablet's home, a window opening another app, title bar shades, the monitor's lock screen (read 2026-11-24)

- **The window manager takes a screen's power state after the input system.** The display manager hands the input system the new viewports (`setDisplayViewportsInternal`), which asks the mouse's rule at once; the window manager takes the screen's new `DisplayInfo` later, in `DisplayContent.onDisplayInfoUpdated(DisplayInfo)` (it reads the old `mDisplayInfo.state`, calls `updateDisplayInfo`, then the new one). So as the screens wake the rule still sees the monitor off (`state` 1) and gives the tablet, and nothing asks again (17:13:54-56 and 16:34:41 on 2026-11-24).
- **Every home query becomes the monitor's launcher while ZUI's focus is the monitor.** `ComputerEngine.queryIntentActivitiesInternal`: with no component, the monitor desktop on (`isUnderExternalDisplayDesktopMode`, `isExternalDisplayDesktopFeatureEnabled`) and a `HOME` or `SECONDARY_HOME` category, the component becomes `ZUI_EXTEND_DESKTOP_LAUNCHER_*` when `getOVDesktopControllerInternal().getCurrentFocusDislayIdWhenUnderExtendDisplay()` equals `getExternalDisplayDesktopDisplayId()`. That check is `getCurrentFocusDislayIdWhenUnderExtendDisplayInternal()`, the top focused display - not the screen the home is for. `RootWindowContainer.startHomeOnTaskDisplayArea(int, String, TaskDisplayArea, boolean, boolean)` resolves the tablet's home with `resolveHomeActivity` (through `ActivityTaskSupervisor.resolveIntent`, on the same thread), so Home on the tablet with the focus on the monitor gave `com.zui.resolver/.ResolverActivity`. The only other reader of the check is the window manager's keyboard shortcut handler (`handleKeyBoardFullWINUPDOWNEvent`).
- **A screen opened inside another app's window changes that window.** `TaskDisplayArea.getOrCreateRootTask(ActivityRecord, int windowingMode, int activityType, boolean onTop, Task candidate, Task source, ActivityOptions, int launchFlags)`: when it reuses a root task and the mode it worked out differs, `task.setRootTaskWindowingMode(mode)` - on the monitor that mode is floating, so a maximised opener went floating. `LaunchParamsController.layoutTask(Task, WindowLayout, ActivityRecord, ActivityRecord, ActivityOptions)` then lays it out again; ZUI skips it ("do not layoutTask") only when `isUnderPcDesktopMode() || isInZuiDesktopMode()`, not on the monitor. `Task.mHasBeenVisible` is public.
- **ZUI's light or dark sampling under its pill is the tablet's only.** `OvCaptionHandleCompositionSamplingListenerHelper` (luma above 0.5 is light) logs "not support none default display" for any other screen. The floating bar's colour comes from the lists `OvDesktopModeWindowDecorationViewHolder.bindData` is given, or it is see-through over the app's own top. The app's word on its top is `TaskDescription.getSystemBarsAppearance()` (`APPEARANCE_LIGHT_STATUS_BARS` 8, `APPEARANCE_LIGHT_CAPTION_BARS` 256) and `getStatusBarColor()`, both hidden.
- **The monitor's lock screen, as 0.0.331's trace found it:** `feature_zui_smart_connect_keyguard` on, `MotoDesktopManager.isDesktopSupported()` true (Ready For is installed), `RDPUnlockController` running; only `isDesktopOrMobileUiMode(display)` is false for the monitor (type 2, flags 0x8b, its number new at each plug: 2, 5, 7). jadx could not decompile `KeyguardDisplayManager.showPresentation`; its lost blocks say "if (r4 != null) goto" before Android's clock, so ZUI makes `MotoKeyguardPresentation` first and the clock only without it. With that check true, the earlier "mirror display" check also asks `shouldShowSystemDecors(displayId)`, true while ZUI's monitor desktop is on. `MotoKeyguardPresentation` is a `TYPE_KEYGUARD_DIALOG` presentation (2009); its `onCreate` writes `policy_control` (immersive pre-confirm) once, reads `MotorolaSettings$Global` `desktop_font_size_scale`, and the password goes through `LockPatternChecker.checkCredential`, then `handleExternalAuthenticated`.

## The tablet's home, title bars on the monitor, and the monitor's lock screen at boot (read 2026-11-24, second pass)

- **Android skips a saved HOME choice that names a home that is off.** `ComputerEngine.findPreferredActivityBody` walks the saved choices for the intent; for one whose activity is not in the result list it goes on to the next, and for a HOME intent it never drops or re-sets it (the "Result set changed" drop is for other intents). With none left, the result is the chooser (`com.zui.resolver/.ResolverActivity`, ZUI's) although `cmd role get-role-holders android.app.role.HOME` names `com.zui.launcher`. ZUX Home's manifest has four HOME activities - `drawer.NormalLauncher` (enabled), `drawer.DrawerLauncher`, `drawer.CustomModeLauncher`, `tianjiao.LearningLauncher` (disabled) - and turns them on and off by mode; `SecondaryDisplayLauncher` is SECONDARY_HOME only. Android's own default home is `PackageManagerInternal.getHomeActivitiesAsUser(List, int)`: the home role holder's first home among the candidates (`mDefaultAppProvider.getDefaultHome`). `RootWindowContainer.resolveHomeActivity` prepares its answer with `mService.getAppInfoForUser`.
- **A chooser's own list goes through ZUI's rewrite**: with ZUI's focus on the monitor, `cmd package query-activities` of HOME gave only `SecondaryDisplayLauncher` (probe 19:18:30), and at 19:16:32 the chooser started it on the tablet.
- **Android samples the screen only on the default display.** `CompositionSamplingListener.register(listener, displayId, stopLayer, area)` checks `displayId == 0` ("default display only for now") - which is why ZUI's caption sampling (`OvWindowDecorationInjector.setupOvCaptionInsets`, the pill's area of `ov_window_decor_caption_bar_width_pad`) stops at "not support none default display". ZUI's floating bar colour (`OvDesktopModeWindowDecorationViewHolder.bindData`): white or dark from its customise list, the task's background colour from its top list, else none - see-through over the app.
- **A task's own pixels** can be read from SystemUI: `ScreenCapture.captureLayersExcluding(layer, crop, scale, format, exclude[])`, as Shell's `common.ScreenshotUtils.takeScreenshot` captures a task; the decoration has `WindowDecoration.mTaskSurface`, `mDecorationContainerSurface` and `mViewHost` (`getSurfaceControl()`).
- **The app's own top reaches the task description** through `Window.WindowControllerCallback.updateSystemBarsAppearance` (`Activity.mTaskDescription.setSystemBarsAppearance`) and `Task.setTaskDescriptionFromActivityAboveRoot` - only when the app asks for a light status bar; FLOW gives none.
- **The monitor's lock screen at boot.** ZUI's monitor desktop needs the first unlock (ZUX Home is not direct-boot aware), so at the first lock the window manager shows no decorations on the monitor and the mouse's rule gives the tablet. With Motorola's check answered, `KeyguardDisplayManager.showPresentation`'s mirror check `mWindowManagerService.shouldShowSystemDecors(id)` (the `IWindowManager` proxy) refuses it.
- **ZUI's own monitor lock screen** is `ConnectedDisplayKeyguardPresentation`: the current clock of ZUI's `ClockRegistry` (`createCurrentClock()`; Android's own face here - see the third pass below), placed by its `setClock` (large face, `ClockEventController.setClock`, `largeClockOnSecondaryDisplay`), run by its `onAttachedToWindow` / `onDetachedFromWindow`; or, with `feature_zui_dpmode` and an external display in ZUI's projection manager, ZUI's DP layout `keyguard_presentation_dp` (a padlock, a hint, ZUI's status bar clock and battery). It is made by `KeyguardDisplayManager.mConnectedDisplayKeyguardPresentationFactory.create(display)`. Motorola's lock screen's pad style is the theme's `numPadKeyStyle` (`PTNumPadKey`, in `Theme.SystemUI.MotoKeyguardPresentation`); ZUI's tablet's is `NumPadKey` in `Theme.SystemUI`, a dialog theme.
- **The steps of a launch's calculation** are `LaunchParamsController.mModifiers`, each a `LaunchParamsModifier.onCalculate(task, layout, activity, source, options, request, phase, current, result)`: `TaskLaunchParamsModifier` and `DesktopModeLaunchParamsModifier` here.

## The mouse that dies after a sleep, the lock screen's clock, Motorola's desktop in the framework (read 2026-11-24, third pass)

- **ZUI turns its monitor desktop's setting off at every boot.** `OVDesktopController.SettingsObserver`'s constructor writes `zui_dp_display_pc_mode`, `zui_pc_desktop_mode2` and `zui_external_display_desktop_mode` to 0 before it starts watching them; the monitor's desktop sets the first to 1 only once it is up, after the first unlock (ZUX Home is not direct-boot aware). So until then the setting says nothing about the monitor: "not unlocked since boot" (`UserManager.isUserUnlocked()` in SystemUI, `UserManagerInternal.isUserUnlocked(0)` in the system) is the first lock's signal.
- **The dead mouse is ZUI's pointer across screens, not the kernel's** (read again 2026-11-24 over the last ten LSPosed zips). ZUI's `PointerAcrossScreen` feature (`LgsiFeatures`; `ZuiInputManagerInternal.initPointerAcrossScreenFunc`, which hands the input system `Settings.System projection_mode_last_value` through `updateProjectionMode` and `Settings.Global extend_screen_position` through `setExtendScreenPos`, and `InputManagerServiceDelegate.notifyPointerDisplayIdChange`, which writes `Settings.Global zui_pointer_display_change`) keeps in the native input code, for each mouse, the screen its pointer is on ("MDCP across screen", `MouseCursorController`, `PointerChoreographer.updateAccrossScreenCurrentPCState`). The one zip still holding the system's input lines at a death (2026-11-23 20:44:06): "notifyPointerDisplayIdChanged: MDCP across screen add pointer pointer displayId set to: 2", then "No mouse pointer controller found for display 0, device 15" - the mouse sent on to the tablet after its screen became the monitor, every event dropped; touch, focus and dispatch untouched, the kernel calling the mouse awake; a replug makes a new device. What moves the mouse's screen to the tablet and back is ZUI's rule skipping a screen that is off (`InputManagerCallback.getPointerDisplayId`: `state != 1`, else 0): every death on record follows such a flip as the screens slept and woke (20:06:24-26, 20:58:48, 20:05:11-56 and 0.0.331's 17:13:54 and 16:34:41, all 2026-11-23/24). The mouse was an input device before the first unlock (20:57:45), and this firmware's Advanced Protection has no USB hook: no USB lock. 0.0.336's USB reset was built on the wrong cause and is gone.
- **The focus moves the mouse too.** `InputManagerService.setFocusedDisplay(int i)` calls the native `setFocusedDisplay(i, i)` (`NativeInputManagerService.setFocusedDisplay(int, int)`, Motorola's: the focus and the mouse's screen; "setFocusedDisplay: pointer displayId set to: 0 0"), so the mouse follows every change of the focused screen - at a lock the tablet's lock screen takes the focus before the monitor's, and so does a dialog on the tablet - with the same drop after (22:13:11 on 2026-11-24). The native code reports the mouse's screen to `InputManagerServiceDelegate.notifyPointerDisplayIdChange(int)`, which writes `Settings.Global zui_pointer_display_change`. The screens' layout for crossing is `Settings.Global extend_screen_position` (3: the tablet below the monitor), the projection mode `Settings.System projection_mode_last_value`.
- **Screen savers and ZUI's standby mode.** The framework supports screen savers (`config_dreamsSupported`, `config_dreamsEnabledByDefault`, `config_dreamsActivatedOnDockByDefault` true; on battery false; on sleep false). ZUI's standby mode (`LgsiFeatures` `ZuiStandbyMode`; `com.android.server.dreams.ZuiStandbyModeService`, its switch `standby_mode_switch`, Lenovo's `com.lenovo.screensaver` clock and photo frame, started when charging, upright and the screen off) gates `PowerManagerService.handleSandman`: with `mZuiStandbyMode` and `ZuiStandbyModeManager.getSwitchForStandby()`, a screen saver starts only when `isDreamingAllowed` (set by `PowerManagerInternal.nap(time, wake, allowed)`) or dozing, so the screen timeout's own never does. A screen saver's activity is started by `ActivityTaskManagerService.startDreamActivityInternal` with `ActivityOptions.makeBasic()` and activity type 5 - no screen of its own.
- **When a screen saver starts** (read 2026-11-24 with the owner's 0.0.340 probes). `DreamManagerService.updateWhenToDreamSettings` builds `mWhenToDream` from `Settings.Secure screensaver_activate_on_sleep` (bit 2, "while charging"), `screensaver_activate_on_dock` (bit 1, "while docked") and `_on_postured` (bit 4); `dreamConditionActiveInternalLocked` then needs `mIsCharging` or `mIsDocked`, and docked is set only by `Intent.ACTION_DOCK_EVENT`, which a USB-C hub never sends. The power manager decides at the timeout: `shouldNapAtBedTimeLocked` is true with "on sleep", or "on dock" with `mDockState != 0`; otherwise the group dozes (`dozePowerGroupLocked`), and SystemUI's `DozeService` (the always-on display, a dream without a window) runs instead. `canDreamLocked` also needs `mIsPowered` (`mDreamsEnabledOnBatteryConfig` false). On the owner's tablet "When to start" was "while docked" (`mWhenToDream=1`, `mIsDocked=false`), so no screen saver ever started. Motorola's desktop power groups never nap (`isDesktopPowerGroupLocked`). ZUI's Standby switch is `Settings.Secure standby_mode_switch` (`ZuiStandbyModeService`).
- **A screen saver's activity.** The dream service asks for it once attached (`DreamService` → `ATMS.startDreamActivityInternal(Intent, int, int)`, which starts `DreamActivity` with `makeBasic()`, activity type 5, no screen, under `mGlobalLock`); `DreamController.attach` reports the start (`DreamManagerService.reportDreamingStarted`) right after the one-way `attach`, before that activity exists, and never for a preview, while `reportDreamingStopped` comes for every dream. Each screen's `DisplayContent.getOverlayLayer()` ("Display Overlays") sits above its windows; `SurfaceControl.mirrorSurface` is the mirror Android's display mirroring uses. `PowerManagerService.userActivityFromNative(long, int, int displayId, int)` hears every input with its screen (Motorola's code wakes its desktop group from it).
- **Input that stops, and why an app stopped** (read 2026-11-24). The input dispatcher tells the window manager when a window stops taking input, `InputManagerCallback.notifyWindowUnresponsive(IBinder, OptionalInt pid, String reason)` (the reason names the window and the event it waited on), when it takes it again (`notifyWindowResponsive(IBinder, OptionalInt)`), and when a key has no focused window (`notifyNoFocusedWindowAnr(InputApplicationHandle)`); `AnrController` then raises "not responding". Android keeps each process's exits with their reason (`dumpsys activity exit-info <package>`: low memory, signal, force stop, crash, user request). ZUI's freezer stops a background app for jank ("zui freezing ... isJank = true") and thaws it two seconds later.
- **Settings' two-pane deep link on the monitor** (2026-11-24, from the owner's log; Settings' code is not in the private repo). A Settings page started as a task of its own (`android.settings.DREAM_SETTINGS` with `FLAG_ACTIVITY_NEW_TASK`) becomes Settings' large-screen two-pane page (`com.android.settings/.homepage.DeepLinkHomepageActivity`, opened into the starting task); on ZUI's monitor desktop that left both screens taking touches down but no taps until the launcher was force-stopped. The same page started inside another app's task (the xscreensaver app's way) is the plain page and works there.

- **SystemUI's lock screen clocks.** `ClockRegistry`'s only provider in this SystemUI is Android's `DefaultClockProvider` (no ZUI clock provider in its sources); a plugin could add more. `createCurrentClock()` makes the face named by `Settings.Secure lock_screen_custom_clock_face`, else `DEFAULT`. ZUI's `clock_style_*` layouts (one to six, classic, beauty, busness, flower, gun) are the always-on display's, built from `aod.doze.view.LenovoViewClockNumber` and `LenovoViewClockColon`. The layouts for lock screens on other screens: `keyguard_presentation_dp` (ZUI's desktop mode: padlock, hint, ZUI's status bar clock and battery on `zui_presentation_bg`), `keyguard_presentation_sc` (an app's icon and name, padlock, hint) and `keyguard_presentation_rdp` (Motorola's `MotoKeyguardPresentation`: scrim, `keyguard_clock_container`, `PtKgSecurityContainer`, a message area, a connected timer).
- **Motorola's desktop in the framework.** A screen's Motorola mode (0 none, 1 desktop, 2 mobile UI) is `MotorolaSettings.Global extra_display_mode` (provider `content://com.motorola.android.providers.settings/global`). `DisplayManagerService.initReadyforSettingObserver` watches it (and `ready_for_display`, `ready_for_vd_animation`), saves it (`PersistentDataStore.setDesktopDisplayMode`) and, for each screen `MotoDesktopManager.isReadyForDisplay` accepts, reconnects it in that mode (`LocalDisplayAdapter.LocalDisplayDevice.onDisplayModeChangedLocked`, `mActiveDisplayMode`); `LogicalDisplay` then sets the desktop flag 0x200000. `isReadyForDisplay` accepts only a virtual screen Ready For's Engine owns (type 5, `isOwnerReadyFor`) or a Wi-Fi one (type 3) - never a cable's external screen (type 2). So Motorola's desktop on the monitor needs Smart Connect's own app to make its screen and show it there. **Smart Connect's code** (decompiled 2026-11-24, release tag `test`): the Engine (`com.motorola.mobiledesktop.core`) follows a cable-connected screen only for its state and audio (`ConnectStateManager`: type 1 RDP, 2 HDMI, 3 Miracast; `MainActivity` opens an information page, `DesktopActivity`, where `ro.vendor.hw.displayport` is true); its own virtual screens (`createVirtualDisplayForMultiUserVDM`, `ScVirtualDeviceManager`) serve a PC over remote desktop (`com.motorola.mobiledesktop.rdp_desktop`) and wireless screens. It writes `extra_display_mode` only to turn desktop (1) into mirror (0) on lite products. The app holds a TV-style dashboard (`com.motorola.leanbacklauncher.ui.DesktopModeLauncherActivity`, action `com.motorola.leanbacklauncher.desktop.LAUNCH_DASHBOARD`, permission `com.motorola.permission.ACCESS_DESKTOP`) but no desktop launcher or taskbar; Motorola's are `com.motorola.launcher3` and `com.motorola.systemui.desk`, which Ready For's black list names and which are not in the firmware files. `LocalDisplayAdapter` sets no desktop flag on a physical screen, and `LogicalDisplay` leaves ZUI's desktop screens out of Motorola's flags: on this firmware a cable's monitor is never Motorola's desktop.

## The monitor's screen coming back, the screen saver's screen, SystemUI's monitor check (read 2026-11-26)

- **ZUI's monitor desktop starts for the screens the window manager has at that moment.** `OVDesktopController.enterExternalDisplayDesktopMode()` (lines 1392-1475) runs from its settings observer when `zui_dp_display_pc_mode` turns on. The observer is `new SettingsObserver(mHandler)`, and `mHandler` is on the display thread (`DisplayThread.get().getLooper()`). It sets `sIsUnderExternalDisplayDesktopMode`, then loops over `mWindowManager.mRoot.mChildren` for screens of type 2 or 4 that the display manager still has. For each it sets `sExternalDisplayDesktopDisplayId`, `mForceDesktopModeOnExternalDisplays`, per-display focus, `force_resizable_activities` and `enable_non_resizable_multi_window`, and `applySettingsToDisplayLocked` (floating windows). A second later it refreshes the screen's wallpaper and calls `startHomeOnEmptyDisplays("enter_zui_external_display_pcmode")`.
- **The window manager takes a new screen on its own thread.** `RootWindowContainer.onDisplayAdded(int)` (lines 2552-2580), under `mGlobalLock`, runs in this order:
  1. ZUI's `prepareEnterExternalDisplayDesktopMode`; for type 2 or 4 after boot, `prepareEnterExternalDisplayDesktopModeInternal`. With the setting on, it sets `sIsUnderExternalDisplayDesktopMode`, the desktop screen and per-display focus, but not the flag, and starts no home. With the setting off, it records the mirror screen.
  2. `getDisplayContentOrCreate`: the display's settings are applied as it is made, with the flag as it then stands.
  3. `startSystemDecorations` → `startHomeOnDisplay("displayAdded")`.
- **A screen with the flag off has no decorations and no home.** `DisplayContent.isSystemDecorationsSupported` (lines 4396-4404) needs `shouldShowSystemDecorsLocked`, display flag 64 or `isPublicSecondaryDisplayWithDesktopModeForceEnabled` (the flag). `isHomeSupported` needs those decorations, so `startHomeOnTaskDisplayArea` returns before it resolves a home, and Home on that screen does nothing.
- **The race (owner's log, 2026-11-26 18:05:22-23).** The monitor's screen 4 went and came back as screen 5 within a second. ZUI's start ran (18:05:23.524) before the window manager had screen 5, so its loop found no external screen. Screen 5 was then made without the flag, for as long as the monitor stayed plugged in:
  - no home and no wallpaper;
  - every app full screen;
  - ZUI's desktop screen -1, so no screen saver copy and no mouse rule;
  - the lock screen "not up yet".
- **The keyboard's screen follows the same flag.**
  - `DisplayWindowSettings.getImePolicyLocked` (line 221) gives a secondary screen its saved policy, else 1: the keyboard on the tablet. It gives 0 only for Motorola's desktop flags.
  - `DisplayContent.getImePolicy` (line 3416) turns 1 into 0, the keyboard on its own screen, only while `isPublicSecondaryDisplayWithDesktopModeForceEnabled`, i.e. while the flag is set.
  - The window manager caches the policy per screen (`RootWindowContainer.updateDisplayImePolicyCache`). ZUI's start refreshes that cache right after it sets the flag.
  - So on a screen ZUI's desktop missed, an app's keyboard and its suggestions show on the tablet (the owner, 2026-11-26, on that screen 5).
  - The keyboard service asks only that cache. `InputMethodManagerService.computeImeDisplayIdForTargetInner` (line 1671) keeps the keyboard on the app's screen for 0, shows none for 2, and otherwise puts it on screen 0. A screen with no entry reads 1 (`WindowManagerService.getDisplayImePolicy`, line 8771). The cache is a whole map replaced on each refresh, read without the lock.
  - Where the keyboard is, in `dumpsys input_method`: the focused app's screen is `mFocusedWindowClient`'s `mSelfReportedDisplayId` (`ClientState.toString`); the keyboard's is `mDisplayIdToShowIme` and `mCurTokenDisplayId` (`InputMethodBindingController`, lines 447-457). The probe greps those lines, and `MonitorDesktopBack` writes the cached rule for its screen before and after it runs ZUI's start.
- **Removal:** `onDisplayRemoved` calls ZUI's `onDisplayRemovedForZuiDesktop` before `displayContent.remove()`. For ZUI's desktop screen, `displayRemovedToExitExternalDisplayDesktopMode` clears the desktop and its screen but not the flag; the setting turning off clears the flag, through `exitExternalDisplayDesktopMode`.
- **SystemUI's idea of ZUI's desktop screen.**
  - `OvcPcModeUtils.setExtendDisplayStatus` follows `zui_dp_display_pc_mode`, and turning off clears the cached screen.
  - `getExtendDisplayId()` asks the system (`OVDesktopManager.getExternalDisplayDesktopDisplayId()`, which returns `sExternalDisplayDesktopDisplayId`) each time while its cache is ≤ 0.
  - `isOperationInExtendDisplay(id)` is that screen, or the focused one when it is that screen.
  - The title bar's click listener (`DesktopModeTouchEventListener.onClick`) takes its monitor branch only under that check. The menu items' ids go through `OvcWinDecorUtils.canDoOvCaptionBar` to `OvDesktopModeWindowDecorViewModelInjector`.
- **Where a launch goes** (`TaskLaunchParamsModifier.getPreferredLaunchTaskDisplayArea`, lines 788-910). The order:
  1. the options' display area token, then its feature id;
  2. the options' screen ("display-from-option");
  3. a no-display activity's handover;
  4. the source's display area;
  5. the existing root task;
  6. the caller's screen;
  7. ZUI's monitor rule ("display-dppcmode-force"): ZUI's desktop screen when it has the focus, the options name no screen (or one without a name), there is no source, and the screen is not 0;
  8. the current params; the home check; the fallback.
- **The screen saver's start:** `startDreamActivityInternal` (lines 1474-1515) hands `ActivityOptions.makeBasic()` (launch activity type 5) to `createSafeActivityOptionsWithBalAllowed(ActivityOptions)` (line 5949), so the options can name the tablet before the start. Launching on the tablet is allowed: `ActivityTaskSupervisor.isCallerAllowedToLaunchOnDisplay` allows any launch by user 0 on a public screen.
- **ZUI's own re-choice of a screen's lock screen** (`KeyguardDisplayManager`, its shade-display flow): with `mShowing`, `presentation.dismiss()`, `mPresentations.remove(id)`, then `updateDisplays(true)`. A presentation's dismiss listener removes it only while it is still the one listed. `zui_dp_display_pc_mode` turns on about 30 ms after a monitor is plugged in, after `showPresentation` has already chosen for a locked tablet.
- **Why ZUX Home stopped** (`dumpsys activity exit-info`, probe 2026-11-26 18:53):
  - 24 Nov 23:46:22: reason 9, "EXCESSIVE RESOURCE USAGE" / "EXCESSIVE BINDER OBJECTS", "Too many Binders sent to SYSTEM". The system kills an app whose binders it holds too many of. Each `ScreenCaptureListener` handed to `IWindowManager.captureDisplay` is one such binder, held until the system's own collector runs.
  - 25 Nov 01:29:36: SIGNALED 9 (our bar recovery).
  - 26 Nov 18:06:16 and 18:06:32: force stops, from Settings and from another app.

## The module's hooks inside the system, against `services.jar` 16

Checked 2026-10-09. Every hook below matches by name and parameters, unless marked missing:

| Feature | Hook | In this firmware |
|---------|------|------------------|
| Keep-alive | `ProcessStateRecord.setCurAdj(int)` | found |
| Keep-alive | `ProcessList.setOomAdj(int, int, int)` (static) | found |
| Keep-alive | `ProcessRecord.killLocked(String, ...)` | 5 overloads, all found. The owner's log says "kills x5" |
| Full screen | `LaunchParamsController.calculate(...)`, fields `LaunchParams.mWindowingMode`, `mBounds`, `ActivityRecord.intent` | found. ZUI calls it with phase 10 in its desktop mode, 3 otherwise |
| Full screen | `setWindowingMode(int)` on `Task` and on `ConfigurationContainer`; field `Task.intent` | found |
| New window | `ActivityStarter.setInitialState(...)`, fields `mIntent`, `mLaunchMode`, `mLaunchFlags` | found |
| New window | `ActivityStarter.getReusableTask` | **missing**: it is `resolveReusableTask(boolean)` here. The owner's log says "task reuse x0". The hook is gone; `setInitialState` alone does the job, confirmed on 1.0.91 |
| Drag | `DragState.isValidDropTarget(WindowState, boolean, boolean)`, fields `mFlags`, `mUid`; `WindowState.getOwningUid()` | found |
| Controller | `PhoneWindowManager.interceptKeyBeforeDispatching(IBinder, KeyEvent, int)`; fields `mTopFocusedDisplayId`, `mDefaultDisplayPolicy`; `isKeyguardShowingAndNotOccluded()`, `DisplayPolicy.topAppHidesSystemBar(int)` (0.0.283, read on L1/R1) | found |
| Apps stop at the taskbar (0.0.306) | `DisplayPolicy.layoutWindowLw(WindowState, WindowState, DisplayFrames)`; fields `WindowState.mAttrs`, `WindowManager.LayoutParams.mFitInsetsTypes`; `WindowState.getActivityType()`, `getInsetsState()`, `getBounds()`, `InsetsState.calculateInsets(Rect, int, boolean)` | found in the decompile, not yet on the device |
| The keyboard stops at the taskbar (0.0.307; moved to HeliBoard in 0.0.308) | HeliBoard: after `LatinIME.onCreate`, the window's `setFitInsetsSides` | public API |
| Taskbar taps always open the app (0.0.308) | before `TaskbarActivityContext.launchFromTaskbar(RecentsView, View, List)`; `w1(ItemInfo, Task)`, `isInDesktopMode()` (ZUX Home) | found |
| Bar back with the drawer in Full screen (0.0.310) | before `TaskbarAllAppsController.toggle()`, `toggleSearch()`; `isOpen()`; field `TaskbarControllers.taskbarAllAppsController` (ZUX Home) | found |
| The keyboard in game mode (0.0.308) | after `TaskbarInsetsController.k(InsetsFrameProvider, int, int)`; `getGameMode()`; `InsetsFrameProvider.getType`, `getInsetsSize`, `get/setInsetsSizeOverrides`, `InsetsSizeOverride(int, Insets)` (ZUX Home) | found |
| No association launch prompt (0.0.309) | around `ZuiWmAutoRunManager.isAllowRelativeStart(...)`; after `android.app.ZuiSecurityManager.getRelativeAppStatus(String, String)` | found |
| Window buttons (0.0.311, SystemUI) | after the `OvDesktopModeWindowDecorationViewHolder` constructors and `bindData(OvHandleData)`, fields `captionView`, `captionHandle` (0.0.312); after `DesktopModeWindowDecoration.updateRelayoutParams`, fields `RelayoutParams.mLayoutResId`, `mIsCaptionVisible`, `mCaptionWidthId`, `mCaptionHeightId`, `mOccludingCaptionElements`, `OccludingCaptionElement.mRect`, `mAlignment`, `Alignment.CUSTOMIZE`; resources by name | found in the decompile, not yet on the device |
| Taskbar with the drawer over full-screen apps (0.0.310) | after `InsetsPolicy.getNavControlTargetInner_ov(WindowState, boolean)`; fields `InsetsPolicy.mShowingTransientControlTarget`, `WindowState.mAttrs` | found in the decompile, not yet on the device |
| No game prompt (0.0.308) | before `OvGameTipDialogManager.canShowOvGameDialog(String, TaskDisplayArea)` | found |
| Game launcher full screen (0.0.308) | the `calculate` hook above; fields `ActivityRecord.packageName`, `launchedFromPackage`, `LaunchParams.mPreferredTaskDisplayArea`; after `ActivityStarter.startActivityInner`, `mTargetTask` | found |
| Launch trace (0.0.307, read only) | after `ActivityStarter.startActivityInner(ActivityRecord, ActivityRecord, ..., BalVerdict, NeededUriGrants, int)`; fields `mRootWindowContainer`, `mPreferredTaskDisplayArea`, `ActivityRecord.shortComponentName`, `launchedFromPackage`, `Task.mTaskId`; `getTask()`, `getDisplayId()`, `getWindowingMode()`, `RootWindowContainer.getTopFocusedDisplayContent()`, static `OVDesktopController.isUnderExternalDisplayDesktopMode()`; after `LaunchParamsPersister.saveTask(Task, DisplayContent)`, fields `Task.realActivity`, `mLastNonFullscreenBounds` (0.0.308); after `LaunchParamsPersister.getLaunchParams(Task, ActivityRecord, LaunchParams)`, field `ActivityRecord.mActivityComponent` (0.0.309) | found |
| Mouse stays on the monitor (0.0.331, 0.0.332, 0.0.339, 0.0.340) | after `OVDesktopController.enterExternalDisplayDesktopMode()` and `exitExternalDisplayDesktopMode()`; static `DisplayThread.getHandler()`; `InputManagerService.mDisplayViewportList`, `setDisplayViewportsInternal(List)`; fields `DisplayContent.mDisplayInfo`, `DisplayInfo.state`; `RootWindowContainer.getDisplayContent(int)`, `OVDesktopController.getExternalDisplayDesktopDisplayId()` (0.0.339; the wake hook on `onDisplayInfoUpdated` is gone); before `InputManagerService.setFocusedDisplay(int)`, field `mNative`, `NativeInputManagerService.setFocusedDisplay(int, int)`; after `InputManagerServiceDelegate.notifyPointerDisplayIdChange(int)` (0.0.340); after `InputManagerCallback.getPointerDisplayId()` (read only), fields `mService`, `WindowManagerService.mForceDesktopModeOnExternalDisplays`, `mRoot`, `RootWindowContainer.getDisplayContent(int)` | found (read 2026-11-24) |
| Windows stay as they are when they open another app (0.0.332) | before `TaskDisplayArea.getOrCreateRootTask` (the eight-parameter one), `Task.isRootTask()`, `getWindowingMode()`, field `mHasBeenVisible`; before `LaunchParamsController.layoutTask(...)`; static `OVDesktopController.getExternalDisplayDesktopDisplayId()`; `ActivityOptions.getLaunchWindowingMode()` | found (read 2026-11-24) |
| No launcher chooser on the tablet (0.0.332, 0.0.333) | around `RootWindowContainer.startHomeOnTaskDisplayArea(...)`; after `OVDesktopController.getCurrentFocusDislayIdWhenUnderExtendDisplayInternal()` and `OVDesktopController$OVDesktopControllerInternal.getCurrentFocusDislayIdWhenUnderExtendDisplay()`; after `RootWindowContainer.resolveHomeActivity(int, Intent)`, `LocalServices.getService(PackageManagerInternal)`, `getHomeActivitiesAsUser(List, int)`, `ActivityTaskManagerService.getAppInfoForUser(ApplicationInfo, int)` | found (read 2026-11-24) |
| Mouse at the first lock after a boot (0.0.333, 0.0.336) | `InputManagerCallback.mService`, `WindowManagerService.mPolicy.isKeyguardLocked()`, `mRoot.mChildren`, `DisplayInfo.type`, `displayId`; `Settings.System` `zui_dp_display_pc_mode`; `LocalServices.getService(UserManagerInternal)`, `UserManagerInternal.isUserUnlocked(int)` (0.0.336) | found (read 2026-11-24) |
| Launch steps trace (0.0.333, read only) | around `TaskLaunchParamsModifier.onCalculate(...)` and `DesktopModeLaunchParamsModifier.onCalculate(...)`, field `LaunchParams.mWindowingMode` | found (read 2026-11-24) |
| Screen saver trace (0.0.340, read only) | after `PowerManagerService.handleSandman(int)`; fields `mDreamManager` (`isDreaming()`), `mZuiStandbyMode`, `isDreamingAllowed`; static `ZuiStandbyModeManager.getSwitchForStandby()` | found (read 2026-11-24) |
| Screen saver on both screens (0.0.341) | after `ActivityTaskManagerService.startDreamActivityInternal(Intent, int, int)`, fields `mGlobalLock`, `mRootWindowContainer`; `RootWindowContainer.getActivity(Predicate)`, `getDisplayContent(int)`; `getActivityType()`, field `finishing`, `getDisplayId()`, `getSurfaceControl()`; `DisplayContent.getOverlayLayer()`, `getDisplayInfo()` (`logicalWidth`, `logicalHeight`); `SurfaceControl.mirrorSurface(SurfaceControl)`; static `OVDesktopController.isUnderExternalDisplayDesktopMode()`, `getExternalDisplayDesktopDisplayId()`; after `DreamManagerService.reportDreamingStopped()`; after `PowerManagerService.userActivityFromNative(long, int, int, int)`, hooked only while a copy is up (0.0.342), fields `mDreamManager` (`stopDream(boolean, String)`), `mHandler` | found (read 2026-11-24) |
| Input stall trace (0.0.342, read only) | before `InputManagerCallback.notifyWindowUnresponsive(IBinder, OptionalInt, String)`, `notifyWindowResponsive(IBinder, OptionalInt)`, `notifyNoFocusedWindowAnr(InputApplicationHandle)` (field `name`) | found (read 2026-11-24) |
| Monitor's desktop back with its screen (0.0.344) | after `OVDesktopController.prepareEnterExternalDisplayDesktopModeInternal(int)`, fields `mHandler`, `mWindowManager` (`mGlobalLock`, `mForceDesktopModeOnExternalDisplays`, `mDisplayImePolicyCache` for the log), `mRootWindowContainer` (`getDisplayContent(int)`), `mContext`; `DisplayContent.mDisplayInfo.type`; static `isUnderExternalDisplayDesktopMode()`, `getExternalDisplayDesktopDisplayId()`, `getMirrorDisplayDesktopDisplayId()`, `isUnderPcDesktopMode()`; `enterExternalDisplayDesktopMode()` called on ZUI's handler; read only after `OVDesktopController$OVDesktopControllerInternal.onDisplayRemovedForZuiDesktop(int, DisplayContent)` | found (read 2026-11-26) |
| Screen saver on the tablet (0.0.344) | before `ActivityTaskManagerService.createSafeActivityOptionsWithBalAllowed(ActivityOptions)`; `ActivityOptions.getLaunchActivityType()` (hidden), `getLaunchDisplayId()`, `setLaunchDisplayId(int)`; the tablet's `DisplayContent.getDisplayInfo().state` | found (read 2026-11-26) |
| Screen saver trace, why it dozed (0.0.341, read only) | the 0.0.340 hook; `PowerManagerService.getWakefulnessLocked(int)`, fields `mDreamsActivateOnSleepSetting`, `mDreamsActivateOnDockSetting`, `mDockState`, `mIsPowered` | found (read 2026-11-24) |
| Lock screen clock trace (0.0.336, SystemUI, read only) | after `ClockRegistry.createCurrentClock()`; `getCurrentClockId()`, fields `availableClocks`, `context`; `Settings.Secure lock_screen_custom_clock_face` | found (read 2026-11-24) |

## The roadmap rows against ZUI's code

Read 2026-10-09 from the decompiled apps and jars. These are facts for planning, not tests on the
device.

- **#1 Unplug and replug.** ZUX Home learns that the monitor's desktop is on from
  `Settings.System zui_dp_display_pc_mode` (`DpModeManager`, through `SettingsCache`). On 0, or
  when that display is removed, it drops its monitor context. The system writes 0 itself
  (`OVDesktopController`). The module can follow the same switch with an observer instead of
  inferring from windows. The display timeline now records it, together with
  `zui_ov_desktop_mode` and `zui_pc_mode`.
- **#3 Other apps' quick-settings tiles.** Binding a tile needs `BIND_QUICK_SETTINGS_TILE`
  (signature|recents). ZUX Home holds the recents role (`config_recentsComponentName` is its
  `RecentsActivity`), but its manifest does not ask for that permission, so it cannot bind them.
  Possible only from SystemUI, which hosts the tiles, or by a system-side grant. The module's own
  tiles are unaffected.
- **#5, #6 Notifications on the monitor.** SystemUI has a status bar on the monitor in DP mode
  (`dpmode/ExtendStatusBarController`, its own notification icons). Whether heads-up pop-ups appear
  there is not clear from the code. The probe now lists SystemUI's windows per display. Android 16
  Live Updates arrive through the module's listener like any notification.
- **#20 The monitor's status bar** (read 2026-10-10). Built by SystemUI's
  `dpmode/ZuiDpModeManager`, in one place: its `createStatusBar(Display)` (compiled as the static
  `-$$Nest$mcreateStatusBar`), called when `zui_dp_display_pc_mode` turns on and when the external
  screen is added in that mode. It is a `DpStatusBarWindowControllerImpl` window, type 2000,
  titled `StatusBar<display id>`, keeping `statusBars` and `tappableElement` clear at the top. No
  setting of ZUI's turns it off. Everything else in the manager allows for it not being there
  (`removeStatusBar`, the colour updates in `onSystemBarAttributesChanged`); the screen width it
  stores on the way (`XSystemUtil.mDpModeScreenWidth`) is read only by the status bar's own view.
  - **The window buttons went with it.** The title bar of a full-screen window is shown only
    while `mIsStatusBarVisible` is true: `DesktopModeWindowDecoration.relayout` (the 7-argument
    one) passes the field to `updateRelayoutParams`, which makes it
    `RelayoutParams.mIsCaptionVisible` (`isFreeform() || (statusBarVisible && !keyguardOccluded)`,
    read with jadx `--show-bad-code`; plain jadx skips that method). ZUI's immersive test
    `WindowDecoration.getCurrentTaskInfoImmersived` reads the same field, and so does
    `CaptionWindowDecoration`. The field follows the `statusBars` insets on the task's display
    (`DesktopModeWindowDecorViewModel.DesktopModeOnInsetsChangedListener`), so with no status bar
    every maximised window lost its buttons. 1.0.172 hooked only the immersive test, which is not
    what hides them; 1.0.181 sets the field before each relayout instead. ZUI's own test for an
    app asking to be immersive is `(task.requestedVisibleTypes & statusBars()) == 0`
    (`TaskInfoKt.getRequestingImmersive`).
- **Where windows may go** (read 2026-10-10). The shell keeps windows in
  `DisplayLayout.getStableBounds` / `getStableBoundsForDesktopMode`, built in `recalcInsets` -
  run again on every change of the display's insets
  (`DisplayInsetsController...DisplayWindowInsetsControllerImpl`). It assumes the navigation bar
  at the bottom of a landscape screen, adds the configured status bar height at the top whenever
  the display has one (`mHasStatusBar`, not the real bar), and on the desktop ends the bottom at
  the screen less `mTaskbarFrameHeight` when that differs from `mNavBarFrameHeight` - the only
  use of `mTaskbarFrameHeight`. A bar at the top, or no status bar, is not seen.
- **ZUI's drawer app names** (ZUX Home): `BubbleTextView` with `mDisplay == 1` (all apps) take
  their colour from their layout when made and from `setTextColor(int)` /
  `setTextColor(ColorStateList)` after; `applyFromItemInfo` sets it only for workspace, hotseat
  and folder containers (`Utilities.getTextColor`).
- **#9 Boot animation.** Chosen by the native boot animation, not in these jars. The probe lists
  the files present.
- **#10, #16 Window frames.** SystemUI draws them from resources:
  - **Work mode:** `pcmode_window_decor`.
  - **Tablet desktop mode:** `zui_desktop_window_decor` and `..._freeform`.
  - **Elsewhere:** Android's `desktop_mode_app_header`.
  - **Styling:** button drawables `zui_desktopmode_*`, corner radius
    `ovc_wd_freeform_task_corner_radius_pad` and the system's `ov_*_corner_radius`, caption height
    `freeform_decor_caption_height`, and title colours.
  - **The disable-don't-fight route:** restyle frames with a resource overlay (fabricated overlays
    for sizes and colours, an overlay package for layouts and pictures), with no hook in SystemUI.
    The probe reads the current values and overlays.
- **#11 Window animations.** Fixed in SystemUI's code, with no resource or setting besides
  Android's global animation scales:
  - floating window open and minimise: 400 ms (`FreeformTaskTransitionHandler`);
  - close: 300 ms, standard-accelerate (`CloseDesktopTaskTransitionHandler`);
  - maximise and restore: 300 ms (`ToggleResizeDesktopTaskTransitionHandler`).

  Custom animations mean hooking those handlers in SystemUI: high risk, as planned.
- **#13 Adapting to updates.** The two tables above are the check; the probe's health section
  shows the same on the device. From 0.0.216 the launcher also sends that list to the settings app once
  per start, through the module's own provider (`METHOD_HEALTH`, the only way back from the
  launcher to the module); SystemUI and the system process send nothing.
- **#14 Taskbar on another edge.** Read in full for the top (2026-10-10, 1.0.170):
  - The window's parameters come from `createDefaultWindowLayoutParams(type, title)`, gravity
    BOTTOM, for the bar and each of its four rotations (`o0()` here), titled `Taskbar_dp` on the
    monitor only. The same method makes "Taskbar Nav Buttons" and a voice-interaction window, so
    the title is what tells the bar apart.
  - Its height is `getDefaultTaskbarWindowSize()`: on the monitor the bar (`taskbarHeight`, 80 px)
    plus a corner radius and tooltip room above it - the 162 px the probe shows.
    `setTaskbarWindowFullscreen` stretches it to the screen's height during drags, folders and
    menus.
  - The space kept clear for apps: `TaskbarInsetsController`'s two `Insets` answers handle a
    gravity of bottom, start and end; any other lands on the right.
  - The background renderer paints at the canvas's foot (`b(Canvas)` translates by the canvas's
    height less the bar's). The rows in `taskbar.xml` (`taskbar_view`, `navbuttons_view`) are
    `layout_gravity="bottom"`, and no code sets their gravity again (only `end_nav_buttons`'
    horizontal gravity).
    `transient_taskbar.xml` and `customizable_taskbar.xml` keep them at the bottom too, with
    `transient_taskbar_bottom_margin` under `taskbar_view`. So anything of ours on the bar sits
    there by the same gravity (`TaskbarTray.onRow`), never by a top measured once: with the
    drawer open the window is the transient bar's 305 px, and our row kept that top when it went
    full screen (0.0.215).
  - The renderer's fields are renamed in this build (`context` is `a`, the heights `f` and `n`),
    so its bar is found by type.

  Earlier note: Launcher3's bar already builds window parameters per rotation,
  with a side gravity and a width for 90° and 270° (`TaskbarActivityContext`, by shape: a void
  method taking a rotation and the window's layout params). No setting picks the edge. Moving the
  monitor's bar means changing those parameters in `TaskbarActivityContextDp` only, plus the space
  it reserves (its provided insets). Launcher side, medium risk, as planned.
- **#17, #18 Game Assistant.**
  - **Thermal policy:** it switches the device's thermal policy through Lenovo's security centre
    (`content://com.lenovo.safecenter.power.utils`, value `userThermal`: 103 for its high-performance
    mode, 0 for normal).
  - **Game mode:** it sets ZUX Performance Service's game mode (`Settings.Global
    game_helper_game_mode` on Android 16), which `com.zui.pp` treats as a game.
  - **For #18:** a cooler profile, if the security centre has one, is a switch ZUI already offers.
    That app (`com.lenovo.safecenter`) is not read yet.
- **#2, #4, #8, #15** are drawn entirely by the module: nothing of ZUI's to check.
- **#22 One layout per monitor.** A monitor is told apart by its display's unique id
  (`Display.getUniqueId()`, hidden, e.g. `local:<physical id>`; the same at every plug), read by
  reflection. ZUX Home itself keeps one layout for the monitor's desktop and never asks which
  monitor it is. The probe's display timeline prints each display's id.

## Apps on adopted storage (read 2026-12-19)

- **The system loads them late.** Apps on adopted storage (`/mnt/expand/<uuid>`) are loaded by
  `StorageEventHelper.loadPrivatePackagesInner` as the volume mounts, around the user's unlock:
  on 19 Dec, 35 apps from 18:05:59.458 to 18:06:04.059, twenty seconds into the boot, and not at
  all while installd hung on that storage (06:41-07:51). Until then the package manager has only
  their settings.
- **What a lookup sees meanwhile** (`services.jar`). `ComputerEngine.getApplicationInfoInternalBody`
  answers for a package that is not loaded only with `MATCH_UNINSTALLED_PACKAGES` (or the known or
  archived flags), through `generateApplicationInfoFromSettings`: an `ApplicationInfo` made from
  the settings, `FLAG_EXTERNAL_STORAGE` and the volume kept, `FLAG_INSTALLED` added when the app is
  installed for the user (`PackageInfoUtils.updateApplicationInfo`). Without the flag:
  NameNotFound. `LauncherAppsService.getApplicationInfo` takes the same path. A hidden package (a
  freezer's) is also found only with that flag (`PackageUserStateUtils.isAvailable`); a disabled
  one always is.
- **ZUX Home's rule** (18.2.0.0375). `ApplicationInfoWrapper.e(ctx, pkg, user)` asks
  `LauncherApps.getApplicationInfo(pkg, 8192, user)`, 8192 being `MATCH_UNINSTALLED_PACKAGES`. An
  app is there unless that throws, or `FLAG_INSTALLED` is clear and the app is not archived; the
  wrapper also gives nothing for a disabled app. `isOnSdCard()` is `FLAG_EXTERNAL_STORAGE`.
  `WorkspaceItemProcessor` keeps an icon whose app is on such storage, marked unavailable, and
  before the boot completes (`isSdCardReady`) puts a missing one in `pendingPackages`. `LoaderTask`
  registers `SdCardAvailableReceiver` once the boot completes; it calls a package that is not
  enabled unavailable, not removed. Widgets of such apps become ZUI's dummy widgets. ZUI never
  deletes what an app on that storage owns.
- **Ours follows it.** `AppsRepo.goneForGood` decides for the drawer's folders
  (`NativeDrawerHooks.installed`, `ZuiFolders.breakUp`) and the monitor's widgets
  (`WidgetHostCtl.providerGone`); a disabled app stays, as it always has here.

## ZUX Home's databases, and where the drawer's folders are kept (read 2026-12-20)

- **One file per grid.** Each grid's home screen is its own file in ZUX Home's database folder
  (`launcher.db`, `launcher_5_by_8.db` ... `launcher_8_by_3.db`, `launcher_2layer.db`;
  `DeviceGridState.getDbFile()`), and `ModelDbController.migrateGridIfNeeded` moves to the target
  grid's file. ZUI opens another grid's file directly to copy its dock
  (`ModelDbController.copyHotseatData`: `SQLiteDatabase.openDatabase(getDatabasePath(name).getPath(),
  null, 0)`).
- **The rows** (table `favorites`): a folder is `itemType` 2 with its `title`; its apps are
  `itemType` 0 with `container` = the folder's `_id`, in `rank` order; `intent` is the launch
  intent (`Intent.parseUri`), `profileId` the user's serial number (a restored backup's 0 becomes
  the owner's serial). The home screen is container -100, the dock -101.
  `ModelDbController.deleteEmptyFolders` deletes folders with nothing in them
  (`itemType = 2 AND _id NOT IN (SELECT container FROM favorites)`).
- **No history of folders.** The `folderhistory` table of older versions is only dropped
  (`DatabaseHelper`'s upgrades); `foldertitles` holds the translated titles of ZUI's preset
  folders. Nothing in ZUX Home keeps what a folder held before.
- **Its backup** (`res/xml/backupscheme.xml`) takes these databases, its two preference files and
  `downgrade_schema.json`; no other file of ZUX Home's files folder, so none of the module's.
- **The drawer's folders are the module's alone:** `drawer.json` (`DrawerStore`), kept out of
  ZUX Home's database by `ZuiFolderWrites`. A copy of one exists only where the owner put it: a
  pin on the bar (`taskbar.json`, the folder as it was pinned), a folder dragged to a home screen
  (ZUI's rows in that grid's file), our desktops' files. `FolderCopies` reads them all once,
  read-only (`OPEN_READONLY`, `NO_LOCALIZED_COLLATORS`, and an error handler that leaves a
  damaged file as it is: Android's default one deletes it).

## Still to read

- SystemUI's window menus (#10).
- Lenovo's security centre (`com.lenovo.safecenter`): its thermal profiles (#18).
