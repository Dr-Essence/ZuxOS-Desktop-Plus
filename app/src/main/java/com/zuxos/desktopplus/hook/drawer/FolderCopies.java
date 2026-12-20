package com.zuxos.desktopplus.hook.drawer;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.LauncherApps;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserHandle;
import android.os.UserManager;

import com.zuxos.desktopplus.core.Const;
import com.zuxos.desktopplus.core.L;
import com.zuxos.desktopplus.core.Storage;
import com.zuxos.desktopplus.core.Threads;
import com.zuxos.desktopplus.hook.taskbar.TaskbarPins;
import com.zuxos.desktopplus.logic.DrawerArrange;
import com.zuxos.desktopplus.logic.FolderRepair;
import com.zuxos.desktopplus.model.AppsRepo;
import com.zuxos.desktopplus.model.DrawerStore;
import com.zuxos.desktopplus.model.Item;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The drawer's folders put back, once, from every copy of them the tablet keeps
 * ({@link FolderRepair#fromCopies}).
 *
 * <p>A prune took apps on adopted storage for uninstalled while they were still loading after a
 * boot - at any boot where the drawer's first pass came before them - and the drawer kept no
 * record of where they had been. Other places keep folders of their own: the drawer's file set
 * aside when it could not be read, the bar's copies of the folders pinned to it, our desktops,
 * and ZUX Home's home screens, where a folder dragged from the drawer or the bar is ZUI's own
 * copy of it. Each is read once, off the main thread, once ZUI's app store lists the drawer's
 * apps; the loose apps they hold go back on it, wherever each app is stored now, and the apps
 * still in no folder are named, for what no copy held to be filed by hand. Only where some of
 * the apps use adopted storage, whose apps those boots took. Never again once it has run
 * ({@link Const#FILE_FOLDER_COPIES}).
 */
final class FolderCopies {

    /**
     * ZUX Home's home screens as Launcher3 keeps them, in each of its databases: a folder is a
     * row of {@code itemType} 2 with its {@code title}, and its apps are rows of {@code itemType}
     * 0 whose {@code container} is the folder's {@code _id}, in {@code rank} order, each with its
     * launch intent and its user's serial ({@code profileId}).
     */
    private static final String FAVORITES = "favorites";
    private static final String FAVORITES_ROWS = "SELECT _id, itemType, container, title, intent,"
            + " rank, profileId FROM favorites ORDER BY container, rank";
    private static final int ZUI_APP = 0;
    private static final int ZUI_FOLDER = 2;

    private static final String BAR = "the bar's copies";

    /**
     * How long the search waits for ZUI's app store to list every app of the drawer: apps on
     * adopted storage join it seconds after a boot, all at once, and the apps still in no folder
     * are named from it. One it never lists - frozen, or of another user - only delays it.
     */
    private static final long WAIT_MS = 60_000;

    private static boolean sStarted;
    /** When the search first found ZUI's app store without some of the drawer's apps; 0 before. */
    private static long sWaitingSince;
    /** ZUI's app store as the drawer's last pass had it, for the search once the wait is over. */
    private static Map<String, Object> sLastStore;

    private FolderCopies() {
    }

    /**
     * The search started, once a process, at the drawer's pass, unless it ran already: it reads
     * ZUX Home's files, so not before the user has unlocked the tablet, and it waits for ZUI's
     * app store to list the drawer's apps ({@link #WAIT_MS}).
     *
     * @param inStore every app of ZUI's app store, by key: an app of a copy whose launcher entry
     *                moved since goes back under the one it has now
     */
    static void once(Context ctx, DrawerStore store, Map<String, Object> inStore) {
        if (sStarted || inStore == null) {
            return;
        }
        try {
            UserManager users = ctx.getSystemService(UserManager.class);
            if (users != null && !users.isUserUnlocked()) {
                return;
            }
            if (Storage.file(ctx, Const.FILE_FOLDER_COPIES).exists()) {
                sStarted = true;
                return;
            }
            Set<String> drawerApps = new HashSet<>(store.order());
            drawerApps.addAll(store.keysInFolders());
            Handler main = new Handler(Looper.getMainLooper());
            int unlisted = unlisted(inStore, drawerApps);
            if (unlisted > 0) {
                long now = SystemClock.uptimeMillis();
                sLastStore = inStore;
                if (sWaitingSince == 0) {
                    sWaitingSince = now;
                    L.i("folder copies: waiting for ZUI's app store to list " + unlisted
                            + " of the drawer's apps");
                    main.postDelayed(() -> once(ctx, DrawerStore.shared(ctx), sLastStore),
                            WAIT_MS);
                }
                if (now - sWaitingSince < WAIT_MS) {
                    return;
                }
            }
            sStarted = true;
            sLastStore = null;
            L.i("folder copies: searching" + (unlisted > 0 ? " - ZUI's app store still lacks "
                    + unlisted + " of the drawer's apps" : ""));
            Map<String, String> listed = new HashMap<>();
            for (Map.Entry<String, Object> app : inStore.entrySet()) {
                listed.put(app.getKey(), NativeDrawerHooks.titleOf(app.getValue()));
            }
            Thread search = new Thread(() -> search(ctx, drawerApps, listed, main),
                    "zux-folder-copies");
            search.setDaemon(true);
            search.setPriority(Thread.MIN_PRIORITY);
            Threads.guarded(search).start();
        } catch (Throwable t) {
            L.w("folder copies: not started (" + t + ")");
        }
    }

    /** How many apps of the drawer's order and folders ZUI's app store does not list. */
    private static int unlisted(Map<String, Object> inStore, Set<String> drawerApps) {
        int unlisted = 0;
        for (String key : drawerApps) {
            if (!inStore.containsKey(key) && DrawerArrange.appOf(key, null) != null) {
                unlisted++;
            }
        }
        return unlisted;
    }

    /** What the system says of an app: asked once per package and user. */
    private static final class Facts {
        static final Facts UNKNOWN = new Facts(false, false, false);

        final boolean installed;
        /** Installed by the owner: ZUI's preset folders hold only apps it came with. */
        final boolean owners;
        final boolean adopted;

        Facts(boolean installed, boolean owners, boolean adopted) {
            this.installed = installed;
            this.owners = owners;
            this.adopted = adopted;
        }
    }

    /**
     * Every copy read, and what the system says of their apps - binder calls, kept off the main
     * thread - then put back on the main thread.
     */
    private static void search(Context ctx, Set<String> drawerApps, Map<String, String> listed,
            Handler main) {
        try {
            List<FolderRepair.Copy> copies = new ArrayList<>();
            fromDrawerSetAside(ctx, copies);
            fromBar(ctx, copies);
            fromDesktops(ctx, copies);
            fromHomeScreens(ctx, copies);
            UserManager users = ctx.getSystemService(UserManager.class);
            Map<String, Facts> facts = factsOf(ctx, users, copies);
            boolean adopted = anyAdopted(facts)
                    || (!copies.isEmpty() && anyAdopted(ctx, users, drawerApps));
            main.post(() -> apply(ctx, copies, facts, adopted, listed));
        } catch (Throwable t) {
            L.w("folder copies: not searched (" + t + ")");
        }
    }

    /** What the system says of each app of the copies, by package and user. */
    private static Map<String, Facts> factsOf(Context ctx, UserManager users,
            List<FolderRepair.Copy> copies) {
        LauncherApps launcher = ctx.getSystemService(LauncherApps.class);
        Map<String, Facts> facts = new HashMap<>();
        for (FolderRepair.Copy copy : copies) {
            for (Item app : copy.folder.children) {
                if (app.type == Item.TYPE_APP && !facts.containsKey(id(app))) {
                    facts.put(id(app), factsOf(ctx, launcher, users, app));
                }
            }
        }
        return facts;
    }

    private static boolean anyAdopted(Map<String, Facts> facts) {
        for (Facts said : facts.values()) {
            if (said.adopted) {
                return true;
            }
        }
        return false;
    }

    /** The copies put back, on the main thread, where the drawer's lists are changed. */
    private static void apply(Context ctx, List<FolderRepair.Copy> copies,
            Map<String, Facts> facts, boolean adopted, Map<String, String> listed) {
        try {
            File done = Storage.file(ctx, Const.FILE_FOLDER_COPIES);
            if (copies.isEmpty() || !adopted) {
                Storage.writeAsync(done, "done\n");
                L.i("folder copies: nothing to put back ("
                        + (copies.isEmpty() ? "no copy of a folder" : "no app on adopted storage")
                        + ")");
                return;
            }
            DrawerStore store = DrawerStore.shared(ctx);
            List<FolderRepair.Done> back = FolderRepair.fromCopies(store.order(),
                    store.folders(), store.hidden(), copies,
                    key -> factsOf(facts, key).installed, key -> factsOf(facts, key).owners,
                    listed.keySet());
            int apps = 0;
            int made = 0;
            for (FolderRepair.Done folder : back) {
                apps += folder.apps.size();
                made += folder.remade ? 1 : 0;
                L.i("folder copies: " + (folder.remade ? "made again " : "put back into ")
                        + "\"" + folder.folder.label + "\" from " + folder.source + " - "
                        + NativeDrawerHooks.names(folder.apps));
            }
            if (!back.isEmpty()) {
                store.save();
                NativeDrawerHooks.refreshList();
                ZuiFolderCells.barsAgain();
            }
            // Queued after the drawer's save on the same thread: never there without it.
            Storage.writeAsync(done, "done\n");
            List<Item> loose = loose(store, listed);
            L.i("folder copies: " + apps + " app(s) put back into " + back.size()
                    + " folder(s), " + made + " of them made again; " + loose.size()
                    + " app(s) ZUI lists are in no folder"
                    + (loose.isEmpty() ? "" : ": " + NativeDrawerHooks.names(loose)));
        } catch (Throwable t) {
            L.w("folder copies: not put back (" + t + ")");
        }
    }

    /** The drawer's file set aside when it could not be read: the drawer's own folders. */
    private static void fromDrawerSetAside(Context ctx, List<FolderRepair.Copy> copies) {
        File file = Storage.file(ctx, Const.FILE_DRAWER + ".bad");
        String raw = Storage.read(file);
        if (raw == null) {
            return;
        }
        try {
            JSONArray folders = new JSONObject(raw).optJSONArray("folders");
            add(copies, readFolders(folders), file.getName(), true, false);
        } catch (Throwable t) {
            L.i("folder copies: " + file.getName() + " not read (" + t + ")");
        }
    }

    /** The bar's copies of the folders pinned to it, under the drawer's ids. */
    private static void fromBar(Context ctx, List<FolderRepair.Copy> copies) {
        List<Item> folders = new ArrayList<>();
        for (Item pin : TaskbarPins.saved(ctx)) {
            if (pin != null && pin.type == Item.TYPE_FOLDER) {
                folders.add(pin);
            }
        }
        add(copies, folders, BAR, true, false);
    }

    /** Our desktops' folders: the tablet's, each monitor's and the one they once shared. */
    private static void fromDesktops(Context ctx, List<FolderRepair.Copy> copies) {
        File[] files = Storage.dir(ctx).listFiles((dir, name) ->
                name.startsWith("desktop") && name.endsWith(".json"));
        if (files == null) {
            return;
        }
        Arrays.sort(files, (a, b) -> a.getName().compareTo(b.getName()));
        for (File file : files) {
            String raw = Storage.read(file);
            if (raw == null) {
                continue;
            }
            try {
                JSONArray items = new JSONObject(raw).optJSONArray("items");
                add(copies, readFolders(items), file.getName(), false, false);
            } catch (Throwable t) {
                L.i("folder copies: " + file.getName() + " not read (" + t + ")");
            }
        }
    }

    /**
     * ZUX Home's home screens: each database of its own that has them - the grid in use and the
     * grids used before - the most recently written first.
     */
    private static void fromHomeScreens(Context ctx, List<FolderRepair.Copy> copies) {
        File dir = ctx.getDatabasePath("x").getParentFile();
        File[] files = dir == null ? null : dir.listFiles((d, name) -> name.endsWith(".db"));
        if (files == null) {
            return;
        }
        Map<File, Long> written = new HashMap<>();
        for (File file : files) {
            File wal = new File(file.getPath() + "-wal");
            written.put(file, Math.max(file.lastModified(), wal.lastModified()));
        }
        Arrays.sort(files, (a, b) -> Long.compare(written.get(b), written.get(a)));
        for (File file : files) {
            List<Item> folders = homeFolders(file);
            if (folders != null) {
                add(copies, folders, file.getName(), false, true);
            }
        }
    }

    /**
     * The folders of one of ZUX Home's databases, with their apps; null where it has no home
     * screens. Opened read-only, as ZUI opens the databases of its other grids, and never
     * deleted: Android's own handler deletes a database it finds corrupt, and this one is ZUI's.
     */
    private static List<Item> homeFolders(File file) {
        SQLiteDatabase db = null;
        try {
            db = SQLiteDatabase.openDatabase(file.getPath(), null,
                    SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                    corrupt -> L.i("folder copies: " + file.getName() + " is damaged - left as"
                            + " it is"));
            try (Cursor tables = db.rawQuery("SELECT name FROM sqlite_master WHERE type = 'table'"
                    + " AND name = ?", new String[] {FAVORITES})) {
                if (!tables.moveToFirst()) {
                    return null;
                }
            }
            Map<Long, Item> folders = new LinkedHashMap<>();
            try (Cursor rows = db.rawQuery(FAVORITES_ROWS, null)) {
                while (rows.moveToNext()) {
                    long id = rows.getLong(0);
                    int type = rows.getInt(1);
                    long container = rows.getLong(2);
                    if (type == ZUI_FOLDER) {
                        folders.put(id, Item.folder(rows.getString(3)));
                    } else if (type == ZUI_APP && folders.containsKey(container)) {
                        Item app = appOf(rows.getString(4), rows.getLong(6), rows.getString(3));
                        if (app != null) {
                            folders.get(container).children.add(app);
                        }
                    }
                }
            }
            return new ArrayList<>(folders.values());
        } catch (Throwable t) {
            L.i("folder copies: " + file.getName() + " not read (" + t + ")");
            return null;
        } finally {
            if (db != null) {
                try {
                    db.close();
                } catch (Throwable ignored) {
                    // Read already, or never opened.
                }
            }
        }
    }

    /** An app of ZUI's home screen as the drawer keys it: its launcher activity and user. */
    private static Item appOf(String intent, long serial, String label) {
        try {
            ComponentName component = intent == null ? null
                    : Intent.parseUri(intent, 0).getComponent();
            return component == null ? null : Item.app(component.getPackageName(),
                    component.getClassName(), serial, label);
        } catch (Throwable t) {
            return null;
        }
    }

    /** The folders among items read from one of our files, each with its apps. */
    private static List<Item> readFolders(JSONArray items) {
        List<Item> folders = new ArrayList<>();
        for (int i = 0; items != null && i < items.length(); i++) {
            try {
                Item item = Item.fromJson(items.getJSONObject(i));
                if (item.type == Item.TYPE_FOLDER) {
                    folders.add(item);
                }
            } catch (Throwable bad) {
                // One that cannot be read is left out, not the others with it.
            }
        }
        return folders;
    }

    /** A source's folders taken as copies, and named in the log with their apps' count. */
    private static void add(List<FolderRepair.Copy> copies, List<Item> folders, String source,
            boolean drawers, boolean zuis) {
        StringBuilder named = new StringBuilder();
        for (Item folder : folders) {
            if (folder.children.isEmpty()) {
                continue;
            }
            copies.add(new FolderRepair.Copy(folder, source, drawers, zuis));
            named.append(named.length() == 0 ? "" : ", ").append('"').append(folder.label)
                    .append("\" (").append(folder.children.size()).append(')');
        }
        if (named.length() > 0) {
            L.i("folder copies: " + source + " - " + named);
        }
    }

    private static Facts factsOf(Context ctx, LauncherApps launcher, UserManager users,
            Item app) {
        UserHandle user = users == null ? null : users.getUserForSerialNumber(app.userSerial);
        if (user == null || launcher == null) {
            return Facts.UNKNOWN;
        }
        boolean installed = !AppsRepo.goneForGood(ctx, app.pkg, user);
        try {
            ApplicationInfo info = launcher.getApplicationInfo(app.pkg,
                    PackageManager.MATCH_UNINSTALLED_PACKAGES, user);
            return new Facts(installed, (info.flags & ApplicationInfo.FLAG_SYSTEM) == 0,
                    (info.flags & ApplicationInfo.FLAG_EXTERNAL_STORAGE) != 0);
        } catch (Throwable t) {
            return new Facts(installed, false, false);
        }
    }

    private static Facts factsOf(Map<String, Facts> facts, String key) {
        Item app = DrawerArrange.appOf(key, null);
        Facts said = app == null ? null : facts.get(id(app));
        return said != null ? said : Facts.UNKNOWN;
    }

    /** An app's package and user, which the system's answers are about. */
    private static String id(Item app) {
        return app.pkg + "#" + app.userSerial;
    }

    /** Whether any of the drawer's apps is on adopted storage; asked until the first is. */
    private static boolean anyAdopted(Context ctx, UserManager users, Set<String> keys) {
        Set<String> asked = new HashSet<>();
        for (String key : keys) {
            Item app = DrawerArrange.appOf(key, null);
            if (app == null || !asked.add(id(app))) {
                continue;
            }
            UserHandle user = users == null ? null : users.getUserForSerialNumber(app.userSerial);
            if (user != null && AppsRepo.onAdoptedStorage(ctx, app.pkg, user)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The apps ZUI lists that are in no folder, and not hidden, by name: what no copy could put
     * back is among them, to be filed by hand.
     */
    private static List<Item> loose(DrawerStore store, Map<String, String> listed) {
        Set<String> filed = store.keysInFolders();
        List<Item> loose = new ArrayList<>();
        for (Map.Entry<String, String> app : listed.entrySet()) {
            String key = app.getKey();
            String label = app.getValue();
            Item item = DrawerArrange.appOf(key,
                    label == null || label.isEmpty() ? null : label);
            if (item != null && !filed.contains(key) && !store.hidden().contains(key)) {
                loose.add(item);
            }
        }
        Collections.sort(loose, (a, b) -> String.CASE_INSENSITIVE_ORDER.compare(
                a.label != null ? a.label : a.pkg, b.label != null ? b.label : b.pkg));
        return loose;
    }
}
