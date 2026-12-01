import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.function.BiConsumer;
import java.util.function.Function;

import javafx.application.Application;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

public final class MlTrackApp extends Application {
    private final ExperimentTracker tracker = new ExperimentTracker();
    private final ObservableList<Experiment> runs = FXCollections.observableArrayList();
    private ExperimentCsv csv;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        String file = getParameters().getRaw().stream().findFirst().orElse("experiments.csv");
        Path dataFile = Path.of(file).toAbsolutePath();
        csv = new ExperimentCsv(dataFile);
        Label status = new Label();
        status.setWrapText(true);
        GridPane form = createForm(status);
        TrialComparisonPane comparison = new TrialComparisonPane(tracker);
        try {
            csv.load(tracker);
            refreshRuns();
        } catch (IOException error) {
            form.setDisable(true);
            comparison.setDisable(true);
            status.setText("Could not open the CSV: " + error.getMessage());
        }

        TableView<Experiment> table = new TableView<>(runs);
        table.getColumns().add(column("ID", Experiment::getId, 65));
        table.getColumns().add(column("Experiment", Experiment::getName, 165));
        table.getColumns().add(column("Model", e -> e.getModel().getSummary(), 210));
        table.getColumns().add(column("Dataset", e -> e.getDataset() == null ? "" : e.getDataset().getId(), 95));
        table.getColumns().add(column("Date", Experiment::getDate, 110));
        table.setPlaceholder(new Label("No saved runs"));
        TextArea details = new TextArea();
        details.setEditable(false);
        details.setPrefRowCount(8);
        details.setPromptText("Select a run to view its settings and scores");
        table.getSelectionModel().selectedItemProperty().addListener((observable, previous, selected) ->
                details.setText(selected == null ? "" : selected.toString()));

        VBox savedRuns = new VBox(8, new Label("Saved runs"), table, details);
        savedRuns.setPadding(new Insets(12));
        VBox.setVgrow(table, Priority.ALWAYS);
        ScrollPane entry = new ScrollPane(form);
        entry.setFitToWidth(true);
        SplitPane split = new SplitPane(entry, savedRuns);
        split.setOrientation(Orientation.HORIZONTAL);
        split.setDividerPositions(0.36);
        Label fileLabel = new Label(dataFile.toString());
        fileLabel.setWrapText(true);
        VBox experiments = new VBox(8, split, status);
        experiments.setPadding(new Insets(8, 0, 0, 0));
        VBox.setVgrow(split, Priority.ALWAYS);
        Tab experimentTab = new Tab("Experiments", experiments);
        Tab comparisonTab = new Tab("Compare trials", comparison);
        comparisonTab.setOnSelectionChanged(event -> {
            if (comparisonTab.isSelected()) comparison.refresh();
        });
        TabPane tabs = new TabPane(experimentTab, comparisonTab);
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox root = new VBox(8, fileLabel, tabs);
        root.setPadding(new Insets(12));
        VBox.setVgrow(tabs, Priority.ALWAYS);
        stage.setTitle("MLTrack");
        stage.setScene(new Scene(root, 1080, 620));
        stage.show();
    }

    private GridPane createForm(Label status) {
        GridPane form = new GridPane();
        form.setPadding(new Insets(12));
        form.setHgap(8);
        form.setVgap(8);
        TextField id = new TextField();
        TextField name = new TextField();
        ComboBox<String> type = new ComboBox<>(FXCollections.observableArrayList("Decision Tree", "Neural Network"));
        type.getSelectionModel().selectFirst();
        TextField modelName = new TextField();
        TextField size = new TextField();
        Label sizeLabel = new Label("Max depth");
        sizeLabel.setLabelFor(size);
        type.valueProperty().addListener((observable, previous, selected) ->
                sizeLabel.setText("Decision Tree".equals(selected) ? "Max depth" : "Layers"));
        DatePicker date = new DatePicker(LocalDate.now());
        date.setEditable(false);
        TextField datasetId = new TextField();
        TextField datasetName = new TextField();
        datasetId.setPromptText("Optional");
        datasetName.setPromptText("For a new dataset ID");
        TextArea parameters = entries("learning_rate=0.01");
        TextArea results = entries("accuracy=0.92");
        form.add(new Label("Add experiment"), 0, 0, 2, 1);
        addField(form, 1, "Experiment ID", id);
        addField(form, 2, "Name", name);
        addField(form, 3, "Model type", type);
        addField(form, 4, "Model name", modelName);
        form.addRow(5, sizeLabel, size);
        addField(form, 6, "Date", date);
        addField(form, 7, "Dataset ID", datasetId);
        addField(form, 8, "Dataset name", datasetName);
        form.add(new Label("Optional settings and scores, one name=value per line"), 0, 9, 2, 1);
        addField(form, 10, "Parameters", parameters);
        addField(form, 11, "Results", results);
        Button save = new Button("Save experiment");
        form.add(save, 1, 12);
        save.setOnAction(event -> {
            try {
                int runId = wholeNumber(id.getText(), "Experiment ID");
                String runName = required(name.getText(), "Name");
                String model = required(modelName.getText(), "Model name");
                int modelSize = wholeNumber(size.getText(), sizeLabel.getText());
                if (modelSize < 1) throw new IllegalArgumentException(sizeLabel.getText() + " must be positive.");
                if (date.getValue() == null) throw new IllegalArgumentException("Choose a date.");
                Model chosen = "Decision Tree".equals(type.getValue())
                        ? new DecisionTree(model, modelSize) : new NeuralNetwork(model, modelSize);
                Experiment experiment = new Experiment(runId, runName, chosen, date.getValue().toString());
                experiment.setDataset(resolveDataset(datasetId.getText().trim(), datasetName.getText().trim()));
                readEntries(parameters, "Parameter", (key, value) -> experiment.addParameter(new Parameter(key, value)));
                readEntries(results, "Result", (key, value) -> experiment.addResult(new EvaluationResult(key, value)));
                if (!tracker.addExperiment(experiment)) throw new IllegalArgumentException("That experiment ID already exists.");
                try {
                    csv.save(tracker);
                } catch (IOException error) {
                    tracker.removeExperiment(runId);
                    throw error;
                }
                refreshRuns();
                status.setText("Saved experiment #" + runId + ".");
                id.clear();
                name.clear();
            } catch (IOException error) {
                status.setText("Could not save the CSV: " + error.getMessage());
            } catch (IllegalArgumentException error) {
                status.setText(error.getMessage());
            }
        });
        return form;
    }

    private Dataset resolveDataset(String id, String name) {
        if (id.isEmpty()) {
            if (!name.isEmpty()) throw new IllegalArgumentException("Enter a dataset ID for that name.");
            return null;
        }
        Dataset existing = tracker.findDataset(id);
        if (existing != null && name.isEmpty()) return existing;
        return new Dataset(id, name);
    }

    private void refreshRuns() {
        runs.setAll(tracker.getAll().stream().sorted(Comparator.comparingInt(Experiment::getId)).toList());
    }

    static <R, T> TableColumn<R, T> column(String title, Function<R, T> value, double width) {
        TableColumn<R, T> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(value.apply(cell.getValue())));
        column.setPrefWidth(width);
        return column;
    }

    private static void addField(GridPane form, int row, String title, javafx.scene.control.Control control) {
        Label label = new Label(title);
        label.setLabelFor(control);
        form.addRow(row, label, control);
        GridPane.setHgrow(control, Priority.ALWAYS);
    }

    private static TextArea entries(String example) {
        TextArea area = new TextArea();
        area.setPromptText(example);
        area.setPrefColumnCount(15);
        area.setPrefRowCount(2);
        return area;
    }

    private static String required(String value, String field) {
        if (value.isBlank()) throw new IllegalArgumentException(field + " is required.");
        return value.trim();
    }

    private static int wholeNumber(String value, String field) {
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException error) {
            throw new IllegalArgumentException(field + " must be a whole number.");
        }
    }

    private static void readEntries(TextArea area, String field, BiConsumer<String, Double> add) {
        for (String line : area.getText().lines().toList()) {
            if (line.isBlank()) continue;
            String[] pair = line.split("=", 2);
            double value = Double.NaN;
            if (pair.length == 2 && !pair[0].isBlank()) {
                try {
                    value = Double.parseDouble(pair[1].trim());
                } catch (NumberFormatException ignored) {
                    // The message below also covers malformed lines and non-finite values.
                }
            }
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException(field + " entries must use name=number. Check: " + line);
            }
            add.accept(pair[0].trim(), value);
        }
    }
}
