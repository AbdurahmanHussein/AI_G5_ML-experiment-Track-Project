package mltrack.storage;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import mltrack.core.ExperimentTracker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SelectedDeletionTest {
    @TempDir Path scratch;

    private ExperimentTracker seed(SqliteArchive archive) throws Exception {
        var tracker = new ExperimentTracker();
        var plan = archive.prepareExamples(true, true);
        archive.applyImport(plan, archive.previewImport(plan, tracker), false, tracker);
        return tracker;
    }

    @Test void exactSelectionRemovedAndEntireBackupRestorable() throws Exception {
        var archive = new SqliteArchive(scratch.resolve("selected.sqlite"));
        var tracker = seed(archive);
        var original = scratch.resolve("original.csv");
        archive.exportCsv(original);
        var chosen = List.of(tracker.findById(1001), tracker.findById(1016), tracker.findById(1030));
        var backup = archive.deleteSelected(chosen, tracker);
        assertNull(tracker.findById(1001));
        assertNull(tracker.findById(1016));
        assertNull(tracker.findById(1030));
        assertEquals(27, tracker.getAll().size());
        assertNotNull(tracker.findById(1002));
        assertArrayEquals(Files.readAllBytes(original), Files.readAllBytes(backup));
        archive.load(tracker);
        assertEquals(27, tracker.getAll().size());
        var restored = new ExperimentTracker();
        new SqliteArchive(scratch.resolve("restored.sqlite")).importCsv(backup, restored);
        assertEquals(30, restored.getAll().size());
    }

    @Test void emptyDuplicateAndStaleSelectionsFailClosed() throws Exception {
        var archive = new SqliteArchive(scratch.resolve("selected.sqlite"));
        var tracker = seed(archive);
        var old = tracker.findById(1001);
        assertThrows(SQLException.class, () -> archive.deleteSelected(List.of(), tracker));
        assertThrows(SQLException.class, () -> archive.deleteSelected(List.of(old, old), tracker));
        var other = new ExperimentTracker();
        archive.load(other);
        other.findById(1001).setName("Changed in another process");
        archive.update(other.findById(1001));
        assertThrows(SQLException.class, () -> archive.deleteSelected(List.of(old,tracker.findById(1016)), tracker));
        archive.load(tracker);
        assertEquals(30, tracker.getAll().size());
        assertEquals("Changed in another process", tracker.findById(1001).getName());
        assertFalse(Files.exists(scratch.resolve("backups")));
    }

    @Test void failedBackupLeavesEveryRecordUntouched() throws Exception {
        var archive = new SqliteArchive(scratch.resolve("selected.sqlite"));
        var tracker = seed(archive);
        Files.createFile(scratch.resolve("backups"));
        assertThrows(SQLException.class, () -> archive.deleteSelected(List.of(tracker.findById(1001),tracker.findById(1016)),tracker));
        archive.load(tracker);
        assertEquals(30, tracker.getAll().size());
    }

    @Test void simulatedMidDeleteFailureRollsBackEarlierDelete() throws Exception {
        var db = scratch.resolve("selected.sqlite");
        var archive = new SqliteArchive(db);
        var tracker = seed(archive);
        try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + db.toUri());
             var statement = connection.createStatement()) {
            statement.execute("CREATE TRIGGER fail_delete BEFORE DELETE ON experiments "
                    + "WHEN OLD.id=1016 BEGIN SELECT RAISE(ABORT,'simulated failure'); END");
        }
        assertThrows(SQLException.class, () -> archive.deleteSelected(List.of(tracker.findById(1001),tracker.findById(1016)),tracker));
        archive.load(tracker);
        assertEquals(30, tracker.getAll().size());
        assertNotNull(tracker.findById(1001));
        assertNotNull(tracker.findById(1016));
        try(var files=Files.list(scratch.resolve("backups"))) { assertEquals(1,files.count()); }
    }
}