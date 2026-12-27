package mltrack.gui;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.ComboBoxBase;
import javafx.scene.input.ScrollEvent;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.Region;
import javafx.scene.transform.Scale;

final class ZoomablePage extends ScrollPane {
    private final Region page;
    private final Scale scale = new Scale(1, 1);

    ZoomablePage(Region page) {
        this.page = page;
        Group scaled = new Group(page);
        scaled.getTransforms().add(scale);
        // ScrollPane measures layout bounds, so wrap the transformed group.
        setContent(new Group(scaled));
        page.setMinWidth(Region.USE_PREF_SIZE);
        page.setMaxWidth(Region.USE_PREF_SIZE);
        setHbarPolicy(ScrollBarPolicy.AS_NEEDED);
        getStyleClass().add("page-scroll");
        viewportBoundsProperty().addListener((observable, previous, bounds) -> {
            if (Math.abs(bounds.getWidth() - previous.getWidth()) > 0.5) resizePage();
        });
    }

    void setZoom(int percent) {
        double factor = percent / 100.0;
        scale.setX(factor);
        scale.setY(factor);
        resizePage();
        if (percent <= 100) setHvalue(0);
    }

    void scrollTo(Node section) {
        getScene().getRoot().layout();
        double scrollable = getContent().getLayoutBounds().getHeight() - getViewportBounds().getHeight();
        if (scrollable > 0) {
            // Resolve descendant coordinates relative to the actual page, so a
            // direct jump to a nested plot remains accurate after stacking/zoom.
            var bounds = page.sceneToLocal(section.localToScene(section.getBoundsInLocal()));
            setVvalue(Math.clamp(bounds.getMinY() * scale.getY() / scrollable, 0.0, 1.0));
        }
    }

    // One vertical scroll owner for the entire saved/compare page, not separate
    // child handoff rules. The tables are paginated and all rows on a page fit.
    // Capture vertical wheel/trackpad gestures BEFORE any nested skin or chart.
    // Pure horizontal gestures and Shift+wheel can still pan the line chart.
    void enablePageScrollOwner() {
        addEventFilter(ScrollEvent.SCROLL, event -> {
            if (event.isShiftDown() || event.isControlDown() || event.isMetaDown()) return;
            double dy = event.getDeltaY();
            if (dy == 0) {
                double text = event.getTextDeltaY();
                dy = switch (event.getTextDeltaYUnits()) {
                    case LINES -> text * 32;
                    case PAGES -> text * getViewportBounds().getHeight();
                    default -> 0;
                };
            }
            if (dy == 0 || !Double.isFinite(dy)) return;
            scrollPixels(-dy);
            event.consume();
        });
        addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.isControlDown() || event.isAltDown() || event.isMetaDown() || event.isShiftDown()) return;
            // Do not steal editing or combo-box navigation keys.
            var focus = getScene() == null ? null : getScene().getFocusOwner();
            for (Node node = focus; node != null && node != this; node = node.getParent()) {
                if (node instanceof TextInputControl || node instanceof ComboBoxBase<?>) return;
            }
            if (event.getCode() == KeyCode.PAGE_DOWN || event.getCode() == KeyCode.PAGE_UP) {
                double direction = event.getCode() == KeyCode.PAGE_DOWN ? 1 : -1;
                scrollPixels(direction * getViewportBounds().getHeight() * 0.85);
                event.consume();
            }
        });
    }

    void movePage(int direction) {
        scrollPixels(direction * getViewportBounds().getHeight() * 0.85);
    }

    private void scrollPixels(double delta) {
        double pixels = getContent().getLayoutBounds().getHeight() - getViewportBounds().getHeight();
        if (pixels > 0) {
            double interval = getVmax() - getVmin();
            setVvalue(Math.clamp(getVvalue() + delta * interval / pixels, getVmin(), getVmax()));
        }
    }

    private void resizePage() {
        double width = getViewportBounds().getWidth();
        if (width <= 0) return;
        // At high zoom in a small window, keep the controls usable and scroll sideways.
        double minimum = Math.min(width, 800);
        page.setPrefWidth(Math.max(minimum, Math.floor(width / scale.getX())));
    }
}
