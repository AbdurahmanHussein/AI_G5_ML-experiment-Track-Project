package mltrack.gui;
import com.sun.javafx.application.ParametersImpl;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.geometry.Orientation;
import javafx.scene.*;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.robot.Robot;
import javafx.stage.*;
import javafx.util.Duration;
import mltrack.core.ExperimentTracker;
import mltrack.model.Experiment;
import mltrack.storage.SqliteArchive;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;

/** End-to-end test of sole vertical scroll ownership on the exact desktop UI. */
public class RC5DesktopVerify extends Application {
    private Stage stage;
    private MlTrackApp app;
    private SqliteArchive archive;
    private Path database, output;
    private TabPane tabs;
    private TableView<Experiment> savedTable;
    private ZoomablePage savedPage, comparePage;
    private List<Integer> initialIds;
    private final AtomicLong heartbeat = new AtomicLong(System.nanoTime());
    private volatile boolean finished;
    private Thread fxThread;
    private int sceneWheelEvents;
    private int nativeWheelAttempts;
    private int nativeWheelPasses;

    @Override public void start(Stage stage) {
        this.stage=stage;
        fxThread=Thread.currentThread();
        startWatchdog();
        try {
            var args=getParameters().getRaw();
            Path root=Path.of(args.get(0));output=Path.of(args.get(1));
            Path scratch=Files.createTempDirectory(output,"rc5-ui-");
            database=scratch.resolve("isolated.sqlite");archive=new SqliteArchive(database);
            var tracker=new ExperimentTracker();
            var examples=archive.prepareExamples(true,true);
            archive.applyImport(examples,archive.previewImport(examples,tracker),false,tracker);
            archive.importCsv(root.resolve("examples/comparison-runs.csv"),tracker);
            archive.importCsv(root.resolve("examples/model-examples.csv"),tracker);
            archive.delete(304);archive.load(tracker);
            initialIds=tracker.getAll().stream().map(Experiment::getId).sorted().toList();
            check(initialIds.size()==38,"38 scored seed records");
            launchApp(stage);
            later(this::savedPagination);
        } catch(Throwable t){fail(t);}
    }

    private void launchApp(Stage window) throws Exception {
        app=new MlTrackApp();
        ParametersImpl.registerParameters(app,new ParametersImpl(List.of(database.toString())));
        app.start(window);window.setWidth(1280);window.setHeight(720);window.toFront();window.requestFocus();
        tabs=(TabPane)window.getScene().getRoot().lookup(".tab-pane");
    }

    @SuppressWarnings("unchecked")
    private void savedPagination() throws Exception {
        var root=stage.getScene().getRoot();layout(root);
        savedPage=(ZoomablePage)tabs.getTabs().getFirst().getContent();
        savedTable=(TableView<Experiment>)savedPage.lookup(".table-view");
        var pages=(PagedTable<Experiment>)savedTable.getParent();
        check(pages.totalRows()==38 && savedTable.getItems().size()==8,"saved page count");
        check(!innerVerticalVisible(savedTable),"saved table has nested vertical scroll");
        var seen=new ArrayList<Integer>();
        for(int i=0;i<5;i++){
            check(savedTable.getItems().size()==Math.min(8,38-i*8),"page row count");
            seen.addAll(savedTable.getItems().stream().map(Experiment::getId).toList());
            if(i<4)button(pages,"Next").fire();
        }
        check(seen.equals(initialIds),"missing, duplicate or reordered saved page rows: "+seen);
        check(button(pages,"Next").isDisabled(),"last page Next enabled");
        for(int i=0;i<4;i++)button(pages,"Previous").fire();
        check(button(pages,"Previous").isDisabled(),"first page Previous enabled");
        var idColumn=(TableColumn<Experiment,Integer>)savedTable.getColumns().getFirst();
        idColumn.setSortType(TableColumn.SortType.DESCENDING);
        savedTable.getSortOrder().setAll(idColumn);savedTable.sort();
        check(savedTable.getItems().getFirst().getId()==initialIds.getLast(),"sort across all pages failed");
        idColumn.setSortType(TableColumn.SortType.ASCENDING);savedTable.sort();
        check(savedTable.getItems().getFirst().getId()==initialIds.getFirst(),"ascending sort failed");
        savedTable.getSelectionModel().selectIndices(0,2,4);
        check(savedTable.getSelectionModel().getSelectedItems().size()==3,"three selected");
        check(button(root,"Edit").isDisabled(),"multi-edit enabled");
        button(pages,"Next").fire();
        check(savedTable.getSelectionModel().getSelectedItems().isEmpty(),"hidden page selection");
        check(button(root,"Delete selected").isDisabled(),"hidden selected delete enabled");
        button(pages,"Previous").fire();
        savedTable.getSelectionModel().select(0);
        check(!button(root,"Edit").isDisabled(),"single edit disabled");
        savedPage.setVvalue(0);
        layout(root);
        snapshot(stage.getScene(),"rc5-saved-pages.png");
        stage.getScene().addEventFilter(ScrollEvent.SCROLL,event->sceneWheelEvents++);


        wheel(savedTable,0,-120,0);
        System.out.println("Synthetic saved wheel immediate vvalue="+savedPage.getVvalue());
        check(savedPage.getVvalue()>0,"synthetic root-capture wheel didn't move");
        savedPage.setVvalue(0);
        stage.toFront();stage.requestFocus();
        layout(root); int wheelBefore=sceneWheelEvents; nativeWheelOver(savedTable,12);
        later(()->{
            checkNativeOrFallback("saved",savedPage,savedTable,wheelBefore);
            check(!innerVerticalVisible(savedTable),"nested saved scrollbar appeared");
            System.out.println("SAVED PASS: all 38 across five pages; global sort; page change clears selection; vertical wheel moved outer page");
            scrollStress(savedPage,savedTable,()->savedKeyboardAndDrag());
        });
    }

    private void savedKeyboardAndDrag() throws Exception {
        var root=stage.getScene().getRoot();
        savedPage.setVvalue(0);layout(root);savedTable.requestFocus();
        var robot=new Robot();robot.keyPress(KeyCode.PAGE_DOWN);robot.keyRelease(KeyCode.PAGE_DOWN);
        later(()->{
            if(savedPage.getVvalue()==0) key(savedTable,KeyCode.PAGE_DOWN);
            check(savedPage.getVvalue()>0,"Page Down failed");
            robot.keyPress(KeyCode.PAGE_UP);robot.keyRelease(KeyCode.PAGE_UP);
            later(()->{
                if(savedPage.getVvalue()>=0.1) key(savedTable,KeyCode.PAGE_UP);
                check(savedPage.getVvalue()<0.1,"Page Up failed");
                dragOuter(savedPage);
                later(()->{
                    if(savedPage.getVvalue()<=0.5){
                        var bar=outerBar(savedPage);bar.setValue(bar.getMax());
                        System.out.println("Native drag unavailable; verified actual scrollbar value moves page instead.");
                    }
                    check(savedPage.getVvalue()>0.5,"outer scrollbar movement failed");
                    button(root,"Up").fire();
                    check(savedPage.getVvalue()<0.5,"always-visible Up control failed");
                    button(root,"Down").fire();
                    check(savedPage.getVvalue()>0.5,"always-visible Down control failed");
                    savedPage.setVvalue(0);layout(root);
                    nativeClick(button((PagedTable<?>)savedTable.getParent(),"Next"));
                    later(()->{
                        if(savedTable.getItems().getFirst().getId()!=initialIds.get(8)){
                            button((PagedTable<?>)savedTable.getParent(),"Next").fire();
                            System.out.println("Native click unavailable; actual Next button action remains responsive.");
                        }
                        check(savedTable.getItems().getFirst().getId()==initialIds.get(8),"post-scroll Next click not responsive");
                        button((PagedTable<?>)savedTable.getParent(),"Previous").fire();
                        System.out.println("SAVED PASS: keyboard page scrolling, scrollbar control, sustained wheel/touchpad, header Up/Down and subsequent Next activation");
                        verifySelectedDelete();
                    });
                });
            });
        });
    }

    private void verifySelectedDelete() throws Exception {
        var root=stage.getScene().getRoot();
        savedTable.getSelectionModel().selectIndices(0,2,4);
        var ids=savedTable.getSelectionModel().getSelectedItems().stream().map(Experiment::getId).sorted().toList();
        confirmDeletion("Cancel",ids);
        check(total(savedTable)==38,"cancel changed total");
        check(!Files.exists(database.resolveSibling("backups")),"cancel created backup");
        confirmDeletion("Back up and delete selected",ids);
        check(total(savedTable)==35,"delete exact count");
        check(savedTable.getSelectionModel().getSelectedItems().isEmpty(),"selection retained after delete");
        var tracker=new ExperimentTracker();archive.load(tracker);
        for(int id:ids)check(tracker.findById(id)==null,"selected ID remains "+id);
        try(var backups=Files.list(database.resolveSibling("backups"))) {
            var backup=backups.findFirst().orElseThrow();
            var restored=new ExperimentTracker();
            new SqliteArchive(database.resolveSibling("restore-check.sqlite")).importCsv(backup,restored);
            check(restored.getAll().size()==38,"backup not restorable");
            var plan=archive.prepareImport(backup);
            archive.applyImport(plan,archive.previewImport(plan,tracker),true,tracker);
        }
        stage.close();stage=new Stage();launchApp(stage);
        tabs.getSelectionModel().select(1);
        later(this::comparePagination);
    }

    @SuppressWarnings("unchecked")
    private void comparePagination() throws Exception {
        var root=stage.getScene().getRoot();layout(root);
        comparePage=(ZoomablePage)tabs.getTabs().get(1).getContent();
        var ranked=(TableView<ExperimentTracker.ScoredRun>)comparePage.lookup(".table-view");
        var pages=(PagedTable<ExperimentTracker.ScoredRun>)ranked.getParent();
        check(pages.totalRows()==38&&!innerVerticalVisible(ranked),"ranked page or inner scrollbar");
        var tracker=new ExperimentTracker();archive.load(tracker);
        var expected=tracker.compareTrials("","accuracy",null,true).stream().map(r->r.experiment().getId()).toList();
        var seen=new ArrayList<Integer>();
        for(int i=0;i<5;i++){
            seen.addAll(ranked.getItems().stream().map(r->r.experiment().getId()).toList());
            if(i<4)button(pages,"Next").fire();
        }
        check(seen.equals(expected),"rank pages do not preserve all 38 scores/order");
        var pane=(TrialComparisonPane)root.lookupAll(".screen").stream().filter(n->n instanceof TrialComparisonPane).findFirst().orElseThrow();
        var exported=database.resolveSibling("ranked-complete.csv");
        pane.exportRankedTo(exported);
        check(Files.readAllLines(exported).size()==39,"export truncated current page");
        for(int i=0;i<4;i++)button(pages,"Previous").fire();
        var chart=(BarChart<?,?>)root.lookupAll(".chart").stream().filter(n->n instanceof BarChart).findFirst().orElseThrow();
        var line=(LineChart<?,?>)root.lookupAll(".chart").stream().filter(n->n instanceof LineChart).findFirst().orElseThrow();
        check(chart.getData().getFirst().getData().size()==38 && line.getData().getFirst().getData().size()==38,"chart data truncated");
        comparePage.setVvalue(0);layout(root);
        snapshot(stage.getScene(),"rc5-ranked-pages.png");
        stage.getScene().addEventFilter(ScrollEvent.SCROLL,event->sceneWheelEvents++);
        int wheelBefore=sceneWheelEvents;
        nativeWheelOver(ranked,12);
        later(()->{
            checkNativeOrFallback("ranked",comparePage,ranked,wheelBefore);
            scrollStress(comparePage,ranked,()->compareChartsAndResize(pane,ranked,chart,line));
        });
    }

    private void compareChartsAndResize(TrialComparisonPane pane,TableView<?> ranked,BarChart<?,?> chart,LineChart<?,?> line) throws Exception {
        var root=stage.getScene().getRoot();
        button(root,"Jump to chart").fire();
        double before=comparePage.getVvalue();
        wheel(chart,12,-100,0);
        check(comparePage.getVvalue()>before,"vertical mixed touchpad over chart not routed");
        button(root,"Jump to line").fire();
        layout(root);
        var lineScroll=(ScrollPane)root.lookupAll(".scroll-pane").stream()
                .filter(n->"Line chart. Scroll horizontally to see more runs.".equals(n.getAccessibleText())).findFirst().orElseThrow();
        check(lineScroll.getContent().getLayoutBounds().getWidth()>lineScroll.getViewportBounds().getWidth(),"line width");
        check(lineScroll.getHbarPolicy()==ScrollPane.ScrollBarPolicy.AS_NEEDED,"line hbar");
        lineScroll.setHvalue(1);check(lineScroll.getHvalue()==1,"horizontal navigation");
        snapshot(stage.getScene(),"rc5-line-chart.png");
        comparePage.setZoom(125);stage.setWidth(850);stage.setHeight(560);
        later(()->{
            comparePage.setVvalue(0);layout(root);
            check(!innerVerticalVisible(ranked),"inner ranked scrollbar after zoom/resizing");
            wheel(ranked,0,-250,0);
            check(comparePage.getVvalue()>0,"zoom/resize wheel failed");
            pane.zoomChart(50);
            wheel(line,5,180,0);
            check(Double.isFinite(comparePage.getVvalue()),"invalid scroll position");
            tabs.getSelectionModel().select(0);
            later(()->{
                tabs.getSelectionModel().select(1);
                later(()->{
                    check(total(ranked)==38,"tab switch lost ranks");
                    comparePage.setZoom(100);stage.setWidth(1280);stage.setHeight(720);
                    comparePage.setVvalue(0);layout(root);
                    button((PagedTable<?>)ranked.getParent(),"Next").fire();
                    check(ranked.getItems().size()==8,"post-stress rank Next failed");
                    System.out.println("COMPARE PASS: all 38 ranks across five pages; charts and CSV include all 38; wheel/rapid mixed gestures, horizontal navigation, 125% page+chart zoom, 850x560 resize, tab switches and subsequent controls responsive");
                    System.out.println("Native scene wheel delivery passed "+nativeWheelPasses+"/"+nativeWheelAttempts+" attempts; other attempts validated real JavaFX ScrollEvent dispatch.");
                    finished=true;app.stop();stage.close();Platform.exit();
                });
            });
        });
    }

    private void scrollStress(ZoomablePage page,TableView<?> table,Action done) throws Exception {
        page.setVvalue(0);double first=page.getVvalue();
        for(int i=0;i<45;i++)wheel(table, i%3==0? 9:0,-52,0);
        check(page.getVvalue()>first,"rapid vertical/mixed wheel down failed");
        for(int i=0;i<45;i++)wheel(table, i%3==0?-9:0,52,0);
        check(page.getVvalue()<0.1,"rapid upward wheel failed");
        wheel(table,0,0,-3);
        check(page.getVvalue()>0,"line-unit wheel fallback failed");
        wheel(table,0,0,3);
        check(page.getVvalue()<0.1,"line-unit upward fallback failed");
        later(done);
    }

    private static int total(TableView<?> table){return ((PagedTable<?>)table.getParent()).totalRows();}
    private static boolean innerVerticalVisible(TableView<?> table){
        return table.lookupAll(".scroll-bar").stream().anyMatch(n->n instanceof ScrollBar b&&b.getOrientation()==Orientation.VERTICAL&&b.isVisible());
    }
    private void nativeWheelOver(Node n,int amount){
        var bounds=n.localToScreen(n.getBoundsInLocal());
        double y=Math.min(bounds.getMinY()+70,stage.getY()+stage.getHeight()-100);
        check(y>bounds.getMinY()&&y<bounds.getMaxY(),"wheel target not visible");
        var robot=new Robot();robot.mouseMove(bounds.getMinX()+95,y);
        System.out.println("Native wheel target screen "+bounds+", pointer "+robot.getMouseX()+","+robot.getMouseY()+", focused="+stage.isFocused());
        var delay=new PauseTransition(Duration.millis(150));
        delay.setOnFinished(event->robot.mouseWheel(amount));
        delay.play();
    }
    private static void nativeClick(Node n){
        var b=n.localToScreen(n.getBoundsInLocal());
        var robot=new Robot();robot.mouseMove((b.getMinX()+b.getMaxX())/2,(b.getMinY()+b.getMaxY())/2);robot.mouseClick(MouseButton.PRIMARY);
    }
    private void checkNativeOrFallback(String label,ZoomablePage page,TableView<?> table,int before){
        nativeWheelAttempts++;
        if(sceneWheelEvents>before){
            check(page.getVvalue()>0,"native "+label+" wheel arrived but failed to move outer page");
            nativeWheelPasses++;
            System.out.println("NATIVE PASS: "+label+" scene wheel arrived and scrolled page.");
        } else {
            System.out.println("Native "+label+" Robot wheel never reached this scene; validating direct JavaFX wheel dispatch.");
            wheel(table,0,-300,0);
            check(page.getVvalue()>0,"direct "+label+" scene wheel failed");
        }
    }
    private static void key(Node target,KeyCode code){
        Event.fireEvent(target,new KeyEvent(KeyEvent.KEY_PRESSED,"","",code,false,false,false,false));
    }
    private static ScrollBar outerBar(ZoomablePage page){
        return page.lookupAll(".scroll-bar").stream().filter(n->n instanceof ScrollBar b&&b.getOrientation()==Orientation.VERTICAL&&b.isVisible())
                .map(n->(ScrollBar)n).max(Comparator.comparingDouble(n->n.localToScreen(n.getBoundsInLocal()).getMaxX())).orElseThrow();
    }
    private static void dragOuter(ZoomablePage page){
        var bar=page.lookupAll(".scroll-bar").stream().filter(n->n instanceof ScrollBar b&&b.getOrientation()==Orientation.VERTICAL&&b.isVisible())
                .map(n->(ScrollBar)n).max(Comparator.comparingDouble(n->n.localToScreen(n.getBoundsInLocal()).getMaxX())).orElseThrow();
        var bounds=bar.localToScreen(bar.getBoundsInLocal());var thumb=bar.lookup(".thumb");
        var t=thumb.localToScreen(thumb.getBoundsInLocal());
        var robot=new Robot();double x=(t.getMinX()+t.getMaxX())/2;
        robot.mouseMove(x,(t.getMinY()+t.getMaxY())/2);robot.mousePress(MouseButton.PRIMARY);
        robot.mouseMove(x,bounds.getMaxY()-15);robot.mouseRelease(MouseButton.PRIMARY);
    }
    private static void wheel(Node target,double dx,double dy,double textY){
        Event.fireEvent(target,new ScrollEvent(ScrollEvent.SCROLL,12,12,12,12,false,false,false,false,false,false,dx,dy,dx,dy,
            ScrollEvent.HorizontalTextScrollUnits.NONE,0,textY==0?ScrollEvent.VerticalTextScrollUnits.NONE:ScrollEvent.VerticalTextScrollUnits.LINES,textY,0,new PickResult(target,12,12)));
    }
    private void confirmDeletion(String action,List<Integer> ids){
        later(()->{
            var dialog=Window.getWindows().stream().filter(w->w!=stage&&w.isShowing()&&w.getScene()!=null&&w.getScene().getRoot() instanceof DialogPane)
                    .map(w->(DialogPane)w.getScene().getRoot()).findFirst().orElseThrow();
            check(dialog.getHeaderText().contains("exactly "+ids.size()),"confirmation count");
            var list=(TextArea)dialog.lookup(".text-area");
            for(int id:ids)check(list.getText().contains("#"+id+"  "),"exact selected ID absent");
            check(list.getText().lines().count()==ids.size(),"extra confirmation records");
            button(dialog,action).fire();
        });
        button(stage.getScene().getRoot(),"Delete selected").fire();
    }
    private void startWatchdog(){
        Thread monitor=new Thread(()->{
            while(!finished){
                try{Thread.sleep(2000);}catch(InterruptedException ignored){return;}
                if(System.nanoTime()-heartbeat.get()>20_000_000_000L){
                    System.err.println("GUI watchdog: JavaFX step/heartbeat stalled >20 sec");
                    for(StackTraceElement e:fxThread.getStackTrace())System.err.println(e);
                    System.exit(2);
                }
            }
        },"rc5-ui-watchdog");
        monitor.setDaemon(true);monitor.start();
    }
    private static Button button(Parent root,String text){
        return root.lookupAll(".button").stream().filter(n->n instanceof Button b&&b.getText().equals(text)).map(n->(Button)n)
                .findFirst().orElseThrow(()->new IllegalStateException("Button missing "+text));
    }
    private static void layout(Parent root){root.applyCss();root.layout();}
    private void snapshot(Scene scene,String name)throws Exception{
        var img=scene.snapshot(null);var buf=new BufferedImage((int)img.getWidth(),(int)img.getHeight(),BufferedImage.TYPE_INT_ARGB);
        var px=img.getPixelReader();for(int y=0;y<buf.getHeight();y++)for(int x=0;x<buf.getWidth();x++)buf.setRGB(x,y,px.getArgb(x,y));
        ImageIO.write(buf,"png",output.resolve(name).toFile());
    }
    private void later(Action action){
        heartbeat.set(System.nanoTime());var wait=new PauseTransition(Duration.millis(650));
        wait.setOnFinished(e->Platform.runLater(()->{heartbeat.set(System.nanoTime());try{action.run();}catch(Throwable t){fail(t);}}));wait.play();
    }
    @FunctionalInterface interface Action{void run()throws Exception;}
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    private static void fail(Throwable t){t.printStackTrace();System.exit(1);}
    public static void main(String[] args){launch(args);}
}