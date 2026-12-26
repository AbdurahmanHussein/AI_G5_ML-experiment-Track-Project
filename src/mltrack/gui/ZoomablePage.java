package mltrack.gui;

import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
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
        viewportBoundsProperty().addListener((observable, previous, bounds) -> resizePage());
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
        if (scrollable > 0) setVvalue(Math.clamp(section.getLayoutY() * scale.getY() / scrollable, 0.0, 1.0));
    }

    private void resizePage() {
        double width = getViewportBounds().getWidth();
        if (width <= 0) return;
        // At high zoom in a small window, keep the controls usable and scroll sideways.
        double minimum = Math.min(width, 800);
        page.setPrefWidth(Math.max(minimum, Math.floor(width / scale.getX())));
    }
}
