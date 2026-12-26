package mltrack.storage;

import mltrack.core.ExperimentTracker;
import mltrack.model.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Comparator;

public final class SqliteArchive {
    private static final int SCHEMA_VERSION = 1;
    private static final String INSERT_RUN = """
            INSERT INTO experiments (name, model_type, model_name, model_size, run_date, dataset_id, id)
            VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT(id) DO NOTHING
            """;
    private final Path path;

    public static Path defaultPath() throws IOException {
        String localAppData = System.getenv("LOCALAPPDATA");
        Path directory = localAppData == null || localAppData.isBlank()
                ? Path.of(System.getProperty("user.home"), ".mltrack")
                : Path.of(localAppData, "MLTrack");
        return Files.createDirectories(directory).resolve("experiments.sqlite");
    }

    public SqliteArchive(Path path) throws SQLException {
        this.path = path.toAbsolutePath().normalize();
        transaction(connection -> {
            try (var statement = connection.createStatement()) {
                int version;
                try (var result = statement.executeQuery("PRAGMA user_version")) {
                    if (!result.next()) throw new SQLException("Cannot read the archive schema version.");
                    version = result.getInt(1);
                }
                if (version == SCHEMA_VERSION) return;
                if (version != 0) throw new SQLException("Unsupported archive version: " + version);
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS datasets (
                            id TEXT PRIMARY KEY NOT NULL,
                            name TEXT NOT NULL
                        )
                        """);
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS experiments (
                            id INTEGER PRIMARY KEY,
                            name TEXT NOT NULL,
                            model_type TEXT NOT NULL CHECK (model_type IN ('tree', 'network')),
                            model_name TEXT NOT NULL,
                            model_size INTEGER NOT NULL,
                            run_date TEXT NOT NULL,
                            dataset_id TEXT REFERENCES datasets(id)
                        )
                        """);
                statement.execute("""
                        CREATE TABLE IF NOT EXISTS run_values (
                            experiment_id INTEGER NOT NULL REFERENCES experiments(id) ON DELETE CASCADE,
                            kind TEXT NOT NULL CHECK (kind IN ('parameter', 'metric')),
                            position INTEGER NOT NULL,
                            name TEXT NOT NULL,
                            value TEXT NOT NULL,
                            PRIMARY KEY (experiment_id, kind, position)
                        )
                        """);
                statement.execute("CREATE INDEX IF NOT EXISTS experiments_dataset ON experiments(dataset_id)");
                statement.execute("PRAGMA user_version = " + SCHEMA_VERSION);
            }
        });
    }

    private Connection open() throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + path.toAbsolutePath().toUri());
        try (var statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            return connection;
        } catch (SQLException error) {
            try {
                connection.close();
            } catch (SQLException closeError) {
                error.addSuppressed(closeError);
            }
            throw error;
        }
    }

    public void load(ExperimentTracker tracker) throws SQLException {
        ExperimentTracker snapshot = new ExperimentTracker();
        transaction(connection -> load(connection, snapshot));
        tracker.replaceWith(snapshot);
    }

    private static void load(Connection connection, ExperimentTracker tracker) throws SQLException {
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("""
                     SELECT e.*, d.name AS dataset_name FROM experiments e
                     LEFT JOIN datasets d ON e.dataset_id = d.id ORDER BY e.id
                     """)) {
            while (rows.next()) {
                String name = rows.getString("model_name");
                int size = rows.getInt("model_size");
                Model model = switch (rows.getString("model_type")) {
                    case "tree" -> new DecisionTree(name, size);
                    case "network" -> new NeuralNetwork(name, size);
                    default -> throw new SQLException("Unknown model type in the archive.");
                };
                Experiment run = new Experiment(rows.getInt("id"), rows.getString("name"),
                        model, rows.getString("run_date"));
                String datasetId = rows.getString("dataset_id");
                if (datasetId != null) run.setDataset(new Dataset(datasetId, rows.getString("dataset_name")));
                if (!tracker.addExperiment(run)) throw new SQLException("Duplicate experiment ID: " + run.getId());
            }
        }
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT * FROM run_values ORDER BY experiment_id, kind, position")) {
            while (rows.next()) {
                Experiment run = tracker.findById(rows.getInt("experiment_id"));
                if (run == null) throw new SQLException("A saved value refers to a missing experiment.");
                String name = rows.getString("name");
                double value = Double.parseDouble(rows.getString("value"));
                if ("parameter".equals(rows.getString("kind"))) {
                    run.addParameter(new Parameter(name, value));
                } else {
                    run.addResult(new EvaluationResult(name, value));
                }
            }
        }
    }

    public void insert(Experiment run) throws SQLException {
        transaction(connection -> writeRun(connection, run, INSERT_RUN, false));
    }

    public void update(Experiment run) throws SQLException {
        transaction(connection -> writeRun(connection, run, """
                UPDATE experiments SET name=?, model_type=?, model_name=?, model_size=?, run_date=?, dataset_id=?
                WHERE id=?
                """, true));
    }

    private static void writeRun(Connection connection, Experiment run, String sql, boolean replacing)
            throws SQLException {
        Dataset dataset = run.getDataset();
        if (dataset != null) saveDataset(connection, dataset);
        Model model = run.getModel();
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, run.getName());
            if (model instanceof DecisionTree tree) {
                statement.setString(2, "tree");
                statement.setInt(4, tree.getMaxDepth());
            } else if (model instanceof NeuralNetwork network) {
                statement.setString(2, "network");
                statement.setInt(4, network.getLayers());
            } else {
                throw new SQLException("Unknown model type.");
            }
            statement.setString(3, model.getName());
            statement.setString(5, run.getDate());
            statement.setString(6, dataset == null ? null : dataset.getId());
            statement.setInt(7, run.getId());
            if (statement.executeUpdate() != 1) {
                String message = replacing ? "Experiment no longer exists: " : "Duplicate experiment ID: ";
                throw new SQLException(message + run.getId());
            }
        }
        if (replacing) {
            try (var statement = connection.prepareStatement("DELETE FROM run_values WHERE experiment_id=?")) {
                statement.setInt(1, run.getId());
                statement.executeUpdate();
            }
            removeUnusedDatasets(connection);
        }
        saveValues(connection, run);
    }

    public int importCsv(Path source, ExperimentTracker tracker) throws IOException, SQLException {
        var rows = new ExperimentCsv(source).readRows();
        ExperimentTracker snapshot = new ExperimentTracker();
        transaction(connection -> {
            for (var row : rows) {
                try {
                    writeRun(connection, row.experiment(), INSERT_RUN, false);
                } catch (SQLException error) {
                    throw new SQLException("CSV row " + row.number() + ": " + error.getMessage(), error);
                }
            }
            load(connection, snapshot);
        });
        tracker.replaceWith(snapshot);
        return rows.size();
    }

    public int importArchive(Path source, ExperimentTracker tracker) throws IOException, SQLException {
        if (!Files.isRegularFile(source)) throw new IOException("Select an existing SQLite archive.");
        if (Files.isSameFile(path, source)) throw new IOException("This archive is already open.");

        ExperimentTracker imported = new ExperimentTracker();
        String url = "jdbc:sqlite:" + source.toAbsolutePath().normalize().toUri() + "?mode=ro";
        try (Connection connection = DriverManager.getConnection(url)) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement();
                 var result = statement.executeQuery("PRAGMA user_version")) {
                if (!result.next() || result.getInt(1) != SCHEMA_VERSION) {
                    throw new SQLException("Select a supported MLTrack SQLite archive.");
                }
            }
            load(connection, imported);
            connection.commit();
        } catch (IllegalArgumentException error) {
            throw new SQLException("The source archive contains invalid run data.", error);
        }

        var runs = imported.getAll();
        runs.sort(Comparator.comparingInt(Experiment::getId));
        ExperimentTracker snapshot = new ExperimentTracker();
        transaction(connection -> {
            for (Experiment run : runs) writeRun(connection, run, INSERT_RUN, false);
            load(connection, snapshot);
        });
        tracker.replaceWith(snapshot);
        return runs.size();
    }

    public void exportCsv(Path destination) throws IOException, SQLException {
        ExperimentTracker snapshot = new ExperimentTracker();
        load(snapshot);
        new ExperimentCsv(destination).saveNew(snapshot);
    }

    public void delete(int id) throws SQLException {
        transaction(connection -> {
            try (var statement = connection.prepareStatement("DELETE FROM experiments WHERE id=?")) {
                statement.setInt(1, id);
                if (statement.executeUpdate() != 1) throw new SQLException("Experiment no longer exists: " + id);
            }
            removeUnusedDatasets(connection);
        });
    }

    private static void saveDataset(Connection connection, Dataset dataset) throws SQLException {
        try (var statement = connection.prepareStatement(
                "INSERT INTO datasets (id, name) VALUES (?, ?) ON CONFLICT(id) DO NOTHING")) {
            statement.setString(1, dataset.getId());
            statement.setString(2, dataset.getName());
            statement.executeUpdate();
        }
        try (var statement = connection.prepareStatement("SELECT name FROM datasets WHERE id=?")) {
            statement.setString(1, dataset.getId());
            try (var row = statement.executeQuery()) {
                if (!row.next() || !dataset.getName().equals(row.getString(1))) {
                    throw new SQLException("Conflicting names for dataset " + dataset.getId());
                }
            }
        }
    }

    private static void removeUnusedDatasets(Connection connection) throws SQLException {
        try (var statement = connection.createStatement()) {
            statement.executeUpdate("""
                    DELETE FROM datasets WHERE NOT EXISTS (
                        SELECT 1 FROM experiments WHERE dataset_id = datasets.id
                    )
                    """);
        }
    }

    private static void saveValues(Connection connection, Experiment run) throws SQLException {
        try (var statement = connection.prepareStatement("""
                INSERT INTO run_values (experiment_id, kind, position, name, value) VALUES (?, ?, ?, ?, ?)
                """)) {
            statement.setInt(1, run.getId());
            int position = 0;
            for (Parameter parameter : run.getParameters()) {
                queueValue(statement, "parameter", position++, parameter.getName(), parameter.getValue());
            }
            position = 0;
            for (EvaluationResult result : run.getResults()) {
                queueValue(statement, "metric", position++, result.getMetricName(), result.getValue());
            }
            statement.executeBatch();
        }
    }

    private static void queueValue(PreparedStatement statement, String kind, int position,
                                   String name, double value) throws SQLException {
        statement.setString(2, kind);
        statement.setInt(3, position);
        statement.setString(4, name);
        // Text preserves the original double, including signed zero and non-finite values.
        statement.setString(5, Double.toString(value));
        statement.addBatch();
    }

    @FunctionalInterface
    private interface Transaction {
        void run(Connection connection) throws SQLException;
    }

    private void transaction(Transaction work) throws SQLException {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                work.run(connection);
                connection.commit();
            } catch (SQLException | RuntimeException error) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackError) {
                    error.addSuppressed(rollbackError);
                }
                throw error;
            }
        }
    }

    public static void main(String[] args) {
        Path path = Path.of(args.length == 0 ? "experiments.sqlite" : args[0]).toAbsolutePath().normalize();
        try {
            SqliteArchive archive = new SqliteArchive(path);
            try (var connection = archive.open(); var statement = connection.createStatement();
                 var result = statement.executeQuery("PRAGMA quick_check")) {
                if (!result.next() || !"ok".equals(result.getString(1))) {
                    throw new SQLException("SQLite archive integrity check failed.");
                }
            }
            System.out.println("SQLite archive ready: " + path);
        } catch (SQLException error) {
            System.err.println("Could not open the SQLite archive: " + error.getMessage());
            System.exit(1);
        }
    }
}
