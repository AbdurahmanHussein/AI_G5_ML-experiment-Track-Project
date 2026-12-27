package mltrack.gui;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.animation.PauseTransition;
import javafx.css.PseudoClass;
import javafx.scene.Scene;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ComboBox;
import javafx.scene.control.CheckBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;
import mltrack.core.ExperimentTracker;
import mltrack.storage.ExperimentCsv;
import java.nio.file.Path;
import java.nio.file.Files;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

public class CrossPcChartVerify extends Application {
 private Stage stage; private TrialComparisonPane pane; private ExperimentTracker tracker;
 private int phase=0; private Path root; private String label;
 private final AtomicInteger errors=new AtomicInteger();
 private final List<List<Integer>> ids = List.of(
  List.of(305,302,301,303,307,306), List.of(305,302,301,303,307,306),
  List.of(305,402,302,401,301,303,307,306),List.of(402,302,401,301,303,307),
  List.of(402,302,401,303),List.of(),List.of(402,302,401,301,303,307),
  List.of(402,302,301,303),List.of(402,302,401,301,303,307));
 @Override public void start(Stage stage) throws Exception {
  Thread.currentThread().setUncaughtExceptionHandler((thread,error)->{errors.incrementAndGet();error.printStackTrace();});
  this.stage=stage; root=Path.of(getParameters().getRaw().get(0));label=getParameters().getRaw().get(1);
  Files.createDirectories(root.resolve("out/cross-pc-chart-probe"));
  tracker=new ExperimentTracker();
  new ExperimentCsv(root.resolve("examples/comparison-runs.csv")).load(tracker);
  pane=new TrialComparisonPane(tracker);
  TabPane tabs=new TabPane(new Tab("Experiments",new VBox()),new Tab("Compare trials",pane.page()));
  tabs.getTabs().get(1).setOnSelectionChanged(e->{if(tabs.getTabs().get(1).isSelected())pane.refreshOnSelection();});
  VBox box=new VBox(tabs);VBox.setVgrow(tabs,javafx.scene.layout.Priority.ALWAYS);box.getStyleClass().add("mltrack");
  Scene scene=new Scene(box,1260,650);
  var css=MlTrackApp.class.getResource("sit.css");if(css!=null)scene.getStylesheets().add(css.toExternalForm());
  stage.setTitle("MLTrack isolated correction test");stage.setScene(scene);stage.show();tabs.getSelectionModel().select(1);after();
 }
 private Object field(String name)throws Exception{Field f=TrialComparisonPane.class.getDeclaredField(name);f.setAccessible(true);return f.get(pane);}
 private TextField tf(String n)throws Exception{return (TextField)field(n);}
 private void after(){var timer=new PauseTransition(Duration.millis(800));timer.setOnFinished(e->verify());timer.play();}
 private void verify(){
  try {
   var c=(BarChart<Number,String>)field("chart");var x=(NumberAxis)c.getXAxis();var y=(CategoryAxis)c.getYAxis();
   var l=(LineChart<String,Number>)field("scoreLine");
   pane.page().setVvalue(1);stage.getScene().getRoot().applyCss();stage.getScene().getRoot().layout();
   var expected=ids.get(phase);
   if(errors.get()!=0)throw new AssertionError("JavaFX uncaught errors "+errors);
   if(expected.isEmpty()){
    if(c.isVisible() || !c.getData().isEmpty() || !l.getData().isEmpty() || !y.getCategories().isEmpty())throw new AssertionError("Empty result stale chart");
   } else{
    if(!c.isVisible() || c.getData().size()!=1 || l.getData().size()!=1)throw new AssertionError("chart absent");
    var ranks=expected.reversed().stream().map(i->"#"+i).toList();
    if(!y.getCategories().equals(ranks))throw new AssertionError("Category order "+y.getCategories()+" != "+ranks);
    var bars=c.getData().getFirst().getData();var points=l.getData().getFirst().getData();
    if(bars.size()!=expected.size()||points.size()!=expected.size())throw new AssertionError("series count mismatch");
    double pos=Double.POSITIVE_INFINITY;
    for(int i=0;i<bars.size();i++){
     var bar=bars.get(i);var point=points.get(bars.size()-1-i);var b=bar.getNode().getBoundsInParent();
     if(!bar.getYValue().equals(ranks.get(i))||!point.getXValue().equals(bar.getYValue())||point.getYValue().doubleValue()!=bar.getXValue().doubleValue())throw new AssertionError("series mismatch at "+i);
     if(b.getWidth()<1||b.getHeight()<1||!(b.getMinY()<pos))throw new AssertionError("Invisible/misordered bar "+bar.getYValue()+" "+b);
     pos=b.getMinY();
     var symbol=(javafx.scene.layout.Region)point.getNode();
     if(symbol.getWidth()<5 || symbol.getHeight()<5 || !symbol.isVisible())throw new AssertionError("Invisible line marker "+point.getXValue());
    }
    if(x.getUpperBound()>1.5||x.getUpperBound()<bars.stream().mapToDouble(b->b.getXValue().doubleValue()).max().orElseThrow())throw new AssertionError("Unexpected score axis "+x.getUpperBound());
   }
   System.out.println(label+" phase "+phase+" PASS: "+expected+" bars="+(expected.isEmpty()?0:c.getData().getFirst().getData().size())+" axis="+x.getLowerBound()+".."+x.getUpperBound());
   if(phase==0||phase==2||phase==3||phase==4||phase==6||phase==7){
    var img=stage.getScene().snapshot(null);BufferedImage bi=new BufferedImage((int)img.getWidth(),(int)img.getHeight(),BufferedImage.TYPE_INT_ARGB);
    var pr=img.getPixelReader();for(int yy=0;yy<bi.getHeight();yy++)for(int xx=0;xx<bi.getWidth();xx++)bi.setRGB(xx,yy,pr.getArgb(xx,yy));
    ImageIO.write(bi,"png",root.resolve("out/cross-pc-chart-probe/"+label+"-"+phase+".png").toFile());
   }
   phase++;
   switch(phase){
    case 1 -> pane.page().setZoom(75);
    case 2 -> {new ExperimentCsv(root.resolve("examples/model-examples.csv")).load(tracker);pane.refresh();}
    case 3 -> {tf("dataset").setText("IRIS");pane.refresh();}
    case 4 -> {tf("metric").setText("loss");((ComboBox<?>)field("order")).getSelectionModel().select(1);tf("cutoff").setText("0.22");pane.refresh();}
    case 5 -> {tf("dataset").setText("ABSENT");pane.refresh();}
    case 6 -> {tf("dataset").setText("IRIS");tf("metric").setText("accuracy");tf("cutoff").clear();((ComboBox<?>)field("order")).getSelectionModel().select(0);pane.page().setZoom(100);stage.getScene().getRoot().pseudoClassStateChanged(PseudoClass.getPseudoClass("dark-mode"),true);pane.refresh();}
    case 7 -> {((CheckBox)field("repeatsOnly")).setSelected(true);pane.refresh();pane.zoomChart(25);}
    case 8 -> {((CheckBox)field("repeatsOnly")).setSelected(false);pane.refresh();pane.zoomChart(0);}
    default -> {stage.close();Platform.exit();return;}
   }
   after();
  } catch(Throwable t){t.printStackTrace();stage.close();Platform.exit();System.exit(1);}
 }
 public static void main(String[] args){launch(args);}
}
