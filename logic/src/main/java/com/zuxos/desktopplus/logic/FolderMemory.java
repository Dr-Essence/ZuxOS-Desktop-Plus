package com.zuxos.desktopplus.logic;

import com.zuxos.desktopplus.model.Item;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The apps the drawer's prune takes out of its folders, remembered with their folder until they
 * come back.
 *
 * <p>The prune takes out the apps the system no longer knows. Once it took apps on adopted
 * storage that were only still loading after a boot, and their folders were lost for good: the
 * drawer kept no record of where they had been. Remembered, an app taken by mistake goes back
 * into its folder as soon as ZUX Home lists it again, and so does an app uninstalled and
 * installed again. A record lasts {@link #KEEP_MS}, and at most {@link #MOST} are kept.
 */
public final class FolderMemory {

    /** How long a record waits for its app. */
    public static final long KEEP_MS = 30L * 24 * 60 * 60 * 1000;

    /** The most records kept: the oldest go first. */
    public static final int MOST = 200;

    /** An app taken out of a folder of the drawer. */
    public static final class Taken {
        /** The app's key: {@code package/class#user}. */
        public final String key;
        /** Its name, for the folder it goes back into. */
        public final String label;
        /** The folder's id, kept to make it again under the same one: the bar's pins name it. */
        public final String folderId;
        /** The folder's name. */
        public final String folderLabel;
        /** Its place in the folder. */
        public final int rank;
        /** When it was taken, in milliseconds since the epoch. */
        public final long at;

        public Taken(String key, String label, String folderId, String folderLabel, int rank,
                long at) {
            this.key = key;
            this.label = label;
            this.folderId = folderId;
            this.folderLabel = folderLabel;
            this.rank = rank;
            this.at = at;
        }

        public JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("key", key);
            if (label != null) {
                o.put("label", label);
            }
            o.put("folder", folderId);
            if (folderLabel != null) {
                o.put("folderLabel", folderLabel);
            }
            o.put("rank", rank);
            o.put("at", at);
            return o;
        }

        public static Taken fromJson(JSONObject o) throws JSONException {
            return new Taken(o.getString("key"), o.has("label") ? o.getString("label") : null,
                    o.getString("folder"),
                    o.has("folderLabel") ? o.getString("folderLabel") : null,
                    o.optInt("rank", 0), o.optLong("at", 0));
        }
    }

    private FolderMemory() {
    }

    /**
     * What {@link DrawerArrange#forget} is about to take out of {@code folders} for
     * {@code gone}: each of those apps in a folder, and the app a folder is left with when the
     * forget breaks it up - remembered with the others, the folder can be made whole again.
     */
    public static List<Taken> taking(List<Item> folders, Set<String> gone, long now) {
        List<Taken> taken = new ArrayList<>();
        for (Item folder : folders) {
            List<Taken> going = new ArrayList<>();
            int staying = -1;
            int stay = 0;
            for (int rank = 0; rank < folder.children.size(); rank++) {
                Item app = folder.children.get(rank);
                if (app.type != Item.TYPE_APP) {
                    continue;
                }
                if (gone.contains(app.key())) {
                    going.add(new Taken(app.key(), app.label, folder.id, folder.label, rank, now));
                } else {
                    staying = rank;
                    stay++;
                }
            }
            if (going.isEmpty()) {
                continue;
            }
            taken.addAll(going);
            if (stay == 1) {
                Item last = folder.children.get(staying);
                taken.add(new Taken(last.key(), last.label, folder.id, folder.label, staying,
                        now));
            }
        }
        return taken;
    }

    /**
     * The taken apps that are back - listed by ZUX Home again, {@code present} - put back: into
     * their folder where the drawer still has it, by its id or else its name, each at its place;
     * where it does not, into the folder made again under its id and name once two or more of its
     * apps are back, in the order's place of the first of them. A record goes once its app is
     * back, or once the app was filed or hidden by hand meanwhile; the others wait. What was put
     * back, folder by folder.
     */
    public static List<FolderRepair.Done> back(List<String> order, List<Item> folders,
            Set<String> hidden, List<Taken> taken, Predicate<String> present) {
        List<FolderRepair.Done> done = new ArrayList<>();
        if (taken.isEmpty()) {
            return done;
        }
        taken.removeIf(t -> DrawerArrange.appOf(t.key, null) == null || hidden.contains(t.key)
                || DrawerArrange.folderOf(folders, t.key) != null);
        Map<String, List<Taken>> byFolder = new LinkedHashMap<>();
        for (Taken t : taken) {
            byFolder.computeIfAbsent(t.folderId, id -> new ArrayList<>()).add(t);
        }
        for (List<Taken> records : byFolder.values()) {
            List<Taken> ready = new ArrayList<>();
            List<String> keys = new ArrayList<>();
            for (Taken t : records) {
                if (present.test(t.key) && !keys.contains(t.key)) {
                    ready.add(t);
                    keys.add(t.key);
                }
            }
            Taken first = records.get(0);
            Item folder = FolderRepair.withId(folders, first.folderId);
            if (folder == null) {
                folder = FolderRepair.withName(folders, first.folderLabel);
            }
            boolean remade = folder == null;
            if (ready.isEmpty() || (remade && ready.size() < 2)) {
                continue;
            }
            if (remade) {
                folder = Item.folder(first.folderLabel);
                folder.id = first.folderId;
                FolderRepair.place(order, folder, keys);
                folders.add(folder);
            }
            ready.sort((a, b) -> Integer.compare(a.rank, b.rank));
            FolderRepair.Done back = new FolderRepair.Done(folder, remade,
                    "the apps taken out of it");
            for (Taken t : ready) {
                Item app = DrawerArrange.appOf(t.key, t.label);
                if (app != null && DrawerArrange.fileIntoAt(order, folders, folder, app, t.rank)) {
                    back.apps.add(app);
                }
            }
            for (Taken t : records) {
                if (keys.contains(t.key)) {
                    taken.remove(t);
                }
            }
            if (!back.apps.isEmpty()) {
                done.add(back);
            }
        }
        return done;
    }

    /**
     * The records older than {@link #KEEP_MS} let go, and the oldest past {@link #MOST}. True
     * when any went.
     */
    public static boolean trim(List<Taken> taken, long now) {
        int before = taken.size();
        taken.removeIf(t -> now - t.at > KEEP_MS);
        while (taken.size() > MOST) {
            taken.remove(0);
        }
        return taken.size() != before;
    }
}
