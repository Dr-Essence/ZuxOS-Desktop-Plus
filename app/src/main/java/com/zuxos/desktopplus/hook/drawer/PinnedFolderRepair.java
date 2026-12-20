package com.zuxos.desktopplus.hook.drawer;

import android.content.Context;
import android.os.Process;
import android.os.UserHandle;

import com.zuxos.desktopplus.core.Const;
import com.zuxos.desktopplus.core.L;
import com.zuxos.desktopplus.core.Storage;
import com.zuxos.desktopplus.hook.taskbar.TaskbarPins;
import com.zuxos.desktopplus.logic.DrawerArrange;
import com.zuxos.desktopplus.logic.FolderRepair;
import com.zuxos.desktopplus.model.AppsRepo;
import com.zuxos.desktopplus.model.DrawerStore;
import com.zuxos.desktopplus.model.Item;

import java.io.File;
import java.util.List;

/**
 * The drawer's folders put back, once, from the bar's copies of them ({@link FolderRepair}).
 *
 * <p>A prune that took apps on adopted storage for uninstalled while they were still loading
 * after a boot took them out of their folders, and folders it left with one app went. The bar
 * keeps each folder pinned to it whole, so the apps of those folders can be put back; folders
 * never pinned cannot. Runs at the drawer's first pass after the install, before its list is
 * built, and never again once it has run ({@link Const#FILE_FOLDER_REPAIR}).
 */
final class PinnedFolderRepair {

    private static boolean sTried;

    private PinnedFolderRepair() {
    }

    /** Whether the drawer's folders changed. */
    static boolean once(Context ctx, DrawerStore store) {
        if (sTried) {
            return false;
        }
        sTried = true;
        try {
            File done = Storage.file(ctx, Const.FILE_FOLDER_REPAIR);
            if (done.exists()) {
                return false;
            }
            UserHandle me = Process.myUserHandle();
            List<FolderRepair.Done> repaired = FolderRepair.fromPins(store.order(),
                    store.folders(), store.hidden(), TaskbarPins.saved(ctx),
                    key -> NativeDrawerHooks.installed(ctx, key), key -> lost(ctx, key, me));
            for (FolderRepair.Done folder : repaired) {
                L.i("folder repair: " + (folder.remade ? "made again " : "put back into ")
                        + "\"" + folder.folder.label + "\" - "
                        + NativeDrawerHooks.names(folder.apps));
            }
            if (!repaired.isEmpty()) {
                store.save();
                ZuiFolderCells.barsAgain();
            }
            // Queued after the drawer's save on the same thread: never there without it.
            Storage.writeAsync(done, "done\n");
            L.i("folder repair: " + repaired.size() + " folder(s) put back from the bar's copies");
            return !repaired.isEmpty();
        } catch (Throwable t) {
            L.w("folder repair: not done (" + t + ")");
            return false;
        }
    }

    /** An app of the tablet's own user on adopted storage: what the prune could have taken. */
    private static boolean lost(Context ctx, String key, UserHandle me) {
        Item app = key.endsWith("#0") ? DrawerArrange.appOf(key, null) : null;
        return app != null && AppsRepo.onAdoptedStorage(ctx, app.pkg, me);
    }
}
