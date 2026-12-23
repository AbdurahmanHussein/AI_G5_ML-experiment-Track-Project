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
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.Node;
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
import javafx.scene.control.Tooltip;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

public final class MlTrackApp extends Application {
    private static final PseudoClass DARK_MODE = PseudoClass.getPseudoClass("dark-mode");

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
        status.getStyleClass().add("status-text");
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
        TableColumn<Experiment, Integer> idColumn = column("ID", Experiment::getId, 90);
        idColumn.setMinWidth(90);
        table.getColumns().add(idColumn);
        table.getColumns().add(column("Experiment", Experiment::getName, 165));
        table.getColumns().add(column("Model", e -> e.getModel().getSummary(), 210));
        table.getColumns().add(column("Dataset", e -> e.getDataset() == null ? "" : e.getDataset().getId(), 95));
        table.getColumns().add(column("Date", Experiment::getDate, 110));
        table.setPlaceholder(new Label("No saved runs"));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        search.setPromptText("Search by experiment or model name");
        search.setAccessibleText("Search saved runs");
        search.textProperty().addListener((observable, previous, keyword) -> refreshRuns());
        Button edit = new Button("Edit");
        Button delete = new Button("Delete");
        delete.getStyleClass().add("danger-button");
        var noSelection = table.getSelectionModel().selectedItemProperty().isNull();
        edit.disableProperty().bind(noSelection.or(form.cancel.visibleProperty()));
        delete.disableProperty().bind(noSelection.or(form.cancel.visibleProperty()));
        edit.setOnAction(event -> form.beginEdit(table.getSelectionModel().getSelectedItem()));
        delete.setOnAction(event -> deleteRun(stage, table.getSelectionModel().getSelectedItem(), status));
        TextArea details = new TextArea();
        details.setEditable(false);
        details.setPrefRowCount(3);
        details.setWrapText(true);
        details.setAccessibleText("Selected run details");
        details.setPromptText("Select a run to view its settings and scores");
        Label selectedTitle = heading("Run details", "panel-title");
        Label accuracy = new Label();
        Label loss = new Label();
        HBox metrics = new HBox(8, accuracy, loss);
        showMetric(accuracy, null, "Accuracy", "accuracy-tile");
        showMetric(loss, null, "Loss", "loss-tile");
        table.getSelectionModel().selectedItemProperty().addListener((observable, previous, selected) -> {
            selectedTitle.setText(selected == null ? "Run details" : selected.getName());
            details.setText(selected == null ? "" : selected.toString());
            showMetric(accuracy, selected, "Accuracy", "accuracy-tile");
            showMetric(loss, selected, "Loss", "loss-tile");
        });

        HBox runActions = new HBox(8, search, edit, delete);
        HBox.setHgrow(search, Priority.ALWAYS);
        VBox savedRuns = new VBox(10, heading("Saved runs", "panel-title"), runActions, table);
        savedRuns.getStyleClass().add("panel");
        VBox.setVgrow(table, Priority.ALWAYS);
        VBox runDetails = new VBox(7, toolbar(selectedTitle, metrics), details);
        runDetails.getStyleClass().add("panel");
        VBox workspace = new VBox(10, savedRuns, runDetails);
        workspace.setMinWidth(420);
        VBox.setVgrow(savedRuns, Priority.ALWAYS);
        ScrollPane entry = new ScrollPane(form);
        entry.setFitToWidth(true);
        entry.setMinWidth(300);
        entry.getStyleClass().add("entry-scroll");
        SplitPane split = new SplitPane(entry, workspace);
        split.setOrientation(Orientation.HORIZONTAL);
        split.setDividerPositions(0.30);
        HBox actions = new HBox(8, importButton, backupButton);
        VBox experiments = new VBox(12, toolbar(heading("Experiments", "page-title"), actions), split, status);
        experiments.getStyleClass().add("screen");
        VBox.setVgrow(split, Priority.ALWAYS);
        Tab experimentTab = new Tab("Experiments", experiments);
        Tab comparisonTab = new Tab("Compare trials", comparison);
        comparisonTab.setOnSelectionChanged(event -> {
            if (comparisonTab.isSelected()) comparison.refresh();
        });
        TabPane tabs = new TabPane(experimentTab, comparisonTab);
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        VBox mark = new VBox(3);
        mark.setAlignment(Pos.CENTER_LEFT);
        mark.getStyleClass().add("app-mark");
        for (int width : new int[]{30, 21, 14}) {
            Region bar = new Region();
            bar.setPrefSize(width, 5);
            bar.setMaxSize(width, 5);
            bar.getStyleClass().add("mark-bar");
            mark.getChildren().add(bar);
        }
        mark.getChildren().getFirst().getStyleClass().add("top-mark-bar");
        Label fileLabel = heading(dataFile.getFileName() == null ? dataFile.toString()
                : dataFile.getFileName().toString(), "archive-name");
        fileLabel.setMaxWidth(310);
        fileLabel.setTooltip(new Tooltip(dataFile.toString()));
        fileLabel.setAccessibleText("SQLite archive: " + dataFile);
        VBox product = new VBox(0, heading("MLTrack", "brand-title"), heading("Experiment archive", "brand-subtitle"));
        HBox productIdentity = new HBox(10, mark, product);
        productIdentity.setAlignment(Pos.CENTER_LEFT);
        ToggleButton themeToggle = new ToggleButton("Dark mode");
        themeToggle.getStyleClass().add("theme-toggle");
        HBox headerActions = new HBox(10, fileLabel, themeToggle);
        headerActions.setAlignment(Pos.CENTER_RIGHT);
        HBox header = toolbar(productIdentity, headerActions);
        header.getStyleClass().add("app-header");
        VBox root = new VBox(header, tabs);
        root.getStyleClass().add("mltrack");
        themeToggle.selectedProperty().addListener((observable, previous, dark) ->
                root.pseudoClassStateChanged(DARK_MODE, dark));
        VBox.setVgrow(tabs, Priority.ALWAYS);
        Scene scene = new Scene(root, 1280, 800);
        for (String name : new String[]{"Poppins-Regular.ttf", "Poppins-Bold.ttf"}) {
            var font = MlTrackApp.class.getResource(name);
            if (font != null) Font.loadFont(font.toExternalForm(), 13);
        }
        var theme = MlTrackApp.class.getResource("sit.css");
        if (theme != null) scene.getStylesheets().add(theme.toExternalForm());
        stage.setTitle("MLTrack");
        stage.setMinWidth(850);
        stage.setMinHeight(560);
        stage.setScene(scene);
        stage.show();
    }

    static Label heading(String text, String style) {
        Label label = new Label(text);
        label.getStyleClass().add(style);
        return label;
    }

    static HBox toolbar(Node title, Node actions) {
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox bar = new HBox(12, title, gap, actions);
        bar.setAlignment(Pos.CENTER_LEFT);
        return bar;
    }

    private static void showMetric(Label tile, Experiment run, String metric, String style) {
        tile.getStyleClass().setAll("label", "metric-tile", style);
        String value = null;
        if (run != null) {
            for (EvaluationResult result : run.getResults()) {
                if (metric.equalsIgnoreCase(result.getMetricName())) value = Double.toString(result.getValue());
            }
        }
        tile.setText(value == null ? "" : metric + "  " + value);
        tile.setVisible(value != null);
        tile.setManaged(value != null);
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
        var dialog = confirm.getDialogPane();
        dialog.getStyleClass().add("mltrack");
        dialog.getStylesheets().addAll(stage.getScene().getStylesheets());
        dialog.pseudoClassStateChanged(DARK_MODE, stage.getScene().getRoot().getPseudoClassStates().contains(DARK_MODE));
        Button confirmButton = (Button) dialog.lookupButton(ButtonType.OK);
        confirmButton.setText("Delete");
        confirmButton.setDefaultButton(false);
        ((Button) dialog.lookupButton(ButtonType.CANCEL)).setDefaultButton(true);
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
            getStyleClass().addAll("panel", "entry-form");
            title.getStyleClass().add("panel-title");
            save.getStyleClass().add("primary-button");
            ColumnConstraints left = new ColumnConstraints();
            left.setPercentWidth(46);
            ColumnConstraints right = new ColumnConstraints();
            right.setPercentWidth(54);
            getColumnConstraints().addAll(left, right);
            setHgap(8);
            setVgap(8);
            type.getSelectionModel().selectFirst();
            type.valueProperty().addListener((observable, previous, selected) ->
                    sizeLabel.setText("Decision Tree".equals(selected) ? "Max depth" : "Layers"));
            date.setEditable(false);
            datasetId.setPromptText("Optional");
            datasetName.setPromptText("For a new dataset ID");
            add(title, 0, 0, 2, 1);
            add(field(new Label("Experiment ID"), id), 0, 1);
            add(field(new Label("Experiment name"), name), 1, 1);
            add(field(new Label("Model type"), type), 0, 2);
            add(field(new Label("Model name"), modelName), 1, 2);
            add(field(sizeLabel, size), 0, 3);
            add(field(new Label("Date"), date), 1, 3);
            add(field(new Label("Dataset ID"), datasetId), 0, 4);
            add(field(new Label("Dataset name"), datasetName), 1, 4);
            Label help = heading("Use one name=value per line.", "status-text");
            add(help, 0, 5, 2, 1);
            add(field(new Label("Parameters"), parameters), 0, 6, 2, 1);
            add(field(new Label("Results"), results), 0, 7, 2, 1);
            save.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(save, Priority.ALWAYS);
            add(new HBox(8, save, cancel), 0, 8, 2, 1);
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

    static VBox field(Label label, javafx.scene.control.Control control) {
        label.setLabelFor(control);
        label.getStyleClass().add("field-title");
        control.setMinWidth(0);
        control.setMaxWidth(Double.MAX_VALUE);
        return new VBox(4, label, control);
    }

    private static TextArea entries(String example) {
        TextArea area = new TextArea();
        area.setPromptText(example);
        area.setPrefColumnCount(15);
        area.setWrapText(true);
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
