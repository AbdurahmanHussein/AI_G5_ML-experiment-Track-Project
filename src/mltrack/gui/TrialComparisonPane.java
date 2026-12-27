package mltrack.gui;

import mltrack.core.ExperimentTracker;
import mltrack.model.Dataset;
import mltrack.model.DecisionTree;
import mltrack.model.NeuralNetwork;
import mltrack.storage.ComparisonCsv;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;

import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

import javafx.scene.layout.StackPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.transform.Scale;
import javafx.stage.FileChooser;

final class TrialComparisonPane extends VBox {
    private static final Color LIGHT_RANK = Color.web("#FFDFD1");
    private static final Color DEEP_RANK = Color.web("#F24F1B");

    private enum ModelFilter {
        ALL("All models"), TREE("Decision Tree"), NETWORK("Neural Network");

        private final String label;

        ModelFilter(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final ExperimentTracker tracker;
    private final Map<Integer, String> repeatLabels = new HashMap<>();
    private final ComboBox<String> datasetChoices = new ComboBox<>();
    private final ComboBox<String> metricChoices = new ComboBox<>();
    private final TextField dataset = datasetChoices.getEditor();
    private final TextField metric = metricChoices.getEditor();
    private final TextField cutoff = new TextField();
    private final TextField runSearch = new TextField();
    private final ComboBox<ModelFilter> modelType = new ComboBox<>(
            FXCollections.observableArrayList(ModelFilter.values()));
    private final CheckBox repeatsOnly = new CheckBox("Repeated configurations only");
    private final ComboBox<String> order = new ComboBox<>(
            FXCollections.observableArrayList("Higher is better", "Lower is better"));
    private final Label cutoffLabel = new Label("Minimum score");
    private final Label status = new Label();
    private final Label repeats = new Label();
    private final TableView<ExperimentTracker.ScoredRun> table = new TableView<>();
    private final PagedTable<ExperimentTracker.ScoredRun> rankedPages;
    private List<ExperimentTracker.ScoredRun> allRanked = List.of();
    private final NumberAxis scoreAxis = new NumberAxis();
    private final CategoryAxis runAxis = new CategoryAxis();
    private final BarChart<Number, String> chart = new BarChart<>(scoreAxis, runAxis);
    private final CategoryAxis lineRunAxis = new CategoryAxis();
    private final NumberAxis lineScoreAxis = new NumberAxis();
    private final LineChart<String, Number> scoreLine = new LineChart<>(lineRunAxis, lineScoreAxis);
    private final Label barCaption = MlTrackApp.heading("", "status-text");
    private final Label lineCaption = MlTrackApp.heading("", "status-text");
    private final Label emptyChart = MlTrackApp.heading("Compare runs to see their scores here.", "status-text");
    private final GridPane chartPair = new GridPane();
    private final VBox barSection = chartSection("Bar chart", barCaption, chart);
    private final VBox lineSection = chartSection("Line chart", lineCaption, scoreLine);
    private final ScrollPane lineViewport = new ScrollPane(lineSection);
    private int resultCount;
    private final Group scaledChart = new Group(chartPair);
    private final Scale chartScale = new Scale(1, 1);
    private final ScrollPane chartViewport = new ScrollPane(new Group(scaledChart));
    private final Label zoomLabel = MlTrackApp.heading("100%", "status-text");
    private final VBox chartPanel;
    private final ZoomablePage page;
    private int zoomPercent = 100;
    private String comparedMetric = "";

    TrialComparisonPane(ExperimentTracker tracker) {
        super(12);
        this.tracker = tracker;
        getStyleClass().add("screen");

        datasetChoices.setEditable(true);
        metricChoices.setEditable(true);
        datasetChoices.setPromptText("All datasets");
        metricChoices.setPromptText("e.g. accuracy");
        datasetChoices.setCellFactory(list -> new javafx.scene.control.ListCell<>() {
            @Override protected void updateItem(String id, boolean empty) {
                super.updateItem(id, empty);
                setText(empty || id == null ? null : id.isEmpty() ? "All datasets" : id);
            }
        });
        datasetChoices.setAccessibleText("Dataset ID");
        metricChoices.setAccessibleText("Metric");
        dataset.setPromptText("All datasets");
        metric.setPromptText("e.g. accuracy");
        metricChoices.setValue("accuracy");
        metric.setText("accuracy");
        updateFilterOptions();
        datasetChoices.setOnShowing(event -> updateFilterOptions());
        metricChoices.setOnShowing(event -> updateFilterOptions());
        cutoff.setPromptText("No cutoff");
        runSearch.setPromptText("ID, experiment name, or model name");
        modelType.setValue(ModelFilter.ALL);
        repeatsOnly.setWrapText(true);
        repeatsOnly.setTooltip(new Tooltip("Show configurations with at least two runs matching the other filters."));
        order.getSelectionModel().selectFirst();
        order.valueProperty().addListener((observable, previous, selected) ->
                cutoffLabel.setText(higherIsBetter() ? "Minimum score" : "Maximum score"));
        Button compare = new Button("Compare");
        compare.setMinWidth(Region.USE_PREF_SIZE);
        compare.getStyleClass().add("primary-button");
        compare.setOnAction(event -> refresh());
        Button clear = new Button("Clear");
        clear.setMinWidth(Region.USE_PREF_SIZE);
        clear.setOnAction(event -> {
            datasetChoices.setValue(null);
            metricChoices.setValue(null);
            dataset.clear();
            metric.clear();
            cutoff.clear();
            runSearch.clear();
            modelType.setValue(ModelFilter.ALL);
            repeatsOnly.setSelected(false);
            order.getSelectionModel().selectFirst();
            showResults(List.of(), "");
            status.setText("Enter a metric and select Compare.");
            metricChoices.requestFocus();
        });
        Button export = new Button("Export results");
        export.disableProperty().bind(javafx.beans.binding.Bindings.isEmpty(table.getItems()));
        export.setOnAction(event -> exportResults());
        Button jump = new Button("Jump to chart");
        jump.disableProperty().bind(export.disableProperty());
        jump.setOnAction(event -> jumpToChart());
        Button jumpLine = new Button("Jump to line");
        jumpLine.disableProperty().bind(export.disableProperty());
        jumpLine.setOnAction(event -> jumpToLine());
        HBox pageActions = new HBox(8, jump, jumpLine, export);
        GridPane filters = new GridPane();
        filters.getStyleClass().add("panel");
        filters.setHgap(10);
        filters.setVgap(10);
        var firstRow = List.of(MlTrackApp.field(new Label("Dataset ID"), datasetChoices),
                MlTrackApp.field(new Label("Metric"), metricChoices),
                MlTrackApp.field(new Label("Order"), order), MlTrackApp.field(cutoffLabel, cutoff));
        filters.addRow(0, firstRow.toArray(VBox[]::new));
        VBox searchField = MlTrackApp.field(new Label("Find runs"), runSearch);
        VBox modelField = MlTrackApp.field(new Label("Model type"), modelType);
        filters.add(searchField, 0, 1, 2, 1);
        filters.add(modelField, 2, 1);
        filters.add(repeatsOnly, 3, 1);
        firstRow.forEach(field -> GridPane.setHgrow(field, Priority.ALWAYS));
        HBox filterActions = new HBox(8, compare, clear);
        filterActions.setAlignment(Pos.CENTER_RIGHT);
        filters.add(filterActions, 0, 2, 4, 1);
        for (TextField field : List.of(cutoff, runSearch)) {
            field.setOnAction(event -> refresh());
        }

        TableColumn<ExperimentTracker.ScoredRun, Integer> idColumn = MlTrackApp.column(
                "ID", run -> run.experiment().getId(), 117);
        idColumn.setMinWidth(104);
        idColumn.setCellFactory(column -> new TableCell<>() {
            private final Label badge = MlTrackApp.heading("", "repeat-badge");

            {
                setContentDisplay(ContentDisplay.RIGHT);
                setGraphicTextGap(7);
            }

            @Override
            protected void updateItem(Integer id, boolean empty) {
                super.updateItem(id, empty);
                String text = empty || id == null ? null : id.toString();
                String repeat = empty ? null : repeatLabels.get(id);
                setText(text);
                badge.setText(repeat);
                setGraphic(repeat == null ? null : badge);
                setAccessibleText(repeat == null ? text : text + ", " + repeat);
            }
        });
        table.getColumns().add(idColumn);
        table.getColumns().add(MlTrackApp.column("Experiment", run -> run.experiment().getName(), 225));
        table.getColumns().add(MlTrackApp.column("Dataset", run -> {
            Dataset linked = run.experiment().getDataset();
            return linked == null ? "(unlinked)" : linked.getId();
        }, 140));
        table.getColumns().add(MlTrackApp.column("Score", ExperimentTracker.ScoredRun::score, 120));
        table.getColumns().forEach(column -> column.setSortable(false));
        table.setPlaceholder(new Label("No ranked runs"));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setFixedCellSize(33);

        chart.setAnimated(false);
        chart.setLegendVisible(false);
        chart.getXAxis().setAnimated(false);
        chart.getYAxis().setAnimated(false);
        scoreLine.setAnimated(false);
        scoreLine.setLegendVisible(false);
        scoreLine.setAxisSortingPolicy(LineChart.SortingPolicy.NONE);
        scoreLine.getStyleClass().add("score-line");
        lineRunAxis.setAnimated(false);
        lineScoreAxis.setAnimated(false);
        lineScoreAxis.setForceZeroInRange(false);
        lineScoreAxis.setMinorTickVisible(false);
        chartPair.setHgap(18);
        chartPair.setVgap(16);
        GridPane.setValignment(barSection, javafx.geometry.VPos.TOP);
        GridPane.setValignment(lineViewport, javafx.geometry.VPos.TOP);
        lineViewport.setFitToWidth(false);
        lineViewport.setFitToHeight(false);
        lineViewport.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        lineViewport.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        lineViewport.setPannable(true);
        lineViewport.getStyleClass().add("chart-viewport");
        lineViewport.setAccessibleText("Line chart. Scroll horizontally to see more runs.");
        chartPair.add(barSection, 0, 0);
        chartPair.add(lineViewport, 1, 0);
        rankedPages = new PagedTable<>(table);
        VBox rankedPanel = new VBox(10, MlTrackApp.heading("Ranked runs", "panel-title"), rankedPages);
        rankedPanel.getStyleClass().add("panel");
        emptyChart.visibleProperty().bind(chart.visibleProperty().not());
        emptyChart.managedProperty().bind(emptyChart.visibleProperty());
        scaledChart.setAutoSizeChildren(false);
        scaledChart.getTransforms().add(chartScale);
        chartViewport.setPrefViewportWidth(1);
        chartViewport.setMinHeight(Region.USE_PREF_SIZE);
        chartViewport.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        chartViewport.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        chartViewport.getStyleClass().add("chart-viewport");
        chartViewport.visibleProperty().bind(chart.visibleProperty());
        chartViewport.managedProperty().bind(chartViewport.visibleProperty());
        chartViewport.viewportBoundsProperty().addListener((observable, previous, bounds) -> {
            // Height changes from a scroll/layout pass must not restart chart layout.
            if (Math.abs(bounds.getWidth() - previous.getWidth()) > 0.5) layoutChart();
        });
        Button zoomOut = new Button("−");
        zoomOut.setAccessibleText("Zoom chart out");
        zoomOut.setOnAction(event -> zoomChart(-25));
        Button zoomIn = new Button("+");
        zoomIn.setAccessibleText("Zoom chart in");
        zoomIn.setOnAction(event -> zoomChart(25));
        Button resetZoom = new Button("Reset");
        resetZoom.setAccessibleText("Reset chart zoom");
        resetZoom.setOnAction(event -> zoomChart(0));
        HBox zoomControls = new HBox(7, zoomOut, zoomLabel, zoomIn, resetZoom);
        zoomControls.setAlignment(Pos.CENTER_RIGHT);
        zoomControls.visibleProperty().bind(chart.visibleProperty());
        zoomControls.managedProperty().bind(zoomControls.visibleProperty());
        chartPanel = new VBox(10,
                MlTrackApp.toolbar(MlTrackApp.heading("Scores by experiment", "panel-title"), zoomControls),
                emptyChart, chartViewport);
        chartPanel.getStyleClass().add("panel");
        status.setWrapText(true);
        status.getStyleClass().add("status-text");
        repeats.setWrapText(true);
        repeats.getStyleClass().add("repeat-note");
        VBox summary = new VBox(5, status, repeats);
        getChildren().addAll(MlTrackApp.toolbar(MlTrackApp.heading("Compare trials", "page-title"), pageActions),
                filters, summary, rankedPanel, chartPanel);
        page = new ZoomablePage(this);
        page.enablePageScrollOwner();
        showResults(List.of(), "");
    }

    ZoomablePage page() {
        return page;
    }

    boolean zoomChart(int step) {
        if (!chart.isVisible()) return false;
        zoomPercent = step == 0 ? 100 : Math.clamp(zoomPercent + step, 75, 200);
        zoomLabel.setText(zoomPercent + "%");
        chartViewport.setHbarPolicy(zoomPercent > 100
                ? ScrollPane.ScrollBarPolicy.AS_NEEDED : ScrollPane.ScrollBarPolicy.NEVER);
        if (zoomPercent <= 100) chartViewport.setHvalue(0);
        layoutChart();
        jumpToChart();
        return true;
    }

    private void layoutChart() {
        double scale = zoomPercent / 100.0;
        double width = chartViewport.getViewportBounds().getWidth();
        if (width <= 0) width = Math.max(620, getWidth() - 48);
        // Small result sets remain side by side; larger sets stack so neither
        // plot is cramped. Only the line chart pans horizontally for dense ranks.
        boolean stacked = resultCount > 10 || width < 760;
        double barWidth = stacked ? width : (width - chartPair.getHgap()) * 0.53;
        double lineWindowWidth = stacked ? width : width - chartPair.getHgap() - barWidth;
        double barHeight = Math.max(240, (resultCount <= 8 ? 41.0 : 30.0) * resultCount + 105);
        double lineHeight = resultCount <= 8 ? 300 : 365;
        double lineWidth = Math.max(lineWindowWidth - 2, 104 + resultCount * 42.0);
        boolean lineOverflow = lineWidth > lineWindowWidth + 2;
        double lineWindowHeight = lineHeight + (lineOverflow ? 23 : 3);
        double height = stacked ? barHeight + chartPair.getVgap() + lineWindowHeight
                : Math.max(barHeight, lineWindowHeight);

        barSection.setMinSize(barWidth, barHeight);
        barSection.setPrefSize(barWidth, barHeight);
        barSection.setMaxSize(barWidth, barHeight);
        lineSection.setMinSize(lineWidth, lineHeight);
        lineSection.setPrefSize(lineWidth, lineHeight);
        lineSection.setMaxSize(lineWidth, lineHeight);
        lineViewport.setMinSize(lineWindowWidth, lineWindowHeight);
        lineViewport.setPrefSize(lineWindowWidth, lineWindowHeight);
        lineViewport.setMaxSize(lineWindowWidth, lineWindowHeight);
        lineViewport.setHbarPolicy(lineOverflow ? ScrollPane.ScrollBarPolicy.AS_NEEDED : ScrollPane.ScrollBarPolicy.NEVER);
        if (!lineOverflow) lineViewport.setHvalue(0);
        GridPane.setColumnIndex(lineViewport, stacked ? 0 : 1);
        GridPane.setRowIndex(lineViewport, stacked ? 1 : 0);
        chartPair.setPrefSize(width, height);
        chartPair.resize(width, height);
        chart.setCategoryGap(Math.max(6, (barHeight - 100) / Math.max(1, resultCount) - 25));
        chart.setBarGap(4);
        lineRunAxis.setTickLabelRotation(resultCount >= 5 ? -35 : 0);
        chartScale.setX(scale);
        chartScale.setY(scale);
        chartViewport.setPrefViewportHeight(height * scale);
    }

    private static VBox chartSection(String title, Label caption, XYChart<?, ?> plot) {
        caption.setWrapText(true);
        plot.setMinSize(0, 0);
        VBox.setVgrow(plot, Priority.ALWAYS);
        return new VBox(6, MlTrackApp.heading(title, "field-title"), caption, plot);
    }

    private void jumpToChart() {
        page.scrollTo(chartPanel);
    }

    private void jumpToLine() {
        page.scrollTo(lineViewport);
    }

    private void updateFilterOptions() {
        String currentDataset = dataset.getText();
        String currentMetric = metric.getText();
        var datasets = tracker.getAll().stream().map(e -> e.getDataset())
                .filter(Objects::nonNull).map(Dataset::getId).distinct().sorted().toList();
        var metrics = tracker.getAll().stream().flatMap(e -> e.getResults().stream())
                .map(result -> result.getMetricName()).distinct().sorted().toList();
        // Empty option means all datasets; entering a custom value remains possible.
        var datasetOptions = new java.util.ArrayList<String>();
        datasetOptions.add("");
        datasetOptions.addAll(datasets);
        if (!datasetChoices.getItems().equals(datasetOptions)) {
            datasetChoices.getItems().setAll(datasetOptions);
            datasetChoices.setValue(currentDataset);
            dataset.setText(currentDataset);
        }
        var metricOptions = new java.util.ArrayList<>(metrics);
        if (metricOptions.isEmpty()) metricOptions.add("accuracy");
        if (!metricChoices.getItems().equals(metricOptions)) {
            metricChoices.getItems().setAll(metricOptions);
            metricChoices.setValue(currentMetric);
            metric.setText(currentMetric);
        }
    }

    void refreshOnSelection() {
        updateFilterOptions();
        if (!metric.getText().isBlank() || !table.getItems().isEmpty()) refresh();
    }

    void refresh() {
        if (isDisabled()) return;
        try {
            updateFilterOptions();
            String metricName = metric.getText().strip();
            if (metricName.isEmpty()) throw new IllegalArgumentException("Enter a metric name.");
            String datasetId = matchingDatasetId(dataset.getText().strip());
            String query = runSearch.getText().strip().toLowerCase(Locale.ROOT);
            List<ExperimentTracker.ScoredRun> ranked =
                    tracker.compareTrials(datasetId, metricName, scoreCutoff(), higherIsBetter()).stream()
                            .filter(run -> matchesRunFilters(run, query))
                            .toList();
            ranked = showResults(ranked, metricName);
            if (ranked.isEmpty()) {
                status.setText("No " + (repeatsOnly.isSelected() ? "repeated " : "")
                        + "runs matched the filters with a valid " + metricName + " score.");
            } else if (datasetId.isEmpty()) {
                status.setText("Showing " + ranked.size() + " runs. Results may span different datasets.");
            } else {
                status.setText("Showing " + ranked.size() + " runs for " + datasetId + ".");
            }
        } catch (IllegalArgumentException error) {
            showResults(List.of(), "");
            status.setText(error.getMessage());
        }
    }

    private boolean matchesRunFilters(ExperimentTracker.ScoredRun run, String query) {
        var experiment = run.experiment();
        var model = experiment.getModel();
        boolean matchingModel = switch (modelType.getValue()) {
            case ALL -> true;
            case TREE -> model instanceof DecisionTree;
            case NETWORK -> model instanceof NeuralNetwork;
        };
        return matchingModel && (query.isEmpty()
                || Integer.toString(experiment.getId()).equals(query)
                || experiment.getName().toLowerCase(Locale.ROOT).contains(query)
                || model.getName().toLowerCase(Locale.ROOT).contains(query));
    }

    private String matchingDatasetId(String input) {
        if (input.isEmpty()) return input;
        List<String> matches = tracker.getAll().stream().map(experiment -> experiment.getDataset())
                .filter(Objects::nonNull).map(Dataset::getId)
                .filter(id -> id.equalsIgnoreCase(input)).distinct().toList();
        if (matches.contains(input) || matches.isEmpty()) return input;
        if (matches.size() == 1) return matches.getFirst();
        throw new IllegalArgumentException("Several dataset IDs match. Enter the ID with its exact capitalization.");
    }

    private void exportResults() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export ranked results");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV files", "*.csv"));
        chooser.setInitialFileName("ranked-results.csv");
        File destination = chooser.showSaveDialog(getScene().getWindow());
        if (destination == null) return;
        try {
            exportRankedTo(destination.toPath());
            status.setText("Exported " + allRanked.size() + " runs to " + destination.getAbsolutePath());
        } catch (FileAlreadyExistsException error) {
            status.setText("Choose a new filename. The selected file already exists.");
        } catch (IOException error) {
            status.setText("Could not export the results: " + error.getMessage());
        }
    }

    void exportRankedTo(java.nio.file.Path destination) throws IOException {
        // Export the entire ranking, not only the current table page.
        ComparisonCsv.save(destination, comparedMetric, allRanked);
    }

    private boolean higherIsBetter() {
        return order.getSelectionModel().getSelectedIndex() == 0;
    }

    private Double scoreCutoff() {
        String input = cutoff.getText().strip();
        if (input.isEmpty()) return null;
        try {
            double score = Double.parseDouble(input);
            if (Double.isFinite(score)) return score;
        } catch (NumberFormatException ignored) {
            // Malformed and non-finite cutoffs use the same validation message.
        }
        throw new IllegalArgumentException(cutoffLabel.getText() + " must be a finite number.");
    }

    private List<ExperimentTracker.ScoredRun> showResults(List<ExperimentTracker.ScoredRun> ranked, String metricName) {
        List<List<Integer>> repeated = tracker.repeatedConfigurations(ranked);
        repeatLabels.clear();
        for (int group = 0; group < repeated.size(); group++) {
            String label = repeatLabel(group);
            for (int id : repeated.get(group)) {
                repeatLabels.put(id, label);
            }
        }
        if (repeatsOnly.isSelected()) {
            ranked = ranked.stream().filter(run -> repeatLabels.containsKey(run.experiment().getId())).toList();
        }
        allRanked = List.copyOf(ranked);
        rankedPages.setRows(allRanked);
        String groups = repeated.stream().map(List::toString).collect(Collectors.joining(", "));
        repeats.setText(groups.isEmpty() ? "" : "Repeated configurations: " + groups);
        repeats.setManaged(!groups.isEmpty());
        repeats.setVisible(!groups.isEmpty());

        comparedMetric = metricName;
        barCaption.setText("Rows: Experiment ID · Horizontal scale: " + metricName);
        lineCaption.setText("Horizontal: Experiment ID in rank order · Vertical: " + metricName);
        chart.setAccessibleText(barCaption.getText());
        scoreLine.setAccessibleText(lineCaption.getText());
        chart.getData().clear();
        scoreLine.getData().clear();
        lineRunAxis.setCategories(FXCollections.observableArrayList(ranked.stream()
                .map(run -> "#" + run.experiment().getId()).toList()));
        // Prefill reversed category order before series insertion; avoids JavaFX 27 category insertion failure.
        runAxis.setCategories(FXCollections.observableArrayList(ranked.reversed().stream()
                .map(run -> "#" + run.experiment().getId()).toList()));
        chart.setVisible(!ranked.isEmpty());
        resultCount = ranked.size();
        lineViewport.setHvalue(0);
        layoutChart();
        if (ranked.isEmpty()) return ranked;

        List<Double> scores = ranked.stream().map(ExperimentTracker.ScoredRun::score).distinct().toList();
        Map<Double, String> rankFills = new HashMap<>();
        for (int rank = 0; rank < scores.size(); rank++) {
            double shade = scores.size() == 1 ? 1.0 : 1.0 - rank / (scores.size() - 1.0);
            Color color = LIGHT_RANK.interpolate(DEEP_RANK, shade);
            rankFills.put(scores.get(rank), String.format(Locale.ROOT, "#%02x%02x%02x",
                    Math.round(color.getRed() * 255), Math.round(color.getGreen() * 255),
                    Math.round(color.getBlue() * 255)));
        }

        XYChart.Series<Number, String> series = new XYChart.Series<>();
        for (ExperimentTracker.ScoredRun run : ranked.reversed()) {
            int id = run.experiment().getId();
            String score = Double.toString(run.score());
            XYChart.Data<Number, String> item = new XYChart.Data<>(run.score(), "#" + id);
            StackPane bar = new StackPane();
            bar.setStyle("-fx-bar-fill: " + rankFills.get(run.score()));
            Label value = new Label(score);
            value.getStyleClass().add("bar-value");
            value.setMouseTransparent(true);
            value.visibleProperty().bind(bar.widthProperty().greaterThan(value.widthProperty().add(12)));
            bar.getChildren().add(value);
            String description = run.experiment().getName() + " · " + metricName + " " + score;
            String repeat = repeatLabels.get(id);
            if (repeat != null) description += " · " + repeat;
            bar.setAccessibleText(description);
            Tooltip.install(bar, new Tooltip(description));
            item.setNode(bar);
            series.getData().add(item);
        }
        chart.getData().add(series);
        for (int index = 0; index < ranked.size(); index++) {
            if (repeatLabels.containsKey(ranked.get(ranked.size() - 1 - index).experiment().getId())) {
                series.getData().get(index).getNode().getStyleClass().add("repeat-bar");
            }
        }
        showLineScores(ranked, metricName);
        return ranked;
    }

    private void showLineScores(List<ExperimentTracker.ScoredRun> ranked, String metricName) {
        XYChart.Series<String, Number> series = new XYChart.Series<>();
        for (ExperimentTracker.ScoredRun run : ranked) {
            int id = run.experiment().getId();
            String label = "#" + id + " " + run.experiment().getName() + " · " + metricName + " " + run.score();
            String repeat = repeatLabels.get(id);
            if (repeat != null) label += " · " + repeat;
            var point = new StackPane();
            // Give markers a stable size even when the chart is recreated while zoomed.
            point.setMinSize(10, 10);
            point.setPrefSize(10, 10);
            point.setMaxSize(10, 10);
            point.setAccessibleText(label);
            Tooltip.install(point, new Tooltip(label));
            XYChart.Data<String, Number> item = new XYChart.Data<>("#" + id, run.score());
            item.setNode(point);
            series.getData().add(item);
        }
        scoreLine.getData().add(series);
    }

    private static String repeatLabel(int index) {
        StringBuilder letters = new StringBuilder();
        for (int value = index + 1; value > 0; value = (value - 1) / 26) {
            letters.append((char) ('A' + (value - 1) % 26));
        }
        return "Repeat " + letters.reverse();
    }
}
