package mltrack.storage;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import mltrack.core.ExperimentTracker;
import mltrack.model.DecisionTree;
import mltrack.model.NeuralNetwork;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SafeImportTest {
    private static final String HEADER =
            "Experiment ID,Experiment name,Model type,Model name,Max depth,Layers,Date,Parameters,Results\n";
    private static final String FIRST =
            "101,First,Decision Tree,Tree,3,,2026-11-24,seed=42,accuracy=0.85\n";
    private static final String SECOND =
            "102,Second,Neural Network,Net,,2,2026-11-24,learning_rate=0.01,accuracy=0.91\n";
    @TempDir Path scratch;

    @Test void examplesImportByTypeAndSkipOnlyUnchangedExamples() throws Exception {
        var archive = new SqliteArchive(scratch.resolve("test.sqlite"));
        var tracker = new ExperimentTracker();
        var trees = archive.prepareExamples(true, false);
        assertEquals(15, archive.previewImport(trees, tracker).incoming());
        assertEquals(15, archive.applyImport(trees, archive.previewImport(trees, tracker), false, tracker).imported());
        assertTrue(tracker.getAll().stream().allMatch(e -> e.getModel() instanceof DecisionTree));
        var all = archive.prepareExamples(true, true);
        var preview = archive.previewImport(all, tracker);
        assertEquals(30, preview.incoming());
        assertEquals(15, preview.alreadyPresent());
        var result = archive.applyImport(all, preview, false, tracker);
        assertEquals(15, result.skipped());
        assertEquals(15, result.imported());
        assertEquals(30, tracker.getAll().size());
        assertEquals(15, tracker.getAll().stream().filter(e -> e.getModel() instanceof NeuralNetwork).count());
        var duplicate = archive.applyImport(all, archive.previewImport(all, tracker), false, tracker);
        assertEquals(0, duplicate.imported());
        assertEquals(30, duplicate.skipped());
        archive.load(tracker);
        assertEquals(30, tracker.getAll().size());
        assertEquals(16, tracker.compareTrials("IRIS", "loss", null, false).size());
        assertEquals(14, tracker.compareTrials("WINE", "accuracy", null, true).size());
    }

    @Test void replaceBacksUpEntireArchiveAndRestoresIdenticalRows() throws Exception {
        var archive = new SqliteArchive(scratch.resolve("test.sqlite"));
        var tracker = new ExperimentTracker();
        var source = csv("seed.csv", FIRST + SECOND);
        archive.importCsv(source, tracker);
        var original = scratch.resolve("original.csv");
        archive.exportCsv(original);
        var networks = archive.prepareExamples(false, true);
        var preview = archive.previewImport(networks, tracker);
        assertEquals(2, preview.existing());
        assertEquals(15, preview.incoming());
        assertEquals(2, tracker.getAll().size()); // Preview is non-mutating.
        var result = archive.applyImport(networks, preview, true, tracker);
        assertEquals(15, result.imported());
        assertEquals(15, tracker.getAll().size());
        assertTrue(Files.isRegularFile(result.backup()));
        assertArrayEquals(Files.readAllBytes(original), Files.readAllBytes(result.backup()));
        var reopened = new ExperimentTracker();
        archive.load(reopened);
        assertTrue(reopened.getAll().stream().allMatch(e -> e.getModel() instanceof NeuralNetwork));
        var restoration = archive.prepareImport(result.backup());
        archive.applyImport(restoration, archive.previewImport(restoration, reopened), true, reopened);
        assertEquals(2, reopened.getAll().size());
        var fresh = new SqliteArchive(scratch.resolve("test.sqlite"));
        var roundtrip = scratch.resolve("restored.csv");
        fresh.exportCsv(roundtrip);
        assertArrayEquals(Files.readAllBytes(original), Files.readAllBytes(roundtrip));
    }

    @Test void failedBackupKeepsOldData() throws Exception {
        var archive = new SqliteArchive(scratch.resolve("test.sqlite"));
        var tracker = new ExperimentTracker();
        archive.importCsv(csv("seed.csv", FIRST + SECOND), tracker);
        Files.createFile(scratch.resolve("backups")); // Blocking file, not a writable directory.
        var plan = archive.prepareExamples(true, true);
        assertThrows(SQLException.class, () -> archive.applyImport(plan, archive.previewImport(plan, tracker), true, tracker));
        archive.load(tracker);
        assertEquals(2, tracker.getAll().size());
        assertNotNull(tracker.findById(101));
    }

    @Test void replacementRollsBackDeletesAndEarlierInsertsWhenAWriteFails() throws Exception {
        var db = scratch.resolve("test.sqlite");
        var archive = new SqliteArchive(db);
        var tracker = new ExperimentTracker();
        archive.importCsv(csv("seed.csv", FIRST + SECOND), tracker);
        try (var conn = java.sql.DriverManager.getConnection("jdbc:sqlite:" + db.toUri());
             var stmt = conn.createStatement()) {
            stmt.execute("CREATE TRIGGER force_test_failure BEFORE INSERT ON experiments "
                    + "WHEN NEW.id = 1002 BEGIN SELECT RAISE(ABORT,'simulated failure'); END");
        }
        var plan = archive.prepareExamples(true, false);
        assertThrows(SQLException.class, () -> archive.applyImport(plan, archive.previewImport(plan, tracker), true, tracker));
        archive.load(tracker);
        assertEquals(2, tracker.getAll().size());
        assertNotNull(tracker.findById(101));
        assertNotNull(tracker.findById(102));
        assertNull(tracker.findById(1001));
        try (var files = Files.list(scratch.resolve("backups"))) {
            assertEquals(1, files.count());
        }
    }

    @Test void malformedEmptyConflictAndStalePreviewDoNotModifyArchive() throws Exception {
        var archive = new SqliteArchive(scratch.resolve("test.sqlite"));
        var tracker = new ExperimentTracker();
        archive.importCsv(csv("seed.csv", FIRST), tracker);
        assertThrows(IOException.class, () -> archive.prepareImport(csv("bad.csv", SECOND.replace("0.91", "NaN"))));
        assertThrows(IOException.class, () -> archive.prepareImport(csv("empty.csv", "")));
        var conflicting = archive.prepareImport(csv("duplicate.csv", FIRST + SECOND));
        assertEquals(1, archive.previewImport(conflicting, tracker).idConflicts());
        assertThrows(SQLException.class, () -> archive.applyImport(conflicting,
                archive.previewImport(conflicting, tracker), false, tracker));
        assertEquals(1, tracker.getAll().size());
        var incoming = archive.prepareExamples(true, false);
        var oldPreview = archive.previewImport(incoming, tracker);
        archive.importCsv(csv("concurrent.csv", SECOND), tracker);
        assertThrows(SQLException.class, () -> archive.applyImport(incoming, oldPreview, true, tracker));
        archive.load(tracker);
        assertEquals(2, tracker.getAll().size());
        assertFalse(Files.exists(scratch.resolve("backups")));
    }

    @Test void modifiedExampleIdCannotSilentlyOverwrite() throws Exception {
        var archive = new SqliteArchive(scratch.resolve("test.sqlite"));
        var tracker = new ExperimentTracker();
        var plan = archive.prepareExamples(true, false);
        archive.applyImport(plan, archive.previewImport(plan, tracker), false, tracker);
        var changed = tracker.findById(1001);
        changed.setName("My own edit");
        archive.update(changed);
        var preview = archive.previewImport(plan, tracker);
        assertEquals(14, preview.alreadyPresent());
        assertEquals(1, preview.idConflicts());
        assertThrows(SQLException.class, () -> archive.applyImport(plan, preview, false, tracker));
        archive.load(tracker);
        assertEquals("My own edit", tracker.findById(1001).getName());
    }

    private Path csv(String name, String records) throws IOException {
        return Files.writeString(scratch.resolve(name), HEADER + records);
    }
}