package com.zuxos.desktopplus.logic;

import com.zuxos.desktopplus.model.Item;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The drawer's folders put back from the bar's copies of them.
 *
 * <p>A prune that took apps on adopted storage for uninstalled, while they were still loading
 * after a boot, took them out of the drawer's folders, and a folder left with one app gave its
 * place to that app. The bar keeps each folder pinned to it whole in its own file, so its copy
 * still names the apps the drawer's folder lost. Only apps that are loose now - in no folder,
 * not hidden, installed - and that the prune could have taken ({@code lost}) go back: an app
 * taken out of a folder on purpose since is left where it is.
 */
public final class FolderRepair {

    /** What was put back into one folder. */
    public static final class Done {
        /** The drawer's folder the apps went back into. */
        public final Item folder;
        /** Whether the folder itself was made again: the drawer had none of its id. */
        public final boolean remade;
        /** The apps put back, in the copy's order. */
        public final List<Item> apps = new ArrayList<>();

        Done(Item folder, boolean remade) {
            this.folder = folder;
            this.remade = remade;
        }
    }

    private FolderRepair() {
    }

    /**
     * For each folder in {@code pinned} (the bar's copies, in the bar's order):
     * <ul>
     *   <li>the drawer has a folder of the same id: the copy's apps that are loose and
     *   {@code lost} go back into it, each at its place in the copy;</li>
     *   <li>the drawer has none: the folder is made again, with the same id and name, when at
     *   least two of the copy's apps are loose and all but one at most are {@code lost} - what
     *   the prune leaves. It takes the place in {@code order} of the first of its apps there,
     *   else the order's end. Not beside a drawer folder of the same name, made again by hand.</li>
     * </ul>
     * An app goes back once, into the first folder that takes it. What was put back, folder by
     * folder; nothing the second time.
     */
    public static List<Done> fromPins(List<String> order, List<Item> folders, Set<String> hidden,
            List<Item> pinned, Predicate<String> installed, Predicate<String> lost) {
        List<Done> done = new ArrayList<>();
        for (Item pin : pinned) {
            if (pin == null || pin.type != Item.TYPE_FOLDER) {
                continue;
            }
            Item own = withId(folders, pin.id);
            if (own != null) {
                Done back = new Done(own, false);
                for (int rank = 0; rank < pin.children.size(); rank++) {
                    Item app = pin.children.get(rank);
                    if (loose(app, folders, hidden, installed) && lost.test(app.key())
                            && DrawerArrange.fileIntoAt(order, folders, own, app, rank)) {
                        back.apps.add(app);
                    }
                }
                if (!back.apps.isEmpty()) {
                    done.add(back);
                }
                continue;
            }
            if (withLabel(folders, pin.label) != null) {
                continue;
            }
            List<Item> apps = new ArrayList<>();
            List<String> keys = new ArrayList<>();
            int notLost = 0;
            for (Item app : pin.children) {
                if (loose(app, folders, hidden, installed) && !keys.contains(app.key())) {
                    apps.add(app);
                    keys.add(app.key());
                    if (!lost.test(app.key())) {
                        notLost++;
                    }
                }
            }
            if (apps.size() < 2 || notLost > 1) {
                continue;
            }
            Item folder = Item.folder(pin.label);
            folder.id = pin.id;
            int at = -1;
            for (String key : keys) {
                int i = order.indexOf(key);
                if (i >= 0 && (at < 0 || i < at)) {
                    at = i;
                }
            }
            // Before its first app, which then goes: the folder ends up where that app was.
            order.add(at >= 0 ? at : order.size(), folder.key());
            order.removeAll(keys);
            for (Item app : apps) {
                folder.children.add(DrawerArrange.copyOf(app));
            }
            folders.add(folder);
            Done made = new Done(folder, true);
            made.apps.addAll(apps);
            done.add(made);
        }
        return done;
    }

    /** An app in no folder of the drawer, not hidden, and installed. */
    private static boolean loose(Item app, List<Item> folders, Set<String> hidden,
            Predicate<String> installed) {
        String key = app.key();
        return DrawerArrange.appOf(key, null) != null && !hidden.contains(key)
                && DrawerArrange.folderOf(folders, key) == null && installed.test(key);
    }

    private static Item withId(List<Item> folders, String id) {
        for (Item folder : folders) {
            if (folder.id.equals(id)) {
                return folder;
            }
        }
        return null;
    }

    private static Item withLabel(List<Item> folders, String label) {
        for (Item folder : folders) {
            if (folder.label != null && folder.label.equals(label)) {
                return folder;
            }
        }
        return null;
    }
}
