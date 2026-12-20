package com.zuxos.desktopplus.logic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.zuxos.desktopplus.model.Item;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The drawer's folders put back from the copies other places keep of them: the apps a prune
 * took out go back wherever they are stored now, a folder it emptied is made again where it was,
 * and nothing a user did on purpose - nor a preset folder of ZUI's - is brought into the drawer.
 */
public class FolderRepairTest {

    private static final Set<String> NONE = Collections.emptySet();
    private static final Predicate<String> ALL = key -> true;
    private static final Collection<String> NOTHING_MOVED = Collections.emptyList();

    private static Item app(String name) {
        return Item.app("p." + name, "C", 0, name);
    }

    private static List<String> keys(Item... items) {
        List<String> keys = new ArrayList<>();
        for (Item item : items) {
            keys.add(item.key());
        }
        return keys;
    }

    private static List<String> keys(List<Item> items) {
        return keys(items.toArray(new Item[0]));
    }

    private static Item folder(String label, Item... apps) {
        Item folder = Item.folder(label);
        folder.children.addAll(Arrays.asList(apps));
        return folder;
    }

    /** A copy of one of the drawer's folders: the same id and name, its own app list. */
    private static FolderRepair.Copy drawers(Item folder, Item... apps) {
        Item copy = Item.folder(folder.label);
        copy.id = folder.id;
        copy.children.addAll(Arrays.asList(apps));
        return new FolderRepair.Copy(copy, "the bar's copy", true, false);
    }

    /** A folder of one of ZUX Home's home screens: its own id, a name, apps. */
    private static FolderRepair.Copy zuis(String label, Item... apps) {
        return new FolderRepair.Copy(folder(label, apps), "launcher.db", false, true);
    }

    private static List<FolderRepair.Done> repair(List<String> order, List<Item> folders,
            Set<String> hidden, Predicate<String> installed, FolderRepair.Copy... copies) {
        return FolderRepair.fromCopies(order, folders, hidden, Arrays.asList(copies), installed,
                ALL, NOTHING_MOVED);
    }

    private static Set<String> set(Item... items) {
        return new HashSet<>(keys(items));
    }

    @Test
    public void looseAppsGoBackIntoTheirFolderAtTheirPlace() {
        Item a = app("a");
        Item b = app("b");
        Item c = app("c");
        Item d = app("d");
        Item x = app("x");
        Item own = folder("Mail", a, c);
        List<Item> folders = new ArrayList<>(Collections.singletonList(own));
        List<String> order = new ArrayList<>(Arrays.asList(own.key(), b.key(), x.key()));

        List<FolderRepair.Done> done = repair(order, folders, NONE, ALL,
                drawers(own, a, b, c, d));

        assertEquals(keys(a, b, c, d), keys(own.children));
        assertEquals(Arrays.asList(own.key(), x.key()), order);
        assertEquals(1, done.size());
        assertFalse(done.get(0).remade);
        assertEquals("the bar's copy", done.get(0).source);
        assertEquals(keys(b, d), keys(done.get(0).apps));
    }

    @Test
    public void onlyLooseInstalledAppsGoBack() {
        Item a = app("a");
        Item hidden = app("hidden");
        Item elsewhere = app("elsewhere");
        Item gone = app("gone");
        Item own = folder("Mail", a);
        Item other = folder("Other", elsewhere, app("y"));
        List<Item> folders = new ArrayList<>(Arrays.asList(own, other));
        List<String> order = new ArrayList<>(Arrays.asList(own.key(), other.key()));

        List<FolderRepair.Done> done = repair(order, folders, set(hidden),
                key -> !key.equals(gone.key()), drawers(own, a, hidden, elsewhere, gone));

        assertTrue(done.isEmpty());
        assertEquals(keys(a), keys(own.children));
        assertEquals(2, other.children.size());
    }

    @Test
    public void aHomeScreenFolderFindsTheDrawersByItsName() {
        Item a = app("a");
        Item titanium = app("titanium");
        Item own = folder("Browsers", a);
        List<Item> folders = new ArrayList<>(Collections.singletonList(own));
        List<String> order = new ArrayList<>(Arrays.asList(own.key(), titanium.key()));

        List<FolderRepair.Done> done = repair(order, folders, NONE, ALL,
                zuis("  browsers ", titanium, a));

        // Back at its place in the copy: before a.
        assertEquals(keys(titanium, a), keys(own.children));
        assertEquals(Collections.singletonList(own.key()), order);
        assertEquals(keys(titanium), keys(done.get(0).apps));
    }

    @Test
    public void aLostFolderIsMadeAgainWhereItsFirstAppIs() {
        Item proton = app("proton");
        Item thunder = app("thunder");
        Item x = app("x");
        Item y = app("y");
        Item pinned = folder("Mail", proton, thunder);
        List<Item> folders = new ArrayList<>();
        // The prune left the folder's last app in its place; the other one is out of the order.
        List<String> order = new ArrayList<>(Arrays.asList(x.key(), proton.key(), y.key()));

        List<FolderRepair.Done> done = repair(order, folders, NONE, ALL,
                drawers(pinned, proton, thunder));

        assertEquals(1, folders.size());
        Item made = folders.get(0);
        assertEquals(pinned.id, made.id);
        assertEquals("Mail", made.label);
        assertEquals(keys(proton, thunder), keys(made.children));
        assertEquals(Arrays.asList(x.key(), made.key(), y.key()), order);
        assertTrue(done.get(0).remade);
        assertEquals(keys(proton, thunder), keys(done.get(0).apps));
    }

    @Test
    public void aFolderMadeAgainWithNoneOfItsAppsInTheOrderGoesAtTheEnd() {
        Item a = app("a");
        Item b = app("b");
        Item x = app("x");
        Item pinned = folder("Games", a, b);
        List<Item> folders = new ArrayList<>();
        List<String> order = new ArrayList<>(Collections.singletonList(x.key()));

        repair(order, folders, NONE, ALL, drawers(pinned, a, b));

        assertEquals(Arrays.asList(x.key(), pinned.key()), order);
    }

    @Test
    public void noFolderMadeFromFewerThanTwoLooseApps() {
        Item a = app("a");
        Item b = app("b");
        Item other = folder("Other", a, app("y"));
        List<Item> folders = new ArrayList<>(Collections.singletonList(other));
        List<String> order = new ArrayList<>(Collections.singletonList(other.key()));

        List<FolderRepair.Done> done = repair(order, folders, NONE, ALL,
                drawers(folder("Mail"), a, b));

        assertTrue(done.isEmpty());
        assertEquals(1, folders.size());
        assertEquals(Collections.singletonList(other.key()), order);
    }

    @Test
    public void aDrawerFolderBrokenUpByHandIsNotMadeAgain() {
        // Taken apart by hand, every app stays in the order where it was dropped.
        Item a = app("a");
        Item b = app("b");
        Item c = app("c");
        List<Item> folders = new ArrayList<>();
        List<String> order = new ArrayList<>(Arrays.asList(a.key(), b.key(), c.key()));

        List<FolderRepair.Done> done = repair(order, folders, NONE, ALL,
                drawers(folder("Tools"), a, b, c));

        assertTrue(done.isEmpty());
        assertTrue(folders.isEmpty());
        assertEquals(Arrays.asList(a.key(), b.key(), c.key()), order);
    }

    @Test
    public void aHomeScreenFolderOfTheOwnersAppsIsMadeAgainUnderANewId() {
        Item claude = app("claude");
        Item lumo = app("lumo");
        Item x = app("x");
        List<Item> folders = new ArrayList<>();
        List<String> order = new ArrayList<>(Arrays.asList(x.key(), claude.key(), lumo.key()));
        FolderRepair.Copy home = zuis("AI", claude, lumo);

        List<FolderRepair.Done> done = repair(order, folders, NONE, ALL, home);

        assertEquals(1, folders.size());
        Item made = folders.get(0);
        assertEquals("AI", made.label);
        assertNotEquals(home.folder.id, made.id);
        assertEquals(keys(claude, lumo), keys(made.children));
        assertEquals(Arrays.asList(x.key(), made.key()), order);
        assertTrue(done.get(0).remade);
    }

    @Test
    public void zuisPresetFoldersAreNotMadeAgain() {
        Item maps = app("maps");
        Item mail = app("mail");
        Item mine = app("mine");
        List<Item> folders = new ArrayList<>();
        List<String> order = new ArrayList<>(Arrays.asList(maps.key(), mail.key(), mine.key()));
        Set<String> owners = set(mine);

        List<FolderRepair.Done> done = FolderRepair.fromCopies(order, folders, NONE,
                Collections.singletonList(zuis("Google", maps, mail, mine)), ALL,
                owners::contains, NOTHING_MOVED);

        assertTrue(done.isEmpty());
        assertTrue(folders.isEmpty());
    }

    @Test
    public void noFolderMadeWithoutAName() {
        Item a = app("a");
        Item b = app("b");
        List<Item> folders = new ArrayList<>();
        List<String> order = new ArrayList<>();

        assertTrue(repair(order, folders, NONE, ALL, zuis(" ", a, b)).isEmpty());
        assertTrue(folders.isEmpty());
    }

    @Test
    public void anAppWhoseEntryMovedGoesBackUnderItsEntryNow() {
        Item a = app("a");
        Item old = Item.app("p.fdroid", "org.fdroid.MainActivity", 0, "F-Droid");
        Item now = Item.app("p.fdroid", "org.fdroid.IconActivity", 0, "F-Droid");
        Item own = folder("Stores", a);
        List<Item> folders = new ArrayList<>(Collections.singletonList(own));
        List<String> order = new ArrayList<>(Arrays.asList(own.key(), now.key()));

        FolderRepair.fromCopies(order, folders, NONE,
                Collections.singletonList(drawers(own, a, old)), ALL, ALL,
                Arrays.asList(a.key(), now.key()));

        assertEquals(keys(a, now), keys(own.children));
        assertEquals(Collections.singletonList(own.key()), order);
    }

    @Test
    public void anAppInTwoCopiesGoesIntoTheFirstOnly() {
        Item a = app("a");
        Item first = folder("First", app("f1"), app("f2"));
        Item second = folder("Second", app("s1"), app("s2"));
        List<Item> folders = new ArrayList<>(Arrays.asList(first, second));
        List<String> order = new ArrayList<>(Arrays.asList(first.key(), second.key()));
        FolderRepair.Copy firstCopy = drawers(first, a);
        firstCopy.folder.children.addAll(first.children);
        FolderRepair.Copy secondCopy = drawers(second, a);
        secondCopy.folder.children.addAll(second.children);

        repair(order, folders, NONE, ALL, firstCopy, secondCopy);

        assertEquals(3, first.children.size());
        assertEquals(a.key(), first.children.get(0).key());
        assertEquals(2, second.children.size());
    }

    @Test
    public void appPinsAreLeftAlone() {
        Item a = app("a");
        List<Item> folders = new ArrayList<>();
        List<String> order = new ArrayList<>(Collections.singletonList(a.key()));

        List<FolderRepair.Done> done = repair(order, folders, NONE, ALL,
                new FolderRepair.Copy(a, "the bar's copy", true, false));

        assertTrue(done.isEmpty());
        assertTrue(folders.isEmpty());
        assertEquals(Collections.singletonList(a.key()), order);
    }

    @Test
    public void aSecondRunChangesNothing() {
        Item a = app("a");
        Item b = app("b");
        Item c = app("c");
        Item d = app("d");
        Item own = folder("Kept", a);
        Item gone = folder("Gone");
        List<Item> folders = new ArrayList<>(Collections.singletonList(own));
        List<String> order = new ArrayList<>(Arrays.asList(own.key(), b.key()));
        FolderRepair.Copy[] copies = {drawers(own, a, d), drawers(gone, b, c)};

        assertEquals(2, repair(order, folders, NONE, ALL, copies).size());
        List<String> orderAfter = new ArrayList<>(order);
        int foldersAfter = folders.size();

        assertTrue(repair(order, folders, NONE, ALL, copies).isEmpty());
        assertEquals(orderAfter, order);
        assertEquals(foldersAfter, folders.size());
    }
}
