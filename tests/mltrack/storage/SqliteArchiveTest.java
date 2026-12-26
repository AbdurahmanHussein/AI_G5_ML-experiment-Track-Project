package mltrack.storage;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import mltrack.core.ExperimentTracker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SqliteArchiveTest {
    private static final String LEGACY_HEADER =
            "Experiment ID,Experiment name,Model type,Model name,Max depth,Layers,Date,Parameters,Results\n";
    private static final String FIRST =
            "101,First,Decision Tree,Tree,3,,2026-11-24,seed=42,accuracy=0.85;accuracy=0.97\n";
    private static final String SECOND =
            "102,Second,Neural Network,Net,,2,2026-11-24,learning_rate=0.01,accuracy=0.91\n";

    @TempDir Path scratch;

    @Test
    void legacyAndCurrentCsvSurviveBackupRestoreWithScoresInOrder() throws Exception {
        Path database = scratch.resolve("original.sqlite");
        SqliteArchive archive = new SqliteArchive(database);
        ExperimentTracker tracker = new ExperimentTracker();
        Path legacy = csv("legacy.csv", LEGACY_HEADER + FIRST + SECOND);
        assertEquals(2, archive.importCsv(legacy, tracker));
        assertNull(tracker.findById(101).getDataset());
        assertEquals(7, archive.importCsv(Path.of("examples", "comparison-runs.csv"), tracker));
        Path backup = scratch.resolve("archive.csv");
        archive.exportCsv(backup);

        ExperimentTracker restored = new ExperimentTracker();
        Path restoredDb = scratch.resolve("restored.sqlite");
        assertEquals(9, new SqliteArchive(restoredDb).importCsv(backup, restored));
        new SqliteArchive(restoredDb).load(restored);
        Path restoredBackup = scratch.resolve("restored.csv");
        new SqliteArchive(restoredDb).exportCsv(restoredBackup);

        assertArrayEquals(Files.readAllBytes(backup), Files.readAllBytes(restoredBackup));
        assertEquals(LEGACY_HEADER + FIRST + SECOND, Files.readString(legacy));
        assertEquals(List.of(0.85, 0.97), restored.findById(101).getResults().stream()
                .map(result -> result.getValue()).toList());
        assertEquals(101, restored.compareTrials("", "accuracy", null, true).get(1).experiment().getId());
        assertEquals(List.of(302, 303), restored.compareTrials("IRIS", "loss", 0.22, false).stream()
                .map(run -> run.experiment().getId()).toList());
    }

    @Test
    void duplicateAgainstExistingArchiveRollsBackEarlierRows() throws Exception {
        Path database = scratch.resolve("original.sqlite");
        SqliteArchive archive = new SqliteArchive(database);
        ExperimentTracker tracker = new ExperimentTracker();
        archive.importCsv(csv("seed.csv", LEGACY_HEADER + SECOND), tracker);
        Path conflicting = csv("duplicate.csv", LEGACY_HEADER + FIRST + SECOND);

        SQLException error = assertThrows(SQLException.class, () -> archive.importCsv(conflicting, tracker));
        assertTrue(error.getMessage().contains("CSV row 3"));
        assertTrue(error.getMessage().contains("Duplicate experiment ID: 102"));
        assertNull(tracker.findById(101));
        ExperimentTracker reopened = new ExperimentTracker();
        new SqliteArchive(database).load(reopened);
        assertNull(reopened.findById(101));
        assertEquals("Second", reopened.findById(102).getName());
    }

    @Test
    void importsAnExistingSqliteArchiveWithoutWritingToIt() throws Exception {
        Path source = scratch.resolve("old archive #1.sqlite");
        SqliteArchive original = new SqliteArchive(source);
        original.importCsv(Path.of("examples", "model-examples.csv"), new ExperimentTracker());
        byte[] originalBytes = Files.readAllBytes(source);
        Path destination = scratch.resolve("new.sqlite");
        SqliteArchive installed = new SqliteArchive(destination);
        ExperimentTracker tracker = new ExperimentTracker();
        installed.importCsv(csv("existing.csv", LEGACY_HEADER + FIRST), tracker);
        assertEquals(2, installed.importArchive(source, tracker));

        ExperimentTracker reopened = new ExperimentTracker();
        new SqliteArchive(destination).load(reopened);
        assertEquals(List.of(101, 401, 402), reopened.getAll().stream().map(run -> run.getId()).sorted().toList());
        assertEquals("IRIS", reopened.findById(402).getDataset().getId());
        assertEquals(0.95, reopened.findById(402).getResults().getFirst().getValue());
        assertArrayEquals(originalBytes, Files.readAllBytes(source));
        assertThrows(IOException.class, () -> installed.importArchive(destination, tracker));
    }

    @Test
    void sqliteImportRollsBackOnDuplicateAndRejectsUnrelatedDatabases() throws Exception {
        Path source = scratch.resolve("old.sqlite");
        SqliteArchive original = new SqliteArchive(source);
        original.importCsv(csv("old.csv", LEGACY_HEADER + FIRST + SECOND), new ExperimentTracker());
        Path destination = scratch.resolve("new.sqlite");
        SqliteArchive installed = new SqliteArchive(destination);
        ExperimentTracker tracker = new ExperimentTracker();
        installed.importCsv(csv("existing.csv", LEGACY_HEADER + SECOND), tracker);

        SQLException error = assertThrows(SQLException.class, () -> installed.importArchive(source, tracker));
        assertTrue(error.getMessage().contains("Duplicate experiment ID: 102"));
        assertNull(tracker.findById(101));
        installed.load(tracker);
        assertNull(tracker.findById(101));
        assertEquals("Second", tracker.findById(102).getName());
        Path unrelated = Files.createFile(scratch.resolve("unrelated.sqlite"));
        assertThrows(SQLException.class, () -> installed.importArchive(unrelated, tracker));
        assertEquals(0L, Files.size(unrelated));
    }

    @Test
    void csvLoadKeepsExistingTrackerIntactOnDuplicate() throws Exception {
        ExperimentTracker tracker = new ExperimentTracker();
        new ExperimentCsv(csv("seed.csv", LEGACY_HEADER + SECOND)).load(tracker);
        ExperimentCsv conflicting = new ExperimentCsv(csv("duplicate.csv", LEGACY_HEADER + FIRST + SECOND));
        IOException error = assertThrows(IOException.class, () -> conflicting.load(tracker));
        assertTrue(error.getMessage().contains("row 3"));
        assertNull(tracker.findById(101));
        assertEquals("Second", tracker.findById(102).getName());
    }

    @Test
    void rejectsNonFiniteValuesNonPositiveSizesAndInvalidDates() throws Exception {
        SqliteArchive archive = new SqliteArchive(scratch.resolve("validation.sqlite"));
        ExperimentTracker tracker = new ExperimentTracker();
        List<String> invalidRows = List.of(
                SECOND.replace("0.91", "NaN"),
                SECOND.replace("0.01", "Infinity"),
                SECOND.replace(",,2,", ",,0,"),
                "102,Bad,Decision Tree,Tree,-3,,2026-11-24,,accuracy=0.9\n",
                SECOND.replace("2026-11-24", "2026-02-30"));
        for (int i = 0; i < invalidRows.size(); i++) {
            Path file = csv("invalid-" + i + ".csv", LEGACY_HEADER + FIRST + invalidRows.get(i));
            IOException error = assertThrows(IOException.class, () -> archive.importCsv(file, tracker));
            assertTrue(error.getMessage().contains("row 3"));
        }
        assertTrue(tracker.getAll().isEmpty());
        archive.load(tracker);
        assertTrue(tracker.getAll().isEmpty());
    }

    private Path csv(String name, String content) throws IOException {
        return Files.writeString(scratch.resolve(name), content);
    }
}
