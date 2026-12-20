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
 * The apps the drawer's prune takes out of its folders, remembered: each goes back into its
 * folder when ZUX Home lists it again - made again with its id and name once two of its apps
 * are back - and nothing the user changed meanwhile is undone.
 */
public class FolderMemoryTest {

    private static final Set<String> NONE = Collections.emptySet();
    private static final long NOW = 1_000_000_000_000L;

    private static Item app(String name) {
        return Item.app("p." + name, "C", 0, name);
    }

    private static Item folder(String label, Item... apps) {
        Item folder = Item.folder(label);
        folder.children.addAll(Arrays.asList(apps));
        return folder;
    }

    private static List<String> keys(List<Item> items) {
        List<String> keys = new ArrayList<>();
        for (Item item : items) {
            keys.add(item.key());
        }
        return keys;
    }

    private static Set<String> set(Item... items) {
        Set<String> keys = new HashSet<>();
        for (Item item : items) {
            keys.add(item.key());
        }
        return keys;
    }

    /** The prune as the drawer runs it: what it takes remembered, then taken. */
    private static List<FolderMemory.Taken> prune(List<String> order, List<Item> folders,
            Set<String> gone) {
        List<FolderMemory.Taken> taken = FolderMemory.taking(folders, gone, NOW);
        DrawerArrange.forget(order, folders, gone);
        return taken;
    }

    @Test
    public void takingRemembersEachAppAndTheLastOfAFolderBrokenUp() {
        Item a = app("a");
        Item b = app("b");
        Item c = app("c");
        Item mail = folder("Mail", a, b);
        Item tools = folder("Tools", c, app("d"), app("e"));
        List<Item> folders = new ArrayList<>(Arrays.asList(mail, tools));

        List<FolderMemory.Taken> taken = FolderMemory.taking(folders, set(a, c), NOW);

        assertEquals(3, taken.size());
        assertEquals(a.key(), taken.get(0).key);
        assertEquals(0, taken.get(0).rank);
        assertEquals(mail.id, taken.get(0).folderId);
        assertEquals("Mail", taken.get(0).folderLabel);
        // Mail is left with b alone, which the forget puts in its place.
        assertEquals(b.key(), taken.get(1).key);
        assertEquals(1, taken.get(1).rank);
        assertEquals(c.key(), taken.get(2).key);
        assertEquals(tools.id, taken.get(2).folderId);
    }

    @Test
    public void anAppBackGoesIntoItsFolderAtItsPlace() {
        Item a = app("a");
        Item b = app("b");
        Item c = app("c");
        Item tools = folder("Tools", a, b, c);
        List<Item> folders = new ArrayList<>(Collections.singletonList(tools));
        List<String> order = new ArrayList<>(Collections.singletonList(tools.key()));
        List<FolderMemory.Taken> taken = prune(order, folders, set(b));
        assertEquals(2, tools.children.size());

        List<FolderRepair.Done> done = FolderMemory.back(order, folders, NONE, taken,
                set(a, b, c)::contains);

        assertEquals(keys(Arrays.asList(a, b, c)), keys(tools.children));
        assertEquals(Collections.singletonList(tools.key()), order);
        assertFalse(done.get(0).remade);
        assertTrue(taken.isEmpty());
    }

    @Test
    public void anAppNotBackYetWaits() {
        Item a = app("a");
        Item b = app("b");
        Item c = app("c");
        Item tools = folder("Tools", a, b, c);
        List<Item> folders = new ArrayList<>(Collections.singletonList(tools));
        List<String> order = new ArrayList<>(Collections.singletonList(tools.key()));
        List<FolderMemory.Taken> taken = prune(order, folders, set(b));

        assertTrue(FolderMemory.back(order, folders, NONE, taken, set(a, c)::contains)
                .isEmpty());
        assertEquals(1, taken.size());
        assertEquals(2, tools.children.size());
    }

    @Test
    public void aFolderBrokenUpIsMadeWholeAgainUnderItsIdAndName() {
        Item x = app("x");
        Item a = app("a");
        Item b = app("b");
        Item c = app("c");
        Item mail = folder("Mail", a, b, c);
        List<Item> folders = new ArrayList<>(Collections.singletonList(mail));
        List<String> order = new ArrayList<>(Arrays.asList(x.key(), mail.key()));
        List<FolderMemory.Taken> taken = prune(order, folders, set(a, c));
        assertTrue(folders.isEmpty());
        assertEquals(Arrays.asList(x.key(), b.key()), order);

        // One app back is not yet a folder: with b, it is.
        List<FolderRepair.Done> done = FolderMemory.back(order, folders, NONE, taken,
                set(x, a, b)::contains);

        assertEquals(1, folders.size());
        Item made = folders.get(0);
        assertEquals(mail.id, made.id);
        assertEquals("Mail", made.label);
        assertEquals(keys(Arrays.asList(a, b)), keys(made.children));
        assertEquals(Arrays.asList(x.key(), made.key()), order);
        assertTrue(done.get(0).remade);
        assertEquals(1, taken.size());

        FolderMemory.back(order, folders, NONE, taken, set(x, a, b, c)::contains);

        assertEquals(keys(Arrays.asList(a, b, c)), keys(made.children));
        assertTrue(taken.isEmpty());
    }

    @Test
    public void oneAppBackAloneDoesNotMakeAFolder() {
        Item a = app("a");
        Item b = app("b");
        Item mail = folder("Mail", a, b);
        List<Item> folders = new ArrayList<>(Collections.singletonList(mail));
        List<String> order = new ArrayList<>(Collections.singletonList(mail.key()));
        List<FolderMemory.Taken> taken = prune(order, folders, set(a, b));

        assertTrue(FolderMemory.back(order, folders, NONE, taken, set(a)::contains).isEmpty());
        assertTrue(folders.isEmpty());
        assertEquals(2, taken.size());
    }

    @Test
    public void anAppFiledOrHiddenByHandMeanwhileIsLetGo() {
        Item a = app("a");
        Item b = app("b");
        Item c = app("c");
        Item tools = folder("Tools", a, b, c, app("d"));
        Item other = folder("Other", app("y"), app("z"));
        List<Item> folders = new ArrayList<>(Arrays.asList(tools, other));
        List<String> order = new ArrayList<>(Arrays.asList(tools.key(), other.key()));
        List<FolderMemory.Taken> taken = prune(order, folders, set(a, b));
        other.children.add(DrawerArrange.copyOf(a));

        List<FolderRepair.Done> done = FolderMemory.back(order, folders, set(b), taken,
                set(a, b)::contains);

        assertTrue(done.isEmpty());
        assertTrue(taken.isEmpty());
        assertEquals(2, tools.children.size());
    }

    @Test
    public void trimLetsGoOfOldRecordsAndTheOldestPastTheMost() {
        List<FolderMemory.Taken> taken = new ArrayList<>();
        taken.add(new FolderMemory.Taken("p.old/C#0", null, "f", "F", 0,
                NOW - FolderMemory.KEEP_MS - 1));
        for (int i = 0; i < FolderMemory.MOST + 5; i++) {
            taken.add(new FolderMemory.Taken("p." + i + "/C#0", null, "f", "F", i, NOW - 1000 + i));
        }

        assertTrue(FolderMemory.trim(taken, NOW));

        assertEquals(FolderMemory.MOST, taken.size());
        assertEquals("p.5/C#0", taken.get(0).key);
        assertFalse(FolderMemory.trim(taken, NOW));
    }

    @Test
    public void aRecordReadsBackAsWritten() throws Exception {
        FolderMemory.Taken t = new FolderMemory.Taken("p.a/C#0", "A", "id-1", "AI", 3, NOW);

        FolderMemory.Taken back = FolderMemory.Taken.fromJson(t.toJson());

        assertEquals(t.key, back.key);
        assertEquals(t.label, back.label);
        assertEquals(t.folderId, back.folderId);
        assertEquals(t.folderLabel, back.folderLabel);
        assertEquals(t.rank, back.rank);
        assertEquals(t.at, back.at);
    }
}
