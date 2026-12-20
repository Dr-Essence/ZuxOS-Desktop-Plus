package com.zuxos.desktopplus.model;

import android.content.Context;

import com.zuxos.desktopplus.core.Const;
import com.zuxos.desktopplus.core.L;
import com.zuxos.desktopplus.core.Storage;

import org.json.JSONArray;
import org.json.JSONObject;

import com.zuxos.desktopplus.logic.DrawerArrange;
import com.zuxos.desktopplus.logic.FolderMemory;
import com.zuxos.desktopplus.logic.MovedEntry;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Drawer state: a custom app order, drawer folders, and hidden apps.
 *
 * <p>Apps that live inside a drawer folder are not repeated in the flat list, which is what
 * makes folders feel like folders rather than duplicates.
 */
public final class DrawerStore {

    private final Context mCtx;
    private final List<String> mOrder = new ArrayList<>();
    private final List<Item> mFolders = new ArrayList<>();
    private final Set<String> mHidden = new HashSet<>();
    /** The apps taken out of the folders, oldest first, until they come back. */
    private final List<FolderMemory.Taken> mTaken = new ArrayList<>();

    private DrawerStore(Context ctx) {
        mCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
    }

    private static DrawerStore sShared;

    /**
     * The one drawer state of the process, loaded once. Each desktop and the stock drawer's
     * hooks used to keep a copy of their own and write it back whole, so whichever saved last
     * undid the others' changes - a reordered drawer, an app taken out of a folder.
     */
    public static synchronized DrawerStore shared(Context ctx) {
        if (sShared == null) {
            sShared = new DrawerStore(ctx);
            // Before any pass of this process changes it.
            Storage.keepDaily(Storage.file(sShared.mCtx, Const.FILE_DRAWER));
            sShared.load();
        }
        return sShared;
    }

    public List<String> order() {
        return mOrder;
    }

    public List<Item> folders() {
        return mFolders;
    }

    public Set<String> hidden() {
        return mHidden;
    }

    /** The apps taken out of the folders ({@link FolderMemory}), oldest first. */
    public List<FolderMemory.Taken> taken() {
        return mTaken;
    }

    public Item folderContaining(String key) {
        for (Item f : mFolders) {
            for (Item c : f.children) {
                if (c.key().equals(key)) {
                    return f;
                }
            }
        }
        return null;
    }

    public Set<String> keysInFolders() {
        Set<String> keys = new LinkedHashSet<>();
        for (Item f : mFolders) {
            for (Item c : f.children) {
                keys.add(c.key());
            }
        }
        return keys;
    }

    /**
     * Apps whose launcher entry moved follow it ({@link MovedEntry}) - in the folders, the
     * order and the hidden ones - and the drawer is saved when any did. What moved, for the log.
     *
     * @param launchable every launcher entry's key, in the app list's order
     */
    public synchronized List<String> followMoved(Collection<String> launchable) {
        List<String> moved = new ArrayList<>();
        for (int i = mOrder.size() - 1; i >= 0; i--) {
            String now = MovedEntry.replacement(mOrder.get(i), launchable);
            if (now != null) {
                moved.add(mOrder.get(i) + " -> " + now);
                if (mOrder.contains(now)) {
                    mOrder.remove(i);
                } else {
                    mOrder.set(i, now);
                }
            }
        }
        for (Item folder : mFolders) {
            for (Item child : folder.children) {
                String before = child.key();
                if (MovedEntry.follow(child, launchable)) {
                    moved.add(before + " -> " + child.key());
                }
            }
        }
        for (String key : new ArrayList<>(mHidden)) {
            String now = MovedEntry.replacement(key, launchable);
            if (now != null) {
                mHidden.remove(key);
                mHidden.add(now);
                moved.add(key + " -> " + now);
            }
        }
        if (!moved.isEmpty()) {
            // An app moved into a folder that held its new entry already is there once.
            DrawerArrange.dedupe(mOrder, mFolders);
            save();
        }
        return moved;
    }

    public synchronized void load() {
        mOrder.clear();
        mFolders.clear();
        mHidden.clear();
        mTaken.clear();
        java.io.File file = Storage.file(mCtx, Const.FILE_DRAWER);
        String raw = Storage.read(file);
        if (raw == null) {
            return;
        }
        try {
            JSONObject root = new JSONObject(raw);
            JSONArray order = root.optJSONArray("order");
            if (order != null) {
                for (int i = 0; i < order.length(); i++) {
                    mOrder.add(order.getString(i));
                }
            }
            JSONArray folders = root.optJSONArray("folders");
            if (folders != null) {
                for (int i = 0; i < folders.length(); i++) {
                    // One folder that cannot be read is left out, not the whole drawer with it.
                    try {
                        mFolders.add(Item.fromJson(folders.getJSONObject(i)));
                    } catch (Throwable bad) {
                        L.w("drawer: folder " + i + " unreadable, left out (" + bad + ")");
                    }
                }
            }
            JSONArray hidden = root.optJSONArray("hidden");
            if (hidden != null) {
                for (int i = 0; i < hidden.length(); i++) {
                    mHidden.add(hidden.getString(i));
                }
            }
            JSONArray taken = root.optJSONArray("taken");
            if (taken != null) {
                for (int i = 0; i < taken.length(); i++) {
                    try {
                        mTaken.add(FolderMemory.Taken.fromJson(taken.getJSONObject(i)));
                    } catch (Throwable bad) {
                        L.w("drawer: taken app " + i + " unreadable, let go (" + bad + ")");
                    }
                }
            }
            // A file from an older build can hold each app of a folder several times, saved again
            // every time ZUI bound it: the copies go, and a folder they leave with one app gives
            // its place to it - kept, it showed one app and ZUI would not open it.
            List<Item> before = new ArrayList<>(mFolders);
            int tidied = DrawerArrange.dedupe(mOrder, mFolders);
            if (tidied > 0) {
                StringBuilder broken = new StringBuilder();
                for (Item folder : before) {
                    if (!mFolders.contains(folder)) {
                        broken.append(broken.length() == 0 ? " - broken up: \"" : ", \"")
                                .append(folder.label).append('"');
                    }
                }
                L.i("drawer: " + tidied + " repeated app(s) or one-app folder(s) tidied"
                        + broken);
                save();
            }
        } catch (Throwable t) {
            // The next save writes over it: what is there is kept aside first.
            Storage.keepAside(file);
            L.e("drawer state is corrupt, starting empty; the old file kept as "
                    + file.getName() + ".bad", t);
        }
    }

    public synchronized void save() {
        try {
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("order", new JSONArray(mOrder));
            JSONArray folders = new JSONArray();
            for (Item f : mFolders) {
                folders.put(f.toJson());
            }
            root.put("folders", folders);
            root.put("hidden", new JSONArray(new ArrayList<>(mHidden)));
            JSONArray taken = new JSONArray();
            for (FolderMemory.Taken t : mTaken) {
                taken.put(t.toJson());
            }
            root.put("taken", taken);
            Storage.writeAsync(Storage.file(mCtx, Const.FILE_DRAWER), root.toString(2));
        } catch (Throwable t) {
            L.e("could not save drawer state", t);
        }
    }
}
