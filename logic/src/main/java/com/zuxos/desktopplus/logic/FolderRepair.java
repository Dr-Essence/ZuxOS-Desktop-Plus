package com.zuxos.desktopplus.logic;

import com.zuxos.desktopplus.model.Item;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The drawer's folders put back from the copies other places keep of them.
 *
 * <p>A prune that took apps on adopted storage for uninstalled, while the system was still
 * loading them after a boot, took them out of the drawer's folders, and a folder it left with
 * one app gave its place to that app. The drawer kept no record of them, but other places keep
 * folders of their own: the drawer's file set aside when it could not be read, the bar's copies
 * of the folders pinned to it, our desktops and ZUX Home's home screens. Only apps that are loose
 * now - in no folder, not hidden, installed - go back, so an app filed elsewhere since stays
 * where it is. Where an app is stored decides nothing: apps are moved between the SD card and
 * the tablet's own storage, and one moved since the prune is as lost as one still there.
 */
public final class FolderRepair {

    /** A folder as one of those places keeps it. */
    public static final class Copy {
        /** The folder: its id, its name, and its apps in their order. */
        public final Item folder;
        /** Where it is kept, as the log names it. */
        public final String source;
        /**
         * Whether it is a copy of one of the drawer's own folders, under the drawer's id - the
         * drawer's file set aside, the bar's copies - rather than a folder of a home screen or a
         * desktop, which shares only its name with the drawer's.
         */
        public final boolean drawers;
        /** Whether it is a folder of ZUX Home's home screens, ZUI's presets among them. */
        public final boolean zuis;

        public Copy(Item folder, String source, boolean drawers, boolean zuis) {
            this.folder = folder;
            this.source = source;
            this.drawers = drawers;
            this.zuis = zuis;
        }
    }

    /** What was put back into one folder. */
    public static final class Done {
        /** The drawer's folder the apps went back into. */
        public final Item folder;
        /** Whether the folder itself was made again: the drawer had none of its id or name. */
        public final boolean remade;
        /** Where the apps were found, as the log names it. */
        public final String source;
        /** The apps put back, in the copy's order. */
        public final List<Item> apps = new ArrayList<>();

        Done(Item folder, boolean remade, String source) {
            this.folder = folder;
            this.remade = remade;
            this.source = source;
        }
    }

    private FolderRepair() {
    }

    /**
     * For each copy, in turn:
     * <ul>
     *   <li>the drawer has the folder - by id for a copy of the drawer's own, else by name, case
     *   and spaces aside: the copy's loose apps go back into it, each at its place in the
     *   copy;</li>
     *   <li>the drawer has none: it is made again under the copy's name - and id, for a copy of
     *   the drawer's own - when two or more of the copy's apps are loose. For a copy of the
     *   drawer's own, at most one of them may be in {@code order}: the prune took a folder's apps
     *   out of the order and put only its last one in the folder's place, where a folder broken
     *   up by hand leaves every app where it was dropped. For a folder of ZUX Home's, two or
     *   more of them must be {@code ownersOwn}: ZUI's preset folders hold only the apps it came
     *   with, and were never the drawer's. It takes the place in {@code order} of the first of
     *   its apps there, else the order's end.</li>
     * </ul>
     * An app of a copy goes by the launcher entry its app has now ({@link MovedEntry}): filed
     * under an entry that moved since, it would be one the drawer cannot show. An app goes back
     * once, into the first folder that takes it. What was put back, folder by folder; nothing
     * the second time.
     *
     * @param launchable every launcher entry's key, as the app list has them now
     */
    public static List<Done> fromCopies(List<String> order, List<Item> folders,
            Set<String> hidden, List<Copy> copies, Predicate<String> installed,
            Predicate<String> ownersOwn, Collection<String> launchable) {
        List<Done> done = new ArrayList<>();
        for (Copy copy : copies) {
            Item kept = copy == null ? null : copy.folder;
            if (kept == null || kept.type != Item.TYPE_FOLDER) {
                continue;
            }
            List<Item> apps = appsNow(kept, launchable);
            Item own = copy.drawers ? withId(folders, kept.id) : null;
            if (own == null) {
                own = withName(folders, kept.label);
            }
            if (own == null) {
                Done made = remade(order, folders, hidden, copy, apps, installed, ownersOwn);
                if (made != null) {
                    done.add(made);
                }
                continue;
            }
            Done back = new Done(own, false, copy.source);
            for (int rank = 0; rank < apps.size(); rank++) {
                Item app = apps.get(rank);
                if (loose(app, folders, hidden, installed)
                        && DrawerArrange.fileIntoAt(order, folders, own, app, rank)) {
                    back.apps.add(app);
                }
            }
            if (!back.apps.isEmpty()) {
                done.add(back);
            }
        }
        return done;
    }

    /** The copy's folder made again from its loose apps, or null where it is not to be. */
    private static Done remade(List<String> order, List<Item> folders, Set<String> hidden,
            Copy copy, List<Item> apps, Predicate<String> installed,
            Predicate<String> ownersOwn) {
        if (name(copy.folder.label).isEmpty()) {
            return null;
        }
        List<Item> loose = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        int ordered = 0;
        int owners = 0;
        for (Item app : apps) {
            String key = app.key();
            if (loose(app, folders, hidden, installed) && !keys.contains(key)) {
                loose.add(app);
                keys.add(key);
                if (order.contains(key)) {
                    ordered++;
                }
                if (ownersOwn.test(key)) {
                    owners++;
                }
            }
        }
        if (loose.size() < 2 || (copy.drawers && ordered > 1) || (copy.zuis && owners < 2)) {
            return null;
        }
        Item folder = Item.folder(copy.folder.label);
        if (copy.drawers) {
            folder.id = copy.folder.id;
        }
        place(order, folder, keys);
        for (Item app : loose) {
            folder.children.add(DrawerArrange.copyOf(app));
        }
        folders.add(folder);
        Done made = new Done(folder, true, copy.source);
        made.apps.addAll(loose);
        return made;
    }

    /**
     * A folder made again put in {@code order} before the first of its apps there, which then
     * leave it, so that it ends up where that app was; at the order's end where none is there.
     */
    static void place(List<String> order, Item folder, List<String> keys) {
        int at = -1;
        for (String key : keys) {
            int i = order.indexOf(key);
            if (i >= 0 && (at < 0 || i < at)) {
                at = i;
            }
        }
        order.add(at >= 0 ? at : order.size(), folder.key());
        order.removeAll(keys);
    }

    /** The copy's apps, each under the launcher entry its app has now. */
    private static List<Item> appsNow(Item folder, Collection<String> launchable) {
        List<Item> apps = new ArrayList<>();
        for (Item child : folder.children) {
            if (child != null && child.type == Item.TYPE_APP) {
                Item app = DrawerArrange.copyOf(child);
                MovedEntry.follow(app, launchable);
                apps.add(app);
            }
        }
        return apps;
    }

    /** An app in no folder of the drawer, not hidden, and installed. */
    static boolean loose(Item app, List<Item> folders, Set<String> hidden,
            Predicate<String> installed) {
        String key = app.key();
        return DrawerArrange.appOf(key, null) != null && !hidden.contains(key)
                && DrawerArrange.folderOf(folders, key) == null && installed.test(key);
    }

    static Item withId(List<Item> folders, String id) {
        for (Item folder : folders) {
            if (folder.id.equals(id)) {
                return folder;
            }
        }
        return null;
    }

    static Item withName(List<Item> folders, String label) {
        String name = name(label);
        if (name.isEmpty()) {
            return null;
        }
        for (Item folder : folders) {
            if (name.equals(name(folder.label))) {
                return folder;
            }
        }
        return null;
    }

    /** A folder's name as two places may each write it: case and spacing aside. */
    static String name(String label) {
        return label == null ? ""
                : label.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
