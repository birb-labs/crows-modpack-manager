package com.birblabs.crows.modpack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.birblabs.crows.modpack.InstanceGroups.Sub;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InstanceGroupsTest {
    private static final Sub SERVERS = new Sub("s1", "Mine", "Servers", "#ff0000", "line.server");

    @TempDir
    Path dir;

    private static List<String> summary(List<InstanceGroups.View> views) {
        return views.stream()
                .map(view -> view.name() + view.instances() + (view.subgroups().isEmpty() ? "" : summary(view.subgroups())))
                .toList();
    }

    private static InstanceGroups filed() {
        return InstanceGroups.empty().saveSub(SERVERS).assign("beta", "Mine", "s1", "Mine").state();
    }

    @Test
    void listsGroupsByNameWithTheUngroupedLast() {
        var views = filed().arrange(Map.of("alpha", "Mine", "beta", "Mine", "delta", "apart"),
                List.of("alpha", "beta", "gamma", "delta"));

        assertEquals(List.of("apart[delta]", "Mine[alpha][Servers[beta]]", "[gamma]"), summary(views));
    }

    @Test
    void anInstanceMovedAwayInPrismLeavesItsSubgroup() {
        var views = filed().arrange(Map.of("beta", "Other"), List.of("beta"));

        assertEquals(List.of("Mine[][Servers[]]", "Other[beta]"), summary(views));
    }

    @Test
    void aMoveIsWrittenAgainUntilPrismHasItAndThenForgotten() {
        var moved = InstanceGroups.empty().assign("alpha", "Mine", "", "Old");
        assertEquals(Map.of("alpha", "Mine"), moved.write());

        var overwritten = moved.state().reconcile(Map.of("alpha", "Old"));
        assertEquals(Map.of("alpha", "Mine"), overwritten.write());
        assertEquals(moved.state(), overwritten.state());

        var kept = moved.state().reconcile(Map.of("alpha", "Mine"));
        assertEquals(Map.of(), kept.write());
        assertTrue(kept.state().moves().isEmpty());

        var elsewhere = moved.state().reconcile(Map.of("alpha", "Third"));
        assertEquals(Map.of(), elsewhere.write());
        assertTrue(elsewhere.state().moves().isEmpty());
    }

    @Test
    void aMoveMadeInThisRunIsNotForgottenForBeingInTheFile() {
        var moved = InstanceGroups.empty().assign("alpha", "Mine", "", "Old").state();

        assertEquals(moved, moved.reconcile(Map.of("alpha", "Mine"), Set.of("alpha")).state());
        assertTrue(moved.reconcile(Map.of("alpha", "Third"), Set.of("alpha")).state().moves().isEmpty());
    }

    @Test
    void movingTwiceStillRemembersWherePrismHadIt() {
        var twice = InstanceGroups.empty().assign("alpha", "First", "", "Old").state()
                .assign("alpha", "Second", "", "First").state();

        assertEquals(Map.of("alpha", "Second"), twice.reconcile(Map.of("alpha", "Old")).write());
    }

    @Test
    void renamingCarriesStyleSubgroupsAndInstances() {
        var prism = Map.of("alpha", "Mine", "beta", "Mine");

        var renamed = filed().saveGroup("Mine", "Ours", "#00ff00", "line.house", prism);

        assertEquals(Map.of("alpha", "Ours", "beta", "Ours"), renamed.write());
        var views = renamed.state().arrange(Map.of("alpha", "Ours", "beta", "Ours"), List.of("alpha", "beta"));
        assertEquals(List.of("Ours[alpha][Servers[beta]]"), summary(views));
        assertEquals("#00ff00", views.getFirst().color());
        assertEquals("line.house", views.getFirst().icon());
    }

    @Test
    void deletingAGroupUngroupsItsInstances() {
        var deleted = filed().deleteGroup("Mine", Map.of("alpha", "Mine", "beta", "Mine", "gamma", "Other"));

        assertEquals(Map.of("alpha", "", "beta", ""), deleted.write());
        assertTrue(deleted.state().subgroups().isEmpty() && deleted.state().member().isEmpty());
    }

    @Test
    void aCreatedGroupIsListedWhileEmptyAndASubgroupCanGo() {
        var made = InstanceGroups.empty().saveGroup("", "New", "", "", Map.of()).state().saveSub(
                new Sub("s2", "New", "Inner", "", ""));

        assertEquals(List.of("New[][Inner[]]"), summary(made.arrange(Map.of(), List.of())));
        assertEquals(List.of("New[]"), summary(made.deleteSub("s2").arrange(Map.of(), List.of())));
    }

    @Test
    void isKeptInAFile() {
        var store = new JsonStore<>(dir.resolve("instance-groups.json"), InstanceGroups.class, InstanceGroups::empty);
        var saved = filed().saveGroup("Mine", "Mine", "#00ff00", "", Map.of()).state();

        store.update(old -> saved);

        assertEquals(saved, store.load().value());
    }
}
