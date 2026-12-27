package mltrack.gui;

import java.util.ArrayList;
import java.util.List;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * A table with exactly one small page of visible records.
 * There is no nested vertical navigation: the page controls access all records.
 * Any previous selection is cleared before another page becomes visible.
 */
final class PagedTable<R> extends VBox {
    static final int PAGE_SIZE = 8;
    private final TableView<R> table;
    private final List<R> allRows = new ArrayList<>();
    private final Label range = MlTrackApp.heading("", "status-text");
    private final Button previous = new Button("Previous");
    private final Button next = new Button("Next");
    private int page;

    PagedTable(TableView<R> table) {
        super(8);
        this.table = table;
        table.getStyleClass().add("paged-table");
        table.setFixedCellSize(33);
        previous.setAccessibleText("Previous table page");
        next.setAccessibleText("Next table page");
        previous.setOnAction(event -> { if (page > 0) { page--; render(); } });
        next.setOnAction(event -> { if (page + 1 < pageCount()) { page++; render(); } });
        var controls = new HBox(8, range, previous, next);
        controls.setAlignment(Pos.CENTER_LEFT);
        range.setWrapText(true);
        range.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(range, Priority.ALWAYS);
        getChildren().setAll(controls, table);
        // Header sorting must cover the complete list, never just the visible page.
        table.setSortPolicy(ignored -> {
            sortAll();
            page = 0;
            render();
            return true;
        });
        render();
    }

    void setRows(List<R> rows) {
        allRows.clear();
        allRows.addAll(rows);
        sortAll();
        page = 0;
        render();
    }

    void showRow(R row) {
        int index = allRows.indexOf(row);
        if (index < 0) return;
        page = index / PAGE_SIZE;
        render();
        table.getSelectionModel().select(row);
    }

    int totalRows() { return allRows.size(); }

    private void sortAll() {
        if (table.getComparator() != null) allRows.sort(table.getComparator());
    }

    private int pageCount() {
        return Math.max(1, (allRows.size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    private void render() {
        table.getSelectionModel().clearSelection();
        int from = page * PAGE_SIZE;
        int to = Math.min(allRows.size(), from + PAGE_SIZE);
        table.getItems().setAll(allRows.subList(from, to));
        table.getSelectionModel().clearSelection();
        // Header + actual rows + breathing room. All rows fit even with scaled fonts.
        double height = 58 + table.getFixedCellSize() * Math.max(1, to - from);
        table.setMinHeight(height);
        table.setPrefHeight(height);
        table.setMaxHeight(height);
        range.setText(allRows.isEmpty() ? "0 records"
                : "Showing " + (from + 1) + "–" + to + " of " + allRows.size()
                + "  •  Page " + (page + 1) + " of " + pageCount());
        range.setAccessibleText(range.getText());
        previous.setDisable(page == 0);
        next.setDisable(page + 1 >= pageCount());
    }
}