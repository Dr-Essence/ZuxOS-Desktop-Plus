package com.zuxos.desktopplus.logic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.zuxos.desktopplus.model.Item;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The drawer's folders put back from the bar's copies of them: the apps a prune took out while
 * they were loading go back, a folder it emptied is made again where it was, and nothing a user
 * did on purpose is undone.
 */
public class FolderRepairTest {

    private static final Set<String> NONE = Collections.emptySet();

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

    private static Item folder(String label, Item... apps) {
        Item folder = Item.folder(label);
        folder.children.addAll(Arrays.asList(apps));
        return folder;
    }

    /** The bar's copy of a folder: the same id and name, its own app list. */
    private static Item copyOf(Item folder, Item... apps) {
        Item copy = Item.folder(folder.label);
        copy.id = folder.id;
        copy.children.addAll(Arrays.asList(apps));
        return copy;
    }

    private static Set<String> set(Item... items) {
        return new HashSet<>(keys(items));
    }

    @Test
    public void lostAppsGoBackIntoTheirFolderAtTheirPlace() {
        Item a = app("a");
        Item b = app("b");
        Item c = app("c");
        Item d = app("d");
        Item x = app("x");
        Item own = folder("Mail", a, c);
        List<Item> folders = new ArrayList<>(Collections.singletonList(own));
        List<String> order = new ArrayList<>(Arrays.asList(own.key(), b.key(), x.key()));
        Set<String> lost = set(b, d);

        List<FolderRepair.Done> done = FolderRepair.fromPins(order, folders, NONE,
                Collections.singletonList(copyOf(own, a, b, c, d)), key -> true, lost::contains);

        assertEquals(keys(a, b, c, d), keys(own.children.toArray(new Item[0])));
        assertEquals(Arrays.asList(own.key(), x.key()), order);
        assertEquals(1, done.size());
        assertFalse(done.get(0).remade);
        assertEquals(keys(b, d), keys(done.get(0).apps.toArray(new Item[0])));
    }

    @Test
    public void onlyLooseLostInstalledAppsGoBack() {
        Item a = app("a");
        Item internal = app("internal");
        Item hidden = app("hidden");
        Item elsewhere = app("elsewhere");
        Item gone = app("gone");
        Item own = folder("Mail", a);
        Item other = folder("Other", elsewhere, app("y"));
        List<Item> folders = new ArrayList<>(Arrays.asList(own, other));
        List<String> order = new ArrayList<>(Arrays.asList(own.key(), other.key()));
        Set<String> lost = set(hidden, elsewhere, gone);

        List<FolderRepair.Done> done = FolderRepair.fromPins(order, folders, set(hidden),
                Collections.singletonList(copyOf(own, a, internal, hidden, elsewhere, gone)),
                key -> !key.equals(gone.key()), lost::contains);

        assertTrue(done.isEmpty());
        assertEquals(keys(a), keys(own.children.toArray(new Item[0])));
        assertEquals(2, other.children.size());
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

        List<FolderRepair.Done> done = FolderRepair.fromPins(order, folders, NONE,
                Collections.singletonList(pinned), key -> true, set(thunder)::contains);

        assertEquals(1, folders.size());
        Item made = folders.get(0);
        assertEquals(pinned.id, made.id);
        assertEquals("Mail", made.label);
        assertEquals(keys(proton, thunder), keys(made.children.toArray(new Item[0])));
        assertEquals(Arrays.asList(x.key(), made.key(), y.key()), order);
        assertTrue(done.get(0).remade);
        assertEquals(keys(proton, thunder), keys(done.get(0).apps.toArray(new Item[0])));
    }

    @Test
    public void aFolderMadeAgainWithNoneOfItsAppsInTheOrderGoesAtTheEnd() {
        Item a = app("a");
        Item b = app("b");
        Item x = app("x");
        Item pinned = folder("Games", a, b);
        List<Item> folders = new ArrayList<>();
        List<String> order = new ArrayList<>(Collections.singletonList(x.key()));

        FolderRepair.fromPins(order, folders, NONE, Collections.singletonList(pinned),
                key -> true, set(a, b)::contains);

        assertEquals(Arrays.asList(x.key(), pinned.key()), order);
    }

    @Test
    public void noFolderMadeFromFewerThanTwoLooseApps() {
        Item a = app("a");
        Item b = app("b");
        Item other = folder("Other", a, app("y"));
        List<Item> folders = new ArrayList<>(Collections.singletonList(other));
        List<String> order = new ArrayList<>(Collections.singletonList(other.key()));

        List<FolderRepair.Done> done = FolderRepair.fromPins(order, folders, NONE,
                Collections.singletonList(folder("Mail", a, b)), key -> true,
                set(a, b)::contains);

        assertTrue(done.isEmpty());
        assertEquals(1, folders.size());
        assertEquals(Collections.singletonList(other.key()), order);
    }

    @Test
    public void noFolderMadeWhenTwoOfItsAppsWereNotLost() {
        // Broken up on purpose: apps on the tablet's own storage were never pruned.
        Item a = app("a");
        Item b = app("b");
        Item c = app("c");
        List<Item> folders = new ArrayList<>();
        List<String> order = new ArrayList<>(Arrays.asList(a.key(), b.key()));

        List<FolderRepair.Done> done = FolderRepair.fromPins(order, folders, NONE,
                Collections.singletonList(folder("Tools", a, b, c)), key -> true,
                set(c)::contains);

        assertTrue(done.isEmpty());
        assertTrue(folders.isEmpty());
        assertEquals(Arrays.asList(a.key(), b.key()), order);
    }

    @Test
    public void noFolderMadeBesideOneOfTheSameName() {
        Item a = app("a");
        Item b = app("b");
        Item byHand = folder("Mail", app("z"), app("w"));
        List<Item> folders = new ArrayList<>(Collections.singletonList(byHand));
        List<String> order = new ArrayList<>(Collections.singletonList(byHand.key()));

        List<FolderRepair.Done> done = FolderRepair.fromPins(order, folders, NONE,
                Collections.singletonList(folder("Mail", a, b)), key -> true,
                set(a, b)::contains);

        assertTrue(done.isEmpty());
        assertEquals(1, folders.size());
    }

    @Test
    public void anAppInTwoCopiesGoesIntoTheFirstOnly() {
        Item a = app("a");
        Item first = folder("First", app("f1"), app("f2"));
        Item second = folder("Second", app("s1"), app("s2"));
        List<Item> folders = new ArrayList<>(Arrays.asList(first, second));
        List<String> order = new ArrayList<>(Arrays.asList(first.key(), second.key()));
        Item firstCopy = copyOf(first, a);
        firstCopy.children.addAll(first.children);
        Item secondCopy = copyOf(second, a);
        secondCopy.children.addAll(second.children);

        FolderRepair.fromPins(order, folders, NONE, Arrays.asList(firstCopy, secondCopy),
                key -> true, set(a)::contains);

        assertEquals(3, first.children.size());
        assertEquals(a.key(), first.children.get(0).key());
        assertEquals(2, second.children.size());
    }

    @Test
    public void appPinsAreLeftAlone() {
        Item a = app("a");
        List<Item> folders = new ArrayList<>();
        List<String> order = new ArrayList<>(Collections.singletonList(a.key()));

        List<FolderRepair.Done> done = FolderRepair.fromPins(order, folders, NONE,
                Collections.singletonList(a), key -> true, key -> true);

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
        Item lostFolder = folder("Gone", b, c);
        List<Item> folders = new ArrayList<>(Collections.singletonList(own));
        List<String> order = new ArrayList<>(Arrays.asList(own.key(), b.key()));
        List<Item> pinned = Arrays.asList(copyOf(own, a, d), lostFolder);
        Set<String> lost = set(b, c, d);

        assertEquals(2, FolderRepair.fromPins(order, folders, NONE, pinned, key -> true,
                lost::contains).size());
        List<String> orderAfter = new ArrayList<>(order);
        int foldersAfter = folders.size();

        assertTrue(FolderRepair.fromPins(order, folders, NONE, pinned, key -> true,
                lost::contains).isEmpty());
        assertEquals(orderAfter, order);
        assertEquals(foldersAfter, folders.size());
    }
}
