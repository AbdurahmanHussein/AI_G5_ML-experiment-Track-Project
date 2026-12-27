package mltrack.gui;

import com.sun.javafx.application.ParametersImpl;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.LineChart;
import javafx.scene.control.*;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import javax.imageio.ImageIO;
import java.util.List;
import mltrack.core.ExperimentTracker;
import mltrack.model.DecisionTree;
import mltrack.model.NeuralNetwork;
import mltrack.storage.SqliteArchive;

public class SafeImportGuiVerify extends Application {
    private Stage stage;
    private Path database, output, sourceRoot;
    private SqliteArchive archive;
    private MlTrackApp app;
    private Throwable asyncFailure;

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    @Override public void start(Stage stage) {
        this.stage=stage;
        try {
            var raw = getParameters().getRaw();
            sourceRoot=Path.of(raw.get(0)); output=Path.of(raw.get(1));
            var scratch=Files.createTempDirectory(output, "actual-gui-");
            database=scratch.resolve("isolated.sqlite");
            archive=new SqliteArchive(database);
            archive.importCsv(sourceRoot.resolve("examples/model-examples.csv"), new ExperimentTracker());
            app=new MlTrackApp();
            ParametersImpl.registerParameters(app,new ParametersImpl(List.of(database.toString())));
            app.start(stage);
            later(this::exercise);
        } catch (Throwable error) { fail(error); }
    }

    private void exercise() throws Exception {
        require(stage.getScene().getRoot().lookup(".brand-ethiopic") instanceof Label wordmark
                && wordmark.getText().equals("\u121b\u1208"), "changed wordmark");
        verifyCount(2);
        // Choosing examples and canceling preview must not modify any experiment.
        load("Decision Tree examples","Cancel",null);
        verifyCount(2);
        require(!Files.exists(database.resolveSibling("backups")), "cancel unexpectedly backed up");
        load("Decision Tree examples","Keep and import",null);
        verifyCount(17);
        load("All examples","Keep and import",null);
        verifyCount(32);
        load("All examples","Keep and import",null);
        verifyCount(32);
        load("Neural Network examples","Back up and replace","Cancel");
        verifyCount(32);
        require(!Files.exists(database.resolveSibling("backups")), "cancel replacement unexpectedly backed up");
        load("Neural Network examples","Back up and replace","Back up and replace all");
        verifyCount(15);
        var data=new ExperimentTracker(); archive.load(data);
        require(data.getAll().stream().allMatch(e->e.getModel() instanceof NeuralNetwork),"wrong selected model");
        try(var backups=Files.list(database.resolveSibling("backups"))) {
            var backup=backups.findFirst().orElseThrow();
            var restored=new ExperimentTracker();
            new SqliteArchive(database.resolveSibling("restore-check.sqlite")).importCsv(backup,restored);
            require(restored.getAll().size()==32,"backup restore lost data");
        }
        load("Decision Tree examples","Keep and import",null);
        verifyCount(30);
        require(stage.getScene().getRoot().lookup(".brand-ethiopic") instanceof Label l
                && l.getParent().getAccessibleText().equals("\u121b\u1208Track"), "changed accessible wordmark");
        snapshot(stage.getScene(),"rc3-30-experiments.png");
        var tabs=(TabPane)stage.getScene().getRoot().lookup(".tab-pane");
        tabs.getSelectionModel().select(1);
        later(this::compare);
    }

    @SuppressWarnings("unchecked")
    private void compare() throws Exception {
        var root=stage.getScene().getRoot();root.applyCss();root.layout();
        var dataset=(ComboBox<String>)root.lookupAll(".combo-box").stream().filter(n->"Dataset ID".equals(n.getAccessibleText())).findFirst().orElseThrow();
        var metric=(ComboBox<String>)root.lookupAll(".combo-box").stream().filter(n->"Metric".equals(n.getAccessibleText())).findFirst().orElseThrow();
        require(dataset.getItems().equals(List.of("","IRIS","WINE")),"dataset choices: "+dataset.getItems());
        require(metric.getItems().containsAll(List.of("accuracy","loss")),"metric choices: "+metric.getItems());
        dataset.getSelectionModel().select("WINE"); metric.getSelectionModel().select("accuracy");
        click(root,"Compare");
        later(()->{
            require(root.lookupAll(".table-view").stream().anyMatch(n->n instanceof TableView<?> table && table.getParent() instanceof PagedTable<?> pages && pages.totalRows()==14),"Wine dropdown filtering failed");
            var chart=(BarChart<?,?>)root.lookupAll(".chart").stream().filter(n->n instanceof BarChart).findFirst().orElseThrow();
            require(chart.getData().getFirst().getData().size()==14,"14 bars not rendered");
            snapshot(stage.getScene(),"rc3-wine-dropdowns.png");
            dataset.getSelectionModel().select("IRIS");metric.getSelectionModel().select("loss");
            var order=(ComboBox<String>)root.lookupAll(".combo-box").stream().filter(n->n instanceof ComboBox<?> box && box.getItems().contains("Lower is better")).findFirst().orElseThrow();
            order.getSelectionModel().select("Lower is better");
            click(root,"Compare");
            later(()->{
                require(root.lookupAll(".table-view").stream().anyMatch(n->n instanceof TableView<?> t && t.getParent() instanceof PagedTable<?> pages && pages.totalRows()==16),"Iris dropdown filtering failed");
                click(root,"Jump to chart");
                later(()->{
                    var line=(LineChart<?,?>)root.lookupAll(".chart").stream().filter(n->n instanceof LineChart).findFirst().orElseThrow();
                    require(chart.getData().getFirst().getData().size()==16 && line.getData().getFirst().getData().size()==16,"Iris graph series wrong");
                    require(chart.getData().getFirst().getData().stream().allMatch(d->d.getNode()!=null && d.getNode().getBoundsInLocal().getHeight()>0),"Iris bar layout failure");
                    snapshot(stage.getScene(),"rc3-iris-measured-charts.png");
                    System.out.println("GUI PASS: selection cancellation, append by model, all, duplicate skip, replacement cancellation, backup/replace/restore, 30 records, exact wordmark, dynamic dropdowns and measured charts.");
                    app.stop();stage.close();Platform.exit();
                });
            });
        });
    }

    private void load(String selection, String action, String confirm) throws Exception {
        later(()->{
            var pane=activeDialog();
            if(selection.equals("All examples")) snapshot(pane.getScene(),"rc3-example-selection.png");
            @SuppressWarnings("unchecked") var combo=(ComboBox<String>)pane.lookup(".combo-box");
            combo.getSelectionModel().select(selection);
            require(selection.equals(combo.getValue()),"could not select model type");
            later(()->{
                var preview=activeDialog();
                require(preview.getContentText().contains("Incoming experiments:") && preview.getContentText().contains("Currently saved:"),"missing counts preview");
                if(action.equals("Back up and replace")) {
                    snapshot(preview.getScene(),"rc3-import-preview.png");
                    later(()->{
                        var second=activeDialog();
                        require(second.getHeaderText().contains("Replace every saved"),"missing destructive confirmation");
                        click(second,confirm);
                    });
                }
                click(preview,action);
            });
            ((Button)pane.lookupButton(ButtonType.OK)).fire();
        });
        click(stage.getScene().getRoot(),"Load examples");
        if(asyncFailure!=null) throw new AssertionError(asyncFailure);
    }

    private DialogPane activeDialog() {
        return Window.getWindows().stream().filter(w->w!=stage && w.isShowing()
                && w.getScene()!=null && w.getScene().getRoot() instanceof DialogPane)
                .map(w->(DialogPane)w.getScene().getRoot()).findFirst().orElseThrow();
    }

    private static void click(Parent root,String text) {
        var button=root.lookupAll(".button").stream().filter(n->n instanceof Button b && b.getText().equals(text)).map(n->(Button)n).findFirst().orElseThrow(()->new IllegalStateException("Button not found "+text));
        require(!button.isDisabled(),"Disabled button: "+text);button.fire();
    }

    private void verifyCount(int expected) throws Exception {
        var tracker=new ExperimentTracker();archive.load(tracker);
        require(tracker.getAll().size()==expected,"Expected "+expected+" records, saw "+tracker.getAll().size());
        require(stage.getScene().getRoot().lookupAll(".table-view").stream().anyMatch(n->n instanceof TableView<?> t && t.getParent() instanceof PagedTable<?> pages && pages.totalRows()==expected),"saved table not refreshed");
    }

    private void later(Throwing action) {
        var wait=new PauseTransition(Duration.millis(500));
        wait.setOnFinished(e->Platform.runLater(()->{try{action.run();}catch(Throwable error){fail(error);}}));
        wait.play();
    }
    @FunctionalInterface private interface Throwing { void run() throws Exception; }

    private void snapshot(Scene scene,String name) throws Exception {
        var img=scene.snapshot(null);var buf=new BufferedImage((int)img.getWidth(),(int)img.getHeight(),BufferedImage.TYPE_INT_ARGB);
        var pixels=img.getPixelReader();
        for(int y=0;y<buf.getHeight();y++)for(int x=0;x<buf.getWidth();x++)buf.setRGB(x,y,pixels.getArgb(x,y));
        ImageIO.write(buf,"png",output.resolve(name).toFile());
    }

    private void fail(Throwable error) {
        asyncFailure=error;error.printStackTrace();System.exit(1);
    }

    public static void main(String[] args){launch(args);}
}