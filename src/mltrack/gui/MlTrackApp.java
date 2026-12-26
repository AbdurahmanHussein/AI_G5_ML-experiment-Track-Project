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
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;

import javafx.application.Application;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.css.PseudoClass;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.Tooltip;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.stage.FileChooser;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;

public final class MlTrackApp extends Application {
    private static final PseudoClass DARK_MODE = PseudoClass.getPseudoClass("dark-mode");

    private final ExperimentTracker tracker = new ExperimentTracker();
    private final ObservableList<Experiment> runs = FXCollections.observableArrayList();
    private final TextField search = new TextField();
    private int pageZoomPercent = 100;
    private SqliteArchive archive;

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        Label status = new Label();
        status.setWrapText(true);
        status.getStyleClass().add("status-text");
        Button add = new Button("Add experiment");
        add.getStyleClass().add("primary-button");
        Button importButton = new Button("Import runs");
        importButton.setOnAction(event -> importRuns(stage, status));
        Button backupButton = new Button("Export archive");
        backupButton.setOnAction(event -> exportArchive(stage, status));
        TrialComparisonPane comparison = new TrialComparisonPane(tracker);
        boolean archiveReady;
        try {
            var arguments = getParameters().getRaw();
            Path dataFile = arguments.isEmpty() ? SqliteArchive.defaultPath() : Path.of(arguments.getFirst());
            archive = new SqliteArchive(dataFile);
            archive.load(tracker);
            refreshRuns();
            archiveReady = true;
        } catch (IOException | SQLException error) {
            archiveReady = false;
            add.setDisable(true);
            importButton.setDisable(true);
            backupButton.setDisable(true);
            comparison.setDisable(true);
            status.setText("Could not open the SQLite archive: " + error.getMessage());
        }

        TableView<Experiment> table = new TableView<>(runs);
        TableColumn<Experiment, Integer> idColumn = column("ID", Experiment::getId, 90);
        idColumn.setMinWidth(90);
        table.getColumns().add(idColumn);
        table.getColumns().add(savedTextColumn("Experiment", Experiment::getName, 185));
        table.getColumns().add(savedTextColumn("Model", e -> e.getModel().getSummary(), 240));
        table.getColumns().add(savedTextColumn("Dataset", e -> e.getDataset() == null ? "" : e.getDataset().getId(), 100));
        table.getColumns().add(savedTextColumn("Date", Experiment::getDate, 115));
        table.setPlaceholder(new Label("No saved runs"));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        search.setPromptText("Search by experiment or model name");
        search.setAccessibleText("Search saved runs");
        search.textProperty().addListener((observable, previous, keyword) -> refreshRuns());
        Button edit = new Button("Edit");
        Button delete = new Button("Delete");
        delete.getStyleClass().add("danger-button");
        var noSelection = table.getSelectionModel().selectedItemProperty().isNull();
        if (archiveReady) {
            edit.disableProperty().bind(noSelection);
            delete.disableProperty().bind(noSelection);
        } else {
            edit.setDisable(true);
            delete.setDisable(true);
        }
        delete.setOnAction(event -> deleteRun(stage, table.getSelectionModel().getSelectedItem(), status));

        RunDetails details = new RunDetails();
        table.getSelectionModel().selectedItemProperty().addListener((observable, previous, selected) ->
                details.show(selected));
        table.setPrefHeight(265);

        HBox runActions = new HBox(8, search, edit, delete);
        HBox.setHgrow(search, Priority.ALWAYS);
        VBox savedRuns = new VBox(10, heading("Saved runs", "panel-title"), runActions, table);
        savedRuns.getStyleClass().add("panel");
        status.visibleProperty().bind(status.textProperty().isNotEmpty());
        status.managedProperty().bind(status.visibleProperty());
        HBox actions = new HBox(8, importButton, backupButton, add);
        VBox experiments = new VBox(12, toolbar(heading("Experiments", "page-title"), actions),
                status, savedRuns, details);
        experiments.getStyleClass().add("screen");
        ZoomablePage savedPage = new ZoomablePage(experiments);
        Tab experimentTab = new Tab("Experiments", savedPage);
        Runnable backToSaved = () -> experimentTab.setContent(savedPage);
        ExperimentForm form = new ExperimentForm(backToSaved, runId -> {
            status.setText("Saved experiment #" + runId + ".");
            Experiment saved = tracker.findById(runId);
            if (runs.contains(saved)) table.getSelectionModel().select(saved);
            savedPage.setVvalue(0);
        });
        VBox editor = new VBox(form);
        editor.setAlignment(Pos.TOP_CENTER);
        editor.getStyleClass().add("screen");
        form.setMaxWidth(740);
        ZoomablePage editPage = new ZoomablePage(editor);
        add.setOnAction(event -> {
            form.reset();
            editPage.setVvalue(0);
            experimentTab.setContent(editPage);
            form.id.requestFocus();
        });
        edit.setOnAction(event -> {
            Experiment selected = table.getSelectionModel().getSelectedItem();
            editPage.setVvalue(0);
            experimentTab.setContent(editPage);
            form.beginEdit(selected);
        });
        Tab comparisonTab = new Tab("Compare trials", comparison.page());
        comparisonTab.setOnSelectionChanged(event -> {
            if (comparisonTab.isSelected()) comparison.refreshOnSelection();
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
        Label ethiopic = heading("ማላ", "brand-title");
        ethiopic.getStyleClass().add("brand-ethiopic");
        HBox wordmark = new HBox(ethiopic, heading("Track", "brand-title"));
        wordmark.setAlignment(Pos.BASELINE_LEFT);
        wordmark.setAccessibleText("ማላTrack");
        VBox product = new VBox(0, wordmark, heading("Experiment archive", "brand-subtitle"));
        HBox productIdentity = new HBox(10, mark, product);
        productIdentity.setAlignment(Pos.CENTER_LEFT);
        ToggleButton themeToggle = new ToggleButton("Dark mode");
        themeToggle.getStyleClass().add("theme-toggle");
        var pages = List.of(savedPage, editPage, comparison.page());
        Button resetPageZoom = pageZoomButton("100%", "Reset page zoom");
        IntConsumer zoomPage = step -> {
            pageZoomPercent = step == 0 ? 100 : Math.clamp(pageZoomPercent + step, 75, 200);
            resetPageZoom.setText(pageZoomPercent + "%");
            resetPageZoom.setAccessibleText("Page zoom " + pageZoomPercent + "%. Reset page zoom");
            pages.forEach(page -> page.setZoom(pageZoomPercent));
        };
        Button zoomOut = pageZoomButton("−", "Zoom page out");
        Button zoomIn = pageZoomButton("+", "Zoom page in");
        zoomOut.setOnAction(event -> zoomPage.accept(-25));
        zoomIn.setOnAction(event -> zoomPage.accept(25));
        resetPageZoom.setOnAction(event -> zoomPage.accept(0));
        HBox pageZoom = new HBox(4, heading("Page zoom", "brand-subtitle"), zoomOut, resetPageZoom, zoomIn);
        pageZoom.setAlignment(Pos.CENTER_RIGHT);
        HBox headerActions = new HBox(10, pageZoom, themeToggle, helpButton());
        headerActions.setAlignment(Pos.CENTER_RIGHT);
        HBox header = toolbar(productIdentity, headerActions);
        header.getStyleClass().add("app-header");
        VBox root = new VBox(header, tabs);
        root.getStyleClass().add("mltrack");
        themeToggle.selectedProperty().addListener((observable, previous, dark) ->
                root.pseudoClassStateChanged(DARK_MODE, dark));
        VBox.setVgrow(tabs, Priority.ALWAYS);
        Scene scene = new Scene(root);
        scene.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (!event.isControlDown() || event.isMetaDown()) return;
            Integer step = switch (event.getCode()) {
                case PLUS, EQUALS, ADD -> 25;
                case MINUS, SUBTRACT -> -25;
                case DIGIT0, NUMPAD0 -> 0;
                default -> null;
            };
            if (step == null) return;
            if (event.isAltDown()) {
                if (comparisonTab.isSelected() && comparison.zoomChart(step)) event.consume();
            } else {
                zoomPage.accept(step);
                event.consume();
            }
        });
        for (String name : new String[]{"Poppins-Regular.ttf", "Poppins-Bold.ttf"}) {
            var font = MlTrackApp.class.getResource(name);
            if (font != null) Font.loadFont(font.toExternalForm(), 13);
        }
        var theme = MlTrackApp.class.getResource("sit.css");
        if (theme != null) scene.getStylesheets().add(theme.toExternalForm());
        stage.setTitle("MLTrack");
        var available = Screen.getPrimary().getVisualBounds();
        stage.setMinWidth(Math.min(850, available.getWidth()));
        stage.setMinHeight(Math.min(560, available.getHeight()));
        stage.setScene(scene);
        stage.setWidth(Math.min(1280, available.getWidth()));
        stage.setHeight(Math.min(800, available.getHeight()));
        stage.setX(available.getMinX() + (available.getWidth() - stage.getWidth()) / 2);
        stage.setY(available.getMinY() + (available.getHeight() - stage.getHeight()) / 2);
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

    private static Button pageZoomButton(String text, String action) {
        Button button = new Button(text);
        button.getStyleClass().add("page-zoom-button");
        button.setAccessibleText(action);
        button.setTooltip(new Tooltip(action));
        return button;
    }

    private static Button helpButton() {
        Button help = new Button("!");
        help.getStyleClass().add("help-button");
        help.setAccessibleText("How to use MLTrack");
        Tooltip guide = new Tooltip("""
                In Experiments, add runs or import a CSV or an existing MLTrack SQLite archive. Select a saved run to see its settings and scores.

                In Compare trials, choose a metric and ranking order. You can filter by dataset, score, run ID or name, model type, and repeated configurations. Select Compare, then use Jump to chart. Clear resets all comparison filters.

                Page zoom works in both tabs. Use Ctrl + or Ctrl −, and Ctrl + 0 to reset.

                Use the controls above the charts or Ctrl + Alt with +, −, or 0 to zoom or reset the charts separately.
                """.strip());
        guide.setWrapText(true);
        guide.setMaxWidth(365);
        guide.setShowDelay(Duration.millis(250));
        guide.setShowDuration(Duration.seconds(20));
        help.setTooltip(guide);
        help.setOnAction(event -> {
            if (!guide.isShowing()) {
                var screen = help.localToScreen(help.getBoundsInLocal());
                guide.show(help, screen.getMaxX() - guide.getMaxWidth(), screen.getMaxY() + 6);
            }
        });
        help.focusedProperty().addListener((observable, previous, focused) -> {
            if (!focused) guide.hide();
        });
        return help;
    }

    private static TableColumn<Experiment, String> savedTextColumn(
            String title, Function<Experiment, String> value, double width) {
        var column = column(title, value, width);
        column.setCellFactory(ignored -> new TableCell<>() {
            @Override
            protected void updateItem(String text, boolean empty) {
                super.updateItem(text, empty);
                setText(empty ? null : text);
                setTooltip(empty || text == null || text.isBlank() ? null : new Tooltip(text));
            }
        });
        return column;
    }

    private void importRuns(Stage stage, Label status) {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Import MLTrack runs");
        chooser.getExtensionFilters().addAll(
                new FileChooser.ExtensionFilter("MLTrack CSV and SQLite files", "*.csv", "*.sqlite", "*.sqlite3", "*.db"),
                new FileChooser.ExtensionFilter("All files", "*.*"));
        File source = chooser.showOpenDialog(stage);
        if (source == null) return;
        try {
            int count = source.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".csv")
                    ? archive.importCsv(source.toPath(), tracker) : archive.importArchive(source.toPath(), tracker);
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
        private final Label status = heading("", "status-text");
        private final Runnable close;
        private final IntConsumer saved;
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
        private final Button cancel = new Button("Cancel");
        private Experiment editing;
        private String originalParameters;
        private String originalResults;

        ExperimentForm(Runnable close, IntConsumer saved) {
            this.close = close;
            this.saved = saved;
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
            status.setWrapText(true);
            status.visibleProperty().bind(status.textProperty().isNotEmpty());
            status.managedProperty().bind(status.visibleProperty());
            add(status, 0, 9, 2, 1);
            cancel.setOnAction(event -> {
                reset();
                close.run();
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
            cancel.setText("Cancel edit");
            status.setText("");
            name.requestFocus();
        }

        private void reset() {
            editing = null;
            title.setText("Add experiment");
            save.setText("Save experiment");
            cancel.setText("Cancel");
            status.setText("");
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
                } else {
                    archive.update(experiment);
                    tracker.replaceExperiment(experiment);
                }
                refreshRuns();
                reset();
                close.run();
                saved.accept(runId);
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
