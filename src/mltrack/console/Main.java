package mltrack.console;

import mltrack.core.ExperimentTracker;
import mltrack.model.*;
import mltrack.storage.SqliteArchive;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;

public class Main {
    private static final Scanner scanner = new Scanner(System.in);
    private static final ExperimentTracker tracker = new ExperimentTracker();
    private static SqliteArchive archive;

    public static void main(String[] args) {
        try {
            Path dataFile = (args.length == 0 ? SqliteArchive.defaultPath() : Path.of(args[0])).toAbsolutePath();
            System.out.println("SQLite archive: " + dataFile);
            archive = new SqliteArchive(dataFile);
            archive.load(tracker);
            runMenu();
        } catch (java.util.NoSuchElementException endOfInput) {
            System.out.println("\nTerminal input ended. Any unfinished entry was discarded.");
        } catch (IOException | SQLException error) {
            System.err.println("Storage error: " + error.getMessage());
            System.err.println("MLTrack closed. Check the data file before trying again.");
        }
    }

    private static void runMenu() throws SQLException {
        int choice;
        do {
            printMenu();
            choice = readInt("Choose an option: ");
            switch (choice) {
                case 1:
                    addExperiment();
                    break;
                case 2:
                    tracker.displayAll();
                    break;
                case 3:
                    searchExperiments();
                    break;
                case 4:
                    updateExperiment();
                    break;
                case 5:
                    deleteExperiment();
                    break;
                case 6:
                    compareTrials();
                    break;
                case 7:
                    importCsv();
                    break;
                case 8:
                    exportArchive();
                    break;
                case 0:
                    System.out.println("Goodbye!");
                    break;
                default:
                    System.out.println("Invalid option. Choose a number from 0 to 8.");
            }
        } while (choice != 0);
    }

    private static void printMenu() {
        System.out.println("\n=== ML Experiment Tracker ===");
        System.out.println("1. Add experiment");
        System.out.println("2. View all experiments");
        System.out.println("3. Search experiments");
        System.out.println("4. Update experiment");
        System.out.println("5. Delete experiment");
        System.out.println("6. Compare trials");
        System.out.println("7. Import CSV");
        System.out.println("8. Export archive");
        System.out.println("0. Exit");
    }

    private static void importCsv() {
        Path source = Path.of(readText("MLTrack CSV path: "));
        try {
            int count = archive.importCsv(source, tracker);
            System.out.println("Imported " + count + " experiments.");
        } catch (IOException | SQLException error) {
            System.out.println("Import failed: " + error.getMessage());
        }
    }

    private static void exportArchive() {
        Path destination = Path.of(readText("Path for the new archive CSV: "));
        try {
            archive.exportCsv(destination);
            System.out.println("Archive exported to " + destination.toAbsolutePath());
        } catch (IOException | SQLException error) {
            System.out.println("Export failed: " + error.getMessage());
        }
    }

    private static Model readModel() {
        System.out.println("Model type: 1. Decision Tree   2. Neural Network");
        int type;
        do {
            type = readInt("Choose 1 or 2: ");
        } while (type != 1 && type != 2);

        String modelName = readText("Model name: ");
        if (type == 1) {
            int depth = readModelSize("Max depth");
            return new DecisionTree(modelName, depth);
        } else {
            int layers = readModelSize("Number of layers");
            return new NeuralNetwork(modelName, layers);
        }
    }

    private static void addExperiment() throws SQLException {
        int id = readInt("Experiment id (number): ");
        if (tracker.findById(id) != null) {
            System.out.println("An experiment with this id already exists.");
            return;
        }

        String name = readText("Experiment name: ");
        Model model = readModel();
        String date = readDate(LocalDate.now().toString());

        Experiment experiment = new Experiment(id, name, model, date);
        experiment.setDataset(readDataset("Dataset ID (Enter to skip): ", null));

        System.out.println("Add model settings such as learning_rate or batch_size.");
        while (true) {
            System.out.print("  Parameter name (Enter or 'done' to continue to results): ");
            String parameterName = scanner.nextLine().trim();
            if (parameterName.isEmpty() || parameterName.equalsIgnoreCase("done")) {
                break;
            }
            double parameterValue = readDouble("  Value: ");
            experiment.addParameter(new Parameter(parameterName, parameterValue));
            if (!chooseAnother("Type 1 to add another parameter, or press Enter to move to results: ")) break;
        }

        System.out.println("Add measured results such as accuracy or precision.");
        while (true) {
            System.out.print("  Metric name (Enter or 'done' to save the experiment): ");
            String metric = scanner.nextLine().trim();
            if (metric.isEmpty() || metric.equalsIgnoreCase("done")) {
                break;
            }
            double value = readDouble("  Value: ");
            experiment.addResult(new EvaluationResult(metric, value));
            if (!chooseAnother("Type 1 to add another metric, or press Enter to save the experiment: ")) break;
        }

        tracker.addExperiment(experiment);
        archive.insert(experiment);
        System.out.println("Experiment added.");
    }

    private static void searchExperiments() {
        String keyword = readText("Search by experiment or model name: ");
        ArrayList<Experiment> found = tracker.search(keyword);
        if (found.isEmpty()) {
            System.out.println("No experiments found.");
            return;
        }

        for (Experiment e : found) {
            System.out.println(e);
            System.out.println();
        }
    }

    private static void compareTrials() {
        System.out.print("Dataset ID (Enter for all; scores may span different datasets): ");
        String datasetId = scanner.nextLine().trim();
        String metric = readText("Metric name: ");
        int direction;
        do {
            direction = readInt("Order (1: higher is better, 2: lower is better): ");
        } while (direction != 1 && direction != 2);

        boolean higherIsBetter = direction == 1;
        Double cutoff = readScoreCutoff(higherIsBetter ? "Minimum score" : "Maximum score");
        List<ExperimentTracker.ScoredRun> ranked = tracker.compareTrials(datasetId, metric, cutoff, higherIsBetter);
        if (ranked.isEmpty()) {
            System.out.println("No experiments matched with a valid " + metric + " score.");
            return;
        }
        for (ExperimentTracker.ScoredRun run : ranked) {
            Experiment experiment = run.experiment();
            Dataset dataset = experiment.getDataset();
            String label = dataset == null ? "no dataset" : dataset.getId();
            System.out.printf("#%d %s [%s] - %s: %s%n", experiment.getId(),
                    experiment.getName(), label, metric, run.score());
        }
        for (List<Integer> ids : tracker.repeatedConfigurations(ranked)) {
            System.out.println("Repeated configuration among ranked runs: " + ids);
        }
    }

    private static Double readScoreCutoff(String label) {
        while (true) {
            System.out.print(label + " (Enter for no cutoff): ");
            String input = scanner.nextLine().trim();
            if (input.isEmpty()) return null;
            try {
                double cutoff = Double.parseDouble(input);
                if (Double.isFinite(cutoff)) return cutoff;
            } catch (NumberFormatException ignored) {
                // The same message also covers non-finite numbers.
            }
            System.out.println("Please enter a finite number.");
        }
    }

    private static void updateExperiment() throws SQLException {
        int id = readInt("Id of the experiment to update: ");
        Experiment current = tracker.findById(id);
        if (current == null) {
            System.out.println("Experiment not found.");
            return;
        }

        while (editOneField(current)) {
            archive.update(current);
            System.out.println("Change saved for experiment #" + id + ".");
            if (!chooseAnother("Press Enter to finish, or type 1 to edit another field: ")) return;
        }
    }

    private static boolean chooseAnother(String prompt) {
        while (true) {
            System.out.print(prompt);
            String choice = scanner.nextLine().trim();
            if (choice.isEmpty() || choice.equalsIgnoreCase("done")) return false;
            if (choice.equals("1")) return true;
            System.out.println("Please choose Enter or 1.");
        }
    }

    private static boolean editOneField(Experiment current) {
        System.out.println("What do you want to edit? 1. Name  2. Model  3. Date  4. Parameters  5. Results  6. Dataset  0. Finish");
        switch (readInt("Choose a field: ")) {
            case 1 -> current.setName(readWithDefault("Experiment name", current.getName()));
            case 2 -> current.setModel(readModel());
            case 3 -> current.setDate(readDate(current.getDate()));
            case 4 -> {
                int index = selectEntry(current.getParameters(), "parameter");
                if (index < 0) return false;
                if (index == current.getParameters().size()) {
                    current.addParameter(new Parameter(readText("Parameter name: "), readDouble("Value: ")));
                } else {
                    current.getParameters().get(index).setValue(readDouble("New parameter value: "));
                }
            }
            case 5 -> {
                int index = selectEntry(current.getResults(), "metric");
                if (index < 0) return false;
                if (index == current.getResults().size()) {
                    current.addResult(new EvaluationResult(readText("Metric name: "), readDouble("Value: ")));
                } else {
                    current.getResults().get(index).setValue(readDouble("New result value: "));
                }
            }
            case 6 -> tracker.assignDataset(current.getId(),
                    readDataset("Dataset ID (Enter to keep current): ", current.getDataset()));
            case 0 -> { return false; }
            default -> {
                System.out.println("Unknown field. No change made to this field.");
                return false;
            }
        }
        return true;
    }

    private static int selectEntry(java.util.List<?> entries, String label) {
        for (int i = 0; i < entries.size(); i++) {
            System.out.println((i + 1) + ". " + entries.get(i));
        }
        int addChoice = entries.size() + 1;
        System.out.println(addChoice + ". Add a new " + label);
        while (true) {
            int choice = readInt("Choose an entry (0 to cancel): ");
            if (choice >= 0 && choice <= addChoice) return choice - 1;
            System.out.println("Choose one of the listed numbers.");
        }
    }

    private static Dataset readDataset(String prompt, Dataset current) {
        System.out.print(prompt);
        String id = scanner.nextLine().trim();
        if (id.isEmpty()) return current;
        Dataset existing = tracker.findDataset(id);
        if (existing == null) return new Dataset(id, readText("Dataset name: "));
        System.out.println("Using dataset: " + existing.getName());
        return existing;
    }

    private static void deleteExperiment() throws SQLException {
        int id = readInt("Id of the experiment to delete: ");
        Experiment experiment = tracker.findById(id);
        if (experiment == null) {
            System.out.println("Experiment not found.");
            return;
        }
        String answer = readWithDefault("Delete experiment #" + id + " (" + experiment.getName()
                + ")? Type yes to confirm", "no");
        if (!answer.equalsIgnoreCase("yes")) {
            System.out.println("Deletion cancelled.");
            return;
        }
        archive.delete(id);
        tracker.removeExperiment(id);
        System.out.println("Experiment deleted.");
    }

    private static String readWithDefault(String label, String defaultValue) {
        System.out.print(label + " [Enter for " + defaultValue + "]: ");
        String input = scanner.nextLine().trim();
        return input.isEmpty() ? defaultValue : input;
    }

    private static String readText(String prompt) {
        while (true) {
            System.out.print(prompt);
            String input = scanner.nextLine().trim();
            if (!input.isEmpty()) {
                return input;
            }
            System.out.println("Input cannot be empty. Try again.");
        }
    }

    private static int readInt(String prompt) {
        while (true) {
            System.out.print(prompt);
            try {
                return Integer.parseInt(scanner.nextLine().trim());
            } catch (NumberFormatException ex) {
                System.out.println("Please enter a whole number.");
            }
        }
    }

    private static double readDouble(String prompt) {
        while (true) {
            System.out.print(prompt);
            try {
                return ExperimentValidation.finiteNumber(scanner.nextLine().trim());
            } catch (IllegalArgumentException error) {
                System.out.println(error.getMessage());
            }
        }
    }

    private static int readModelSize(String label) {
        while (true) {
            int value = readInt(label + ": ");
            try {
                return ExperimentValidation.positiveSize(value, label);
            } catch (IllegalArgumentException error) {
                System.out.println(error.getMessage());
            }
        }
    }

    private static String readDate(String defaultDate) {
        while (true) {
            String value = readWithDefault("Date (YYYY-MM-DD)", defaultDate);
            try {
                return ExperimentValidation.date(value);
            } catch (IllegalArgumentException error) {
                System.out.println(error.getMessage());
            }
        }
    }
}
