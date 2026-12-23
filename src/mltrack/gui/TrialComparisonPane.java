package mltrack.gui;

import mltrack.core.ExperimentTracker;
import mltrack.model.Dataset;
import mltrack.storage.ComparisonCsv;

import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import javafx.collections.FXCollections;
import javafx.geometry.Pos;
import javafx.geometry.Orientation;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;

final class TrialComparisonPane extends VBox {
    private static final Color LIGHT_RANK = Color.web("#FFDFD1");
    private static final Color DEEP_RANK = Color.web("#F24F1B");

    private final ExperimentTracker tracker;
    private final Map<Integer, String> repeatLabels = new HashMap<>();
    private final TextField dataset = new TextField();
    private final TextField metric = new TextField("accuracy");
    private final TextField cutoff = new TextField();
    private final ComboBox<String> order = new ComboBox<>(
            FXCollections.observableArrayList("Higher is better", "Lower is better"));
    private final Label cutoffLabel = new Label("Minimum score");
    private final Label status = new Label();
    private final Label repeats = new Label();
    private final TableView<ExperimentTracker.ScoredRun> table = new TableView<>();
    private final NumberAxis scoreAxis = new NumberAxis();
    private final CategoryAxis runAxis = new CategoryAxis();
    private final BarChart<Number, String> chart = new BarChart<>(scoreAxis, runAxis);

    TrialComparisonPane(ExperimentTracker tracker) {
        super(12);
        this.tracker = tracker;
        getStyleClass().add("screen");

        dataset.setPromptText("All datasets");
        cutoff.setPromptText("No cutoff");
        order.getSelectionModel().selectFirst();
        order.valueProperty().addListener((observable, previous, selected) ->
                cutoffLabel.setText(higherIsBetter() ? "Minimum score" : "Maximum score"));
        Button compare = new Button("Compare");
        compare.setMinWidth(Region.USE_PREF_SIZE);
        compare.getStyleClass().add("primary-button");
        compare.setOnAction(event -> refresh());
        Button export = new Button("Export results");
        export.disableProperty().bind(javafx.beans.binding.Bindings.isEmpty(table.getItems()));
        export.setOnAction(event -> exportResults());
        HBox filters = new HBox(10,
                MlTrackApp.field(new Label("Dataset ID"), dataset),
                MlTrackApp.field(new Label("Metric"), metric),
                MlTrackApp.field(new Label("Order"), order),
                MlTrackApp.field(cutoffLabel, cutoff),
                compare);
        filters.getStyleClass().add("panel");
        filters.setAlignment(Pos.BOTTOM_LEFT);
        for (var field : filters.getChildren().subList(0, 4)) {
            HBox.setHgrow(field, Priority.ALWAYS);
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

        chart.setAnimated(false);
        chart.setLegendVisible(false);
        chart.getXAxis().setAnimated(false);
        chart.getYAxis().setAnimated(false);
        chart.getYAxis().setLabel("Experiment ID");
        ScrollPane chartScroll = new ScrollPane(chart);
        chartScroll.setFitToWidth(true);
        chartScroll.setFitToHeight(true);
        chartScroll.getStyleClass().add("chart-scroll");
        VBox rankedPanel = new VBox(10, MlTrackApp.heading("Ranked runs", "panel-title"), table);
        rankedPanel.getStyleClass().add("panel");
        rankedPanel.setMinWidth(320);
        VBox.setVgrow(table, Priority.ALWAYS);
        VBox chartPanel = new VBox(10, MlTrackApp.heading("Scores by experiment", "panel-title"), chartScroll);
        chartPanel.getStyleClass().add("panel");
        chartPanel.setMinWidth(330);
        VBox.setVgrow(chartScroll, Priority.ALWAYS);
        SplitPane results = new SplitPane(rankedPanel, chartPanel);
        results.setOrientation(Orientation.HORIZONTAL);
        results.setDividerPositions(0.43);
        VBox.setVgrow(results, Priority.ALWAYS);
        status.setWrapText(true);
        status.getStyleClass().add("status-text");
        repeats.setWrapText(true);
        repeats.getStyleClass().add("repeat-note");
        VBox summary = new VBox(5, status, repeats);
        getChildren().addAll(MlTrackApp.toolbar(MlTrackApp.heading("Compare trials", "page-title"), export),
                filters, summary, results);
    }

    void refresh() {
        if (isDisabled()) return;
        try {
            String metricName = metric.getText().strip();
            String datasetId = dataset.getText().strip();
            if (metricName.isEmpty()) throw new IllegalArgumentException("Enter a metric name.");
            List<ExperimentTracker.ScoredRun> ranked =
                    tracker.compareTrials(datasetId, metricName, scoreCutoff(), higherIsBetter());
            showResults(ranked, metricName);
            if (ranked.isEmpty()) {
                status.setText("No runs matched with a valid " + metricName + " score.");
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

    private void exportResults() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export ranked results");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV files", "*.csv"));
        chooser.setInitialFileName("ranked-results.csv");
        File destination = chooser.showSaveDialog(getScene().getWindow());
        if (destination == null) return;
        try {
            ComparisonCsv.save(destination.toPath(), scoreAxis.getLabel(), table.getItems());
            status.setText("Exported " + table.getItems().size() + " runs to " + destination.getAbsolutePath());
        } catch (FileAlreadyExistsException error) {
            status.setText("Choose a new filename. The selected file already exists.");
        } catch (IOException error) {
            status.setText("Could not export the results: " + error.getMessage());
        }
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

    private void showResults(List<ExperimentTracker.ScoredRun> ranked, String metricName) {
        List<List<Integer>> repeated = tracker.repeatedConfigurations(ranked);
        repeatLabels.clear();
        for (int group = 0; group < repeated.size(); group++) {
            String label = repeatLabel(group);
            for (int id : repeated.get(group)) {
                repeatLabels.put(id, label);
            }
        }
        table.getItems().setAll(ranked);
        String groups = repeated.stream().map(List::toString).collect(Collectors.joining(", "));
        repeats.setText(groups.isEmpty() ? "" : "Repeated configurations: " + groups);
        repeats.setManaged(!groups.isEmpty());
        repeats.setVisible(!groups.isEmpty());

        scoreAxis.setLabel(metricName);
        chart.getData().clear();
        // Let the axis lay out labels from the new series in ranking order.
        runAxis.invalidateRange(List.of());
        chart.setVisible(!ranked.isEmpty());
        chart.setMinHeight(Math.max(220, 26.0 * ranked.size() + 65));
        if (ranked.isEmpty()) return;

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
    }

    private static String repeatLabel(int index) {
        StringBuilder letters = new StringBuilder();
        for (int value = index + 1; value > 0; value = (value - 1) / 26) {
            letters.append((char) ('A' + (value - 1) % 26));
        }
        return "Repeat " + letters.reverse();
    }
}
