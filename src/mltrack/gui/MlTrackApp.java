package mltrack.gui;

import mltrack.core.ExperimentTracker;
import mltrack.model.*;
import mltrack.storage.SqliteArchive;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.stream.Collectors;

import javafx.application.Application;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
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
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

public final class MlTrackApp extends Application {
    private final ExperimentTracker tracker = new ExperimentTracker();
    private final ObservableList<Experiment> runs = FXCollections.observableArrayList();
    private final TextField search = new TextField();
    private SqliteArchive archive;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        String file = getParameters().getRaw().stream().findFirst().orElse("experiments.sqlite");
        Path dataFile = Path.of(file).toAbsolutePath();
        Label status = new Label();
        status.setWrapText(true);
        ExperimentForm form = new ExperimentForm(status);
        Button importButton = new Button("Import CSV");
        importButton.setOnAction(event -> importCsv(stage, status));
        Button backupButton = new Button("Export archive");
        backupButton.setOnAction(event -> exportArchive(stage, status));
        TrialComparisonPane comparison = new TrialComparisonPane(tracker);
        try {
            archive = new SqliteArchive(dataFile);
            archive.load(tracker);
            refreshRuns();
        } catch (SQLException error) {
            form.setDisable(true);
            importButton.setDisable(true);
            backupButton.setDisable(true);
            comparison.setDisable(true);
            status.setText("Could not open the SQLite archive: " + error.getMessage());
        }

        TableView<Experiment> table = new TableView<>(runs);
        table.getColumns().add(column("ID", Experiment::getId, 65));
        table.getColumns().add(column("Experiment", Experiment::getName, 165));
        table.getColumns().add(column("Model", e -> e.getModel().getSummary(), 210));
        table.getColumns().add(column("Dataset", e -> e.getDataset() == null ? "" : e.getDataset().getId(), 95));
        table.getColumns().add(column("Date", Experiment::getDate, 110));
        table.setPlaceholder(new Label("No saved runs"));
        search.setPromptText("Search by experiment or model name");
        search.setAccessibleText("Search saved runs");
        search.textProperty().addListener((observable, previous, keyword) -> refreshRuns());
        Button edit = new Button("Edit");
        Button delete = new Button("Delete");
        var noSelection = table.getSelectionModel().selectedItemProperty().isNull();
        edit.disableProperty().bind(noSelection.or(form.cancel.visibleProperty()));
        delete.disableProperty().bind(noSelection.or(form.cancel.visibleProperty()));
        edit.setOnAction(event -> form.beginEdit(table.getSelectionModel().getSelectedItem()));
        delete.setOnAction(event -> deleteRun(stage, table.getSelectionModel().getSelectedItem(), status));
        TextArea details = new TextArea();
        details.setEditable(false);
        details.setPrefRowCount(8);
        details.setPromptText("Select a run to view its settings and scores");
        table.getSelectionModel().selectedItemProperty().addListener((observable, previous, selected) ->
                details.setText(selected == null ? "" : selected.toString()));

        HBox runActions = new HBox(8, search, edit, delete);
        HBox.setHgrow(search, Priority.ALWAYS);
        VBox savedRuns = new VBox(8, new Label("Saved runs"), runActions, table, details);
        savedRuns.setPadding(new Insets(12));
        VBox.setVgrow(table, Priority.ALWAYS);
        ScrollPane entry = new ScrollPane(form);
        entry.setFitToWidth(true);
        SplitPane split = new SplitPane(entry, savedRuns);
        split.setOrientation(Orientation.HORIZONTAL);
        split.setDividerPositions(0.36);
        Label fileLabel = new Label(dataFile.toString());
        fileLabel.setWrapText(true);
        VBox experiments = new VBox(8, new HBox(8, importButton, backupButton), split, status);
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

    private void importCsv(Stage stage, Label status) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Import MLTrack archive CSV");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV files", "*.csv"));
        File source = chooser.showOpenDialog(stage);
        if (source == null) return;
        try {
            int count = archive.importCsv(source.toPath(), tracker);
            refreshRuns();
            status.setText("Imported " + count + " experiments.");
        } catch (IOException | SQLException error) {
            status.setText("Import failed: " + error.getMessage());
        }
    }

    private void exportArchive(Stage stage, Label status) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export MLTrack archive");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV files", "*.csv"));
        chooser.setInitialFileName("mltrack-backup.csv");
        File destination = chooser.showSaveDialog(stage);
        if (destination == null) return;
        try {
            archive.exportCsv(destination.toPath());
            status.setText("Archive exported to " + destination.getAbsolutePath());
        } catch (IOException | SQLException error) {
            status.setText("Export failed: " + error.getMessage());
        }
    }

    private void deleteRun(Stage stage, Experiment selected, Label status) {
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                "Delete experiment #" + selected.getId() + " (" + selected.getName() + ")?",
                ButtonType.CANCEL, ButtonType.OK);
        confirm.initOwner(stage);
        confirm.setTitle("Delete experiment");
        confirm.setHeaderText(null);
        Button confirmButton = (Button) confirm.getDialogPane().lookupButton(ButtonType.OK);
        confirmButton.setText("Delete");
        confirmButton.setDefaultButton(false);
        ((Button) confirm.getDialogPane().lookupButton(ButtonType.CANCEL)).setDefaultButton(true);
        if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        try {
            archive.delete(selected.getId());
            tracker.removeExperiment(selected.getId());
            refreshRuns();
            status.setText("Deleted experiment #" + selected.getId() + ".");
        } catch (SQLException error) {
            status.setText("Could not delete the experiment: " + error.getMessage());
        }
    }

    private final class ExperimentForm extends GridPane {
        private final Label status;
        private final Label title = new Label("Add experiment");
        private final TextField id = new TextField();
        private final TextField name = new TextField();
        private final ComboBox<String> type = new ComboBox<>(
                FXCollections.observableArrayList("Decision Tree", "Neural Network"));
        private final TextField modelName = new TextField();
        private final TextField size = new TextField();
        private final Label sizeLabel = new Label("Max depth");
        private final DatePicker date = new DatePicker(LocalDate.now());
        private final TextField datasetId = new TextField();
        private final TextField datasetName = new TextField();
        private final TextArea parameters = entries("learning_rate=0.01");
        private final TextArea results = entries("accuracy=0.92");
        private final Button save = new Button("Save experiment");
        private final Button cancel = new Button("Cancel edit");
        private Experiment editing;
        private String originalParameters;
        private String originalResults;

        ExperimentForm(Label status) {
            this.status = status;
            setPadding(new Insets(12));
            setHgap(8);
            setVgap(8);
            type.getSelectionModel().selectFirst();
            sizeLabel.setLabelFor(size);
            type.valueProperty().addListener((observable, previous, selected) ->
                    sizeLabel.setText("Decision Tree".equals(selected) ? "Max depth" : "Layers"));
            date.setEditable(false);
            datasetId.setPromptText("Optional");
            datasetName.setPromptText("For a new dataset ID");
            add(title, 0, 0, 2, 1);
            addField(this, 1, "Experiment ID", id);
            addField(this, 2, "Name", name);
            addField(this, 3, "Model type", type);
            addField(this, 4, "Model name", modelName);
            addRow(5, sizeLabel, size);
            addField(this, 6, "Date", date);
            addField(this, 7, "Dataset ID", datasetId);
            addField(this, 8, "Dataset name", datasetName);
            add(new Label("Optional settings and scores, one name=value per line"), 0, 9, 2, 1);
            addField(this, 10, "Parameters", parameters);
            addField(this, 11, "Results", results);
            add(new HBox(8, save, cancel), 1, 12);
            cancel.setVisible(false);
            cancel.managedProperty().bind(cancel.visibleProperty());
            cancel.setOnAction(event -> {
                finishEdit();
                status.setText("Edit cancelled.");
            });
            save.setOnAction(event -> saveRun());
        }

        void beginEdit(Experiment selected) {
            editing = selected;
            title.setText("Edit experiment #" + selected.getId());
            id.setText(Integer.toString(selected.getId()));
            id.setEditable(false);
            name.setText(selected.getName());
            Model model = selected.getModel();
            if (model instanceof DecisionTree tree) {
                type.getSelectionModel().select(0);
                size.setText(Integer.toString(tree.getMaxDepth()));
            } else if (model instanceof NeuralNetwork network) {
                type.getSelectionModel().select(1);
                size.setText(Integer.toString(network.getLayers()));
            }
            modelName.setText(model.getName());
            try {
                date.setValue(LocalDate.parse(selected.getDate()));
            } catch (DateTimeParseException ignored) {
                // An imported legacy date can remain unchanged until the user selects a new one.
                date.setValue(null);
            }
            Dataset dataset = selected.getDataset();
            datasetId.setText(dataset == null ? "" : dataset.getId());
            datasetName.setText(dataset == null ? "" : dataset.getName());
            originalParameters = selected.getParameters().stream()
                    .map(p -> p.getName() + "=" + p.getValue()).collect(Collectors.joining("\n"));
            originalResults = selected.getResults().stream()
                    .map(r -> r.getMetricName() + "=" + r.getValue()).collect(Collectors.joining("\n"));
            parameters.setText(originalParameters);
            results.setText(originalResults);
            save.setText("Save changes");
            cancel.setVisible(true);
            status.setText("");
            name.requestFocus();
        }

        private void finishEdit() {
            editing = null;
            title.setText("Add experiment");
            save.setText("Save experiment");
            cancel.setVisible(false);
            id.setEditable(true);
            id.clear();
            name.clear();
            type.getSelectionModel().selectFirst();
            modelName.clear();
            size.clear();
            date.setValue(LocalDate.now());
            datasetId.clear();
            datasetName.clear();
            parameters.clear();
            results.clear();
        }

        private void saveRun() {
            try {
                int runId = wholeNumber(id.getText(), "Experiment ID");
                String runName = preserveOrValidate(name, editing == null ? null : editing.getName(), "Name");
                String model = preserveOrValidate(modelName,
                        editing == null ? null : editing.getModel().getName(), "Model name");
                int modelSize = wholeNumber(size.getText(), sizeLabel.getText());
                if (!hasUnchangedModelSize(modelSize)) {
                    ExperimentValidation.positiveSize(modelSize, sizeLabel.getText());
                }
                LocalDate day = date.getValue();
                if (day == null && editing == null) throw new IllegalArgumentException("Choose a date.");
                Model chosen = "Decision Tree".equals(type.getValue())
                        ? new DecisionTree(model, modelSize) : new NeuralNetwork(model, modelSize);
                String runDate = day == null ? editing.getDate() : ExperimentValidation.date(day.toString());
                Experiment experiment = new Experiment(runId, runName, chosen, runDate);
                experiment.setDataset(resolveDataset(datasetId.getText().trim(), datasetName.getText().trim()));
                if (editing != null && originalParameters.equals(parameters.getText())) {
                    experiment.getParameters().addAll(editing.getParameters());
                } else {
                    readEntries(parameters, "Parameter", (key, value) -> experiment.addParameter(new Parameter(key, value)));
                }
                if (editing != null && originalResults.equals(results.getText())) {
                    experiment.getResults().addAll(editing.getResults());
                } else {
                    readEntries(results, "Result", (key, value) -> experiment.addResult(new EvaluationResult(key, value)));
                }
                if (editing == null) {
                    if (tracker.findById(runId) != null) throw new IllegalArgumentException("That experiment ID already exists.");
                    archive.insert(experiment);
                    tracker.addExperiment(experiment);
                    id.clear();
                    name.clear();
                } else {
                    archive.update(experiment);
                    tracker.replaceExperiment(experiment);
                    finishEdit();
                }
                refreshRuns();
                status.setText("Saved experiment #" + runId + ".");
            } catch (SQLException error) {
                status.setText("Could not save the experiment: " + error.getMessage());
            } catch (IllegalArgumentException error) {
                status.setText(error.getMessage());
            }
        }

        private boolean hasUnchangedModelSize(int modelSize) {
            if (editing == null) return false;
            Model oldModel = editing.getModel();
            return "Decision Tree".equals(type.getValue())
                    ? oldModel instanceof DecisionTree tree && tree.getMaxDepth() == modelSize
                    : oldModel instanceof NeuralNetwork network && network.getLayers() == modelSize;
        }
    }

    private Dataset resolveDataset(String id, String name) {
        if (id.isEmpty()) {
            if (!name.isEmpty()) throw new IllegalArgumentException("Enter a dataset ID for that name.");
            return null;
        }
        Dataset existing = tracker.findDataset(id);
        if (existing != null) {
            if (!name.isEmpty() && !name.equals(existing.getName())) {
                throw new IllegalArgumentException("Dataset " + id + " is already named " + existing.getName() + ".");
            }
            return existing;
        }
        return new Dataset(id, name);
    }

    private void refreshRuns() {
        String keyword = search.getText();
        var displayed = keyword.isBlank() ? tracker.getAll() : tracker.search(keyword);
        displayed.sort(Comparator.comparingInt(Experiment::getId));
        runs.setAll(displayed);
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

    private static String preserveOrValidate(TextField field, String saved, String label) {
        return field.getText().equals(saved) ? saved : required(field.getText(), label);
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
            int separator = line.lastIndexOf('=');
            if (separator < 1 || line.substring(0, separator).isBlank()) {
                throw new IllegalArgumentException(field + " entries must use name=number. Check: " + line);
            }
            add.accept(line.substring(0, separator).trim(),
                    ExperimentValidation.finiteNumber(line.substring(separator + 1).trim()));
        }
    }
}
