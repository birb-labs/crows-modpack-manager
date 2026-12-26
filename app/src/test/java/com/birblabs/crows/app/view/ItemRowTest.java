package com.birblabs.crows.app.view;

import static com.birblabs.crows.modpack.ModRecord.Source.CURSEFORGE;
import static com.birblabs.crows.modpack.ModRecord.Source.MODRINTH;
import static com.birblabs.crows.modpack.ModRecord.Source.NONE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.ModRecord;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ItemRowTest {
    private static ItemRow row(String title, String version, ModRecord.Source source, boolean enabled, boolean locked,
            boolean update, List<String> warnings) {
        return new ItemRow(title, title, title.toLowerCase() + "-file.jar", "", source, NONE, version,
                List.of("forge"), List.of("mezz"), enabled, locked, update, warnings);
    }

    private static final ItemRow JEI = row("JEI", "15.2.0", CURSEFORGE, true, false, false, List.of());
    private static final ItemRow JADE = row("Jade", "11.12.0", MODRINTH, false, true, true, List.of("missing"));

    private static List<String> sorted(Column column) {
        return List.of(JEI, JADE).stream().sorted(ItemRow.by(column)).map(ItemRow::title).toList();
    }

    @Test
    void versions_are_compared_by_their_parts() {
        assertTrue(Versions.compare("11.12.0", "11.8.0") > 0);
        assertTrue(Versions.compare("1.0.1", "1.0") > 0);
        assertTrue(Versions.compare("1.0", "1.0-beta.2") > 0);
        assertTrue(Versions.compare("1.0-beta.10", "1.0-beta.9") > 0);
        assertTrue(Versions.compare("jei-1.20.1-15.3.0.jar", "jei-1.20.1-15.2.0.jar") > 0);
        assertEquals(0, Versions.compare("2.0", "2.0"));
    }

    // A sort fails outright when the order it is given goes round in a circle.
    @Test
    void the_order_of_versions_never_goes_round_in_a_circle() {
        var versions = List.of("1.0", "1.0.1", "1.0-beta", "1.20", "1.20.1", "1.20-pre1", "1.20-rc1", "23w31a",
                "1.20.1-fabric", "1.20.1-2", "b1.7.3", "Snapshot", "26.1-snapshot-1", "26.1", "3D Shareware v1.34", "");
        for (var a : versions) {
            for (var b : versions) {
                assertEquals(Integer.signum(Versions.compare(a, b)), -Integer.signum(Versions.compare(b, a)),
                        a + " " + b);
                for (var c : versions) {
                    if (Versions.compare(a, b) <= 0 && Versions.compare(b, c) <= 0) {
                        assertTrue(Versions.compare(a, c) <= 0, a + " <= " + b + " <= " + c);
                    }
                }
            }
        }
    }

    @Test
    void every_column_but_the_picture_can_be_sorted() {
        assertEquals(List.of("Jade", "JEI"), sorted(Column.NAME));
        assertEquals(List.of("Jade", "JEI"), sorted(Column.VERSION));
        assertEquals(List.of("Jade", "JEI"), sorted(Column.SOURCES));
        assertEquals(List.of("Jade", "JEI"), sorted(Column.ACTIONS));
        assertEquals(List.of("JEI", "Jade"), sorted(Column.ENABLED));
        assertEquals(List.of("Jade", "JEI"), sorted(Column.LOADER));
        assertEquals(List.of("Jade", "JEI"), sorted(Column.CREATOR));
    }

    @Test
    void the_text_looks_through_everything_the_columns_show() {
        for (var wanted : List.of("jad", "jade-file", "11.12", "FORGE", "mezz", "modrinth")) {
            assertTrue(ItemFilter.NONE.withText(wanted).matches(JADE), wanted);
        }
        assertFalse(ItemFilter.NONE.withText("sodium").matches(JADE));
    }

    @Test
    void each_filter_narrows_on_its_own() {
        assertTrue(ItemFilter.NONE.matches(JEI));
        assertFalse(ItemFilter.NONE.withSource(MODRINTH).matches(JEI));
        assertTrue(ItemFilter.NONE.withSource(MODRINTH).matches(JADE));
        assertFalse(ItemFilter.NONE.withLoader("fabric").matches(JEI));
        assertFalse(ItemFilter.NONE.withCreator("other").matches(JEI));
        assertFalse(ItemFilter.NONE.withEnabled(false).matches(JEI));
        assertTrue(ItemFilter.NONE.withEnabled(false).matches(JADE));
        for (var flag : ItemFilter.Flag.values()) {
            assertTrue(ItemFilter.NONE.withFlags(Set.of(flag)).matches(JADE), flag.name());
            assertFalse(ItemFilter.NONE.withFlags(Set.of(flag)).matches(JEI), flag.name());
        }
    }
}
