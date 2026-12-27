package mltrack.gui;
import javafx.application.*;
import javafx.stage.*;
import javafx.scene.*;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.animation.*;
import javafx.util.Duration;
import java.nio.file.*;
import java.lang.reflect.*;
import java.util.*;
import mltrack.core.ExperimentTracker;
import mltrack.model.*;
import mltrack.storage.SqliteArchive;
public class RC4ChartScaleVerify extends Application {
    private TrialComparisonPane pane;
    private ExperimentTracker tracker;
    private Stage stage;
    private int step;
    private List<Experiment> records;
    private final int[] counts={1,2,8,15,30,38,60,60,14,0};
    private double previousBarHeight;
    public void start(Stage stage) {
       try {
         this.stage=stage;
         Path output=Path.of(getParameters().getRaw().get(0));
         Path dir=Files.createTempDirectory(output,"scale-");
         var archive=new SqliteArchive(dir.resolve("isolated.sqlite"));tracker=new ExperimentTracker();
         var plan=archive.prepareExamples(true,true);
         archive.applyImport(plan,archive.previewImport(plan,tracker),false,tracker);
         records=new ArrayList<>(tracker.getAll());records.sort(Comparator.comparingInt(Experiment::getId));
         for(int i=0;i<30;i++){
             var e=new Experiment(2001+i,"Disposable score "+i,new DecisionTree("Test",2),"2026-12-28");
             e.setDataset(new Dataset("TEST","Disposable test dataset"));
             e.addResult(new EvaluationResult("accuracy",0.22+i*0.02));
             e.addResult(new EvaluationResult("loss",0.5+i*0.13));records.add(e);
         }
         tracker=new ExperimentTracker();tracker.addExperiment(records.getFirst());
         pane=new TrialComparisonPane(tracker);
         VBox root=new VBox(pane.page());VBox.setVgrow(pane.page(),Priority.ALWAYS);root.getStyleClass().add("mltrack");
         Scene scene=new Scene(root,1260,650);
         var css=MlTrackApp.class.getResource("sit.css");if(css!=null)scene.getStylesheets().add(css.toExternalForm());
         stage.setScene(scene);stage.setWidth(1280);stage.setHeight(720);stage.setTitle("MLTrack isolated RC4 chart scaling test");stage.show();
         pane.refresh();later();
       }catch(Throwable t){fail(t);}
    }
    private Object field(String name)throws Exception{var f=TrialComparisonPane.class.getDeclaredField(name);f.setAccessible(true);return f.get(pane);}
    private TextField tf(String n)throws Exception{return (TextField)field(n);}
    private void later(){var wait=new PauseTransition(Duration.millis(600));wait.setOnFinished(e->Platform.runLater(this::verify));wait.play();}
    private void setCount(int n)throws Exception{
       var fresh=new ExperimentTracker();for(int i=0;i<n;i++)fresh.addExperiment(records.get(i));
       tracker.replaceWith(fresh);pane.refresh();
    }
    private void verify(){
       try{
         pane.page().setVvalue(1);stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
         var chart=(BarChart<Number,String>)field("chart");var line=(LineChart<String,Number>)field("scoreLine");
         var pair=(GridPane)field("chartPair");var table=(TableView<?>)field("table");
         var viewport=(ScrollPane)field("chartViewport");var lineViewport=(ScrollPane)field("lineViewport");
         var barSection=(VBox)field("barSection");var lineSection=(VBox)field("lineSection");
         var axis=(NumberAxis)chart.getXAxis();var cat=(CategoryAxis)chart.getYAxis();
         var lineCat=(CategoryAxis)line.getXAxis();var lineAxis=(NumberAxis)line.getYAxis();
         int expected=counts[step];
         check(table.getParent() instanceof PagedTable<?> pager && pager.totalRows()==expected && table.getItems().size()==Math.min(8,expected),"ranked tables total/page count");
         if(expected>0){
           var bars=chart.getData().getFirst().getData();var points=line.getData().getFirst().getData();
           check(bars.size()==expected&&points.size()==expected,"series count");
           check(cat.getCategories().size()==expected&&lineCat.getCategories().size()==expected,"category count");
           double max=bars.stream().mapToDouble(b->b.getXValue().doubleValue()).max().orElseThrow();
           check(axis.getUpperBound()>=max&&lineAxis.getUpperBound()>=max,"axis max "+max);
           double previous=Double.POSITIVE_INFINITY;
           for(int i=0;i<bars.size();i++){
             var bar=bars.get(i);var point=points.get(bars.size()-1-i);var b=bar.getNode().getBoundsInParent();
             check(bar.getYValue().equals(point.getXValue()),"same IDs");
             check(bar.getXValue().doubleValue()==point.getYValue().doubleValue(),"same score");
             check(b.getHeight()>0 && b.getWidth()>0 && b.getMinY()<previous,"bar layout "+i+" "+b);
             previous=b.getMinY();
           }
           if(step<=6){check(barSection.getPrefHeight()>=previousBarHeight,"bar height unexpectedly shrank");previousBarHeight=barSection.getPrefHeight();}
           if(expected>10){
             check(GridPane.getRowIndex(lineViewport)==1,"large charts not stacked");
             check(lineSection.getWidth()>=104+expected*42-1,"line width below adaptive target");
           }else{check(GridPane.getRowIndex(lineViewport)==0,"small charts side-by-side");}
           long labels=lineCat.getTickMarks().stream().filter(t->t.isTextVisible()).count();
           System.out.printf(Locale.ROOT,
                    "STEP %d PASS: %d rows/bars/points; bar height %.1f gap %.1f; line height %.1f width %.1f labels %d; axis %.3f..%.3f; stack row %d; line overflow %s; chart zoom %s%n",
                    step,expected,barSection.getHeight(),chart.getCategoryGap(),lineSection.getHeight(),lineSection.getWidth(),labels,axis.getLowerBound(),axis.getUpperBound(),GridPane.getRowIndex(lineViewport),lineViewport.getHbarPolicy(),viewport.getHbarPolicy());
         }else{
           check(!chart.isVisible()&&chart.getData().isEmpty()&&line.getData().isEmpty(),"stale chart");
           System.out.println("STEP "+step+" PASS: empty filtered results clear charts and table");
         }
         step++;
         switch(step){
           case 1,2,3,4,5->setCount(counts[step]);
           case 6->{tf("metric").setText("loss");((ComboBox<?>)field("order")).getSelectionModel().select(1);setCount(60);}
           case 7->{pane.zoomChart(100);stage.setWidth(850);}
           case 8->{pane.zoomChart(0);stage.setWidth(1280);tf("dataset").setText("WINE");tf("metric").setText("accuracy");((ComboBox<?>)field("order")).getSelectionModel().select(0);pane.refresh();}
           case 9->{tf("dataset").setText("ABSENT");pane.refresh();}
           default->{stage.close();Platform.exit();return;}
         }
         later();
       }catch(Throwable t){fail(t);}
    }
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void fail(Throwable t){t.printStackTrace();System.exit(1);}
    public static void main(String[] a){launch(a);}
}