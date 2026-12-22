package mltrack.console;

import mltrack.core.ExperimentTracker;
import mltrack.storage.ExperimentCsv;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Read-only reporting command: prints how many experiments are saved in a CSV.
 * Run mltrack.console.RunCount with the path to an MLTrack CSV.
 */
public class RunCount {
    public static void main(String[] args) throws IOException {
        if (args.length != 1) {
            System.out.println("Usage: java mltrack.console.RunCount <path-to-experiments.csv>");
            return;
        }

        Path file = Path.of(args[0]);
        if (!Files.isRegularFile(file)) {
            System.out.println("Error: no CSV file found at " + file);
            return;
        }

        ExperimentTracker tracker = new ExperimentTracker();
        new ExperimentCsv(file).load(tracker); // load only; never save
        System.out.println("Saved experiments: " + tracker.getAll().size());
    }
}
