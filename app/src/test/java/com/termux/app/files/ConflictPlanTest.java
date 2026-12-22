package com.termux.app.files;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ConflictPlanTest {
    private static final List<String> EXISTING = Arrays.asList("a.txt", "a (1).txt", "dir.v2");

    @Test public void countsConflicts() {
        assertEquals(2, ConflictPlan.conflicts(Arrays.asList("/x/a.txt", "/x/dir.v2", "/x/new"), EXISTING));
    }

    @Test public void keepBothNumbersPastTakenNames() {
        List<ConflictPlan.Item> plan = ConflictPlan.resolve(Arrays.asList("/x/a.txt", "/x/dir.v2", "/x/b"),
            new HashSet<>(Collections.singletonList("/x/dir.v2")), EXISTING, "/t", false, ConflictPlan.Choice.KEEP_BOTH);
        assertEquals("a (2).txt", plan.get(0).name);
        assertEquals("dir.v2 (1)", plan.get(1).name);
        assertEquals("b", plan.get(2).name);
        assertFalse(plan.get(0).replace);
    }

    @Test public void duplicateNamesInBatchDoNotCollide() {
        List<ConflictPlan.Item> plan = ConflictPlan.resolve(Arrays.asList("/x/b", "/y/b"),
            Collections.emptySet(), Collections.emptyList(), "/t", false, ConflictPlan.Choice.KEEP_BOTH);
        assertEquals("b", plan.get(0).name);
        assertEquals("b (1)", plan.get(1).name);
    }

    @Test public void overwriteAndSkip() {
        List<String> src = Arrays.asList("/x/a.txt", "/x/b");
        List<ConflictPlan.Item> over = ConflictPlan.resolve(src, Collections.emptySet(), EXISTING, "/t", false,
            ConflictPlan.Choice.OVERWRITE);
        assertTrue(over.get(0).replace);
        assertEquals("a.txt", over.get(0).name);
        assertFalse(over.get(1).replace);
        List<ConflictPlan.Item> skip = ConflictPlan.resolve(src, Collections.emptySet(), EXISTING, "/t", false,
            ConflictPlan.Choice.SKIP);
        assertEquals(1, skip.size());
        assertEquals("/x/b", skip.get(0).source);
    }

    @Test public void neverOverwritesItself() {
        List<ConflictPlan.Item> copy = ConflictPlan.resolve(Collections.singletonList("/t/a.txt"),
            Collections.emptySet(), EXISTING, "/t/", false, ConflictPlan.Choice.OVERWRITE);
        assertEquals("a (2).txt", copy.get(0).name);
        assertFalse(copy.get(0).replace);
        assertEquals(0, ConflictPlan.resolve(Collections.singletonList("/t/a.txt"), Collections.emptySet(),
            EXISTING, "/t", true, ConflictPlan.Choice.OVERWRITE).size());
    }

    @Test public void renameUsesTypedNamesAndFallsBackToKeepBoth() {
        java.util.Map<String, String> typed = new java.util.HashMap<>();
        typed.put("/x/a.txt", "mine.txt");
        List<ConflictPlan.Item> plan = ConflictPlan.resolve(Arrays.asList("/x/a.txt", "/x/dir.v2", "/x/b"),
            Collections.emptySet(), EXISTING, "/t", false, ConflictPlan.Choice.RENAME, typed);
        assertEquals("mine.txt", plan.get(0).name);
        assertEquals("dir (1).v2", plan.get(1).name);
        assertEquals("b", plan.get(2).name);
        assertEquals(3, plan.size());
    }

    @Test public void renameListsConflictsAndSuggestsNumberedName() {
        List<String> sources = Arrays.asList("/x/a.txt", "/x/b", "/x/dir.v2");
        assertEquals(Arrays.asList("/x/a.txt", "/x/dir.v2"), ConflictPlan.conflicting(sources, EXISTING));
        java.util.Set<String> taken = ConflictPlan.takenNames(sources, EXISTING);
        assertTrue(taken.contains("b"));
        assertEquals("a (2).txt", ConflictPlan.suggest("/x/a.txt", false, taken));
    }

    @Test public void checksTypedName() {
        java.util.Set<String> taken = new HashSet<>(EXISTING);
        assertEquals(ConflictPlan.NameCheck.EMPTY, ConflictPlan.check("  ", taken));
        assertEquals(ConflictPlan.NameCheck.INVALID, ConflictPlan.check("a/b", taken));
        assertEquals(ConflictPlan.NameCheck.EXISTS, ConflictPlan.check("a.txt", taken));
        assertEquals(ConflictPlan.NameCheck.OK, ConflictPlan.check("z.txt", taken));
    }
}
