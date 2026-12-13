package org.pocketworkstation.pckeyboard;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class TextSearchModelTest {
    @Test public void allThousandMatchesAreSelectableAndSnapshotIsStable() {
        TextSearchModel model = new TextSearchModel();
        List<TextSearchModel.Record> records = new ArrayList<>();
        for (int i = 0; i < 1000; i++) records.add(new TextSearchModel.Record(i + 1, "Example " + i + " 😀", false));
        model.replace(records);
        model.filter(false, "EXAMPLE");
        assertEquals(1000, model.matches().size());
        model.selectAll();
        List<TextSearchModel.Record> snapshot = model.selection();
        assertEquals(1000, snapshot.size());
        model.filter(false, "999");
        assertEquals(0, model.selectedCount());
        assertEquals(1000, snapshot.size());
        model.selectAll();
        assertEquals(1000, model.selection().get(0).id);
        model.filter(true, "999");
        assertEquals(0, model.selectedCount());
    }

    @Test public void identityUsesPhraseIdAndFullClipboardTextNotHashOrPosition() {
        TextSearchModel model = new TextSearchModel();
        TextSearchModel.Record first = new TextSearchModel.Record(7, "same", false);
        TextSearchModel.Record second = new TextSearchModel.Record(8, "same", false);
        model.replace(Arrays.asList(first, second));
        model.toggle(first);
        model.replace(Arrays.asList(second, new TextSearchModel.Record(7, "changed", false)));
        assertEquals("changed", model.selection().get(0).text);
        model.filter(true, "");
        TextSearchModel.Record aa = new TextSearchModel.Record(-1, "Aa", true);
        TextSearchModel.Record bb = new TextSearchModel.Record(-1, "BB", true);
        assertEquals(aa.hashCode(), bb.hashCode());
        model.replace(Arrays.asList(aa, bb));
        model.toggle(aa);
        assertFalse(model.selected(bb));
        model.replace(Arrays.asList(bb));
        assertEquals(0, model.selectedCount());
    }

    @Test public void normalizedSearchMatchesUnicodeAndInvalidatesOnlyOnQueryOrRecordChanges() {
        TextSearchModel model = new TextSearchModel();
        List<TextSearchModel.Record> source = Arrays.asList(
                new TextSearchModel.Record(1, "Straße 世界 😀", false),
                new TextSearchModel.Record(2, "Other", false));
        model.replace(source);
        model.filter(false, "STRASSE");
        assertTrue(model.matches().isEmpty());
        model.filter(false, "世界");
        List<TextSearchModel.Record> first = model.matches();
        assertEquals("Straße 世界 😀", first.get(0).text);
        assertSame(first, model.matches());
        model.filter(false, "世界");
        assertSame(first, model.matches());
        model.filter(false, "😀");
        assertEquals(1, model.matches().size());
        model.replace(Arrays.asList(new TextSearchModel.Record(1, "updated", false)));
        assertTrue(model.matches().isEmpty());
        model.filter(false, "UPDATED");
        assertEquals(1, model.matches().size());
    }

    @Test public void editsThatNoLongerMatchAreRemovedWithoutChangingQuery() {
        TextSearchModel model = new TextSearchModel();
        model.filter(false, "HELLO");
        TextSearchModel.Record record = new TextSearchModel.Record(1, "hello 世界", false);
        model.replace(Arrays.asList(record));
        model.selectAll();
        model.replace(Arrays.asList(new TextSearchModel.Record(1, "goodbye", false),
                new TextSearchModel.Record(2, "hello new", false)));
        assertEquals(0, model.selectedCount());
        assertEquals(2, model.matches().get(0).id);
        model.toggle(record);
        assertEquals(0, model.selectedCount());
    }
}
