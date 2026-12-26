package mltrack.gui;

import mltrack.model.Experiment;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

final class RunDetails extends VBox {
    RunDetails() {
        super(10);
        getStyleClass().addAll("panel", "run-details");
        show(null);
    }

    void show(Experiment run) {
        if (run == null) {
            getChildren().setAll(MlTrackApp.heading("Run details", "panel-title"),
                    MlTrackApp.heading("Select a saved run to see its settings and scores.", "status-text"));
            return;
        }

        Label title = MlTrackApp.heading(run.getName(), "panel-title");
        title.setWrapText(true);
        var dataset = run.getDataset();
        GridPane metadata = columns(33, 34, 33);
        metadata.add(section("Model", valueLabel(run.getModel().getSummary())), 0, 0);
        metadata.add(section("Dataset", valueLabel(dataset == null ? "No dataset linked"
                : dataset.getName() + " (" + dataset.getId() + ")")), 1, 0);
        metadata.add(section("Date", valueLabel(run.getDate())), 2, 0);

        GridPane parameters = columns(67, 33);
        for (var parameter : run.getParameters()) {
            addValue(parameters, parameter.getName(), parameter.getValue());
        }
        GridPane results = columns(67, 33);
        for (var result : run.getResults()) {
            addValue(results, result.getMetricName(), result.getValue());
        }
        GridPane metrics = columns(50, 50);
        metrics.add(section("Parameters", parameters.getChildren().isEmpty()
                ? MlTrackApp.heading("No parameters recorded.", "status-text") : parameters), 0, 0);
        metrics.add(section("Results", results.getChildren().isEmpty()
                ? MlTrackApp.heading("No results recorded.", "status-text") : results), 1, 0);

        getChildren().setAll(new VBox(2, title, MlTrackApp.heading("Run #" + run.getId(), "status-text")),
                metadata, metrics);
    }

    private static GridPane columns(double... percentages) {
        GridPane layout = new GridPane();
        layout.setHgap(10);
        layout.setVgap(5);
        for (double percentage : percentages) {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(percentage);
            column.setHgrow(Priority.ALWAYS);
            layout.getColumnConstraints().add(column);
        }
        return layout;
    }

    private static VBox section(String title, javafx.scene.Node content) {
        VBox box = new VBox(6, MlTrackApp.heading(title, "field-title"), content);
        box.getStyleClass().add("detail-section");
        return box;
    }

    private static void addValue(GridPane grid, String name, double value) {
        String number = Double.toString(value);
        if (number.endsWith(".0")) number = number.substring(0, number.length() - 2);
        Label amount = valueLabel(number);
        amount.setMaxWidth(Double.MAX_VALUE);
        amount.setAlignment(Pos.CENTER_RIGHT);
        grid.addRow(grid.getRowCount(), valueLabel(name), amount);
    }

    private static Label valueLabel(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.setMinWidth(0);
        return label;
    }
}
