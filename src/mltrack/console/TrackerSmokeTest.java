package mltrack.console;

import mltrack.core.ExperimentTracker;
import mltrack.model.DecisionTree;
import mltrack.model.Experiment;
import mltrack.model.Model;


public class TrackerSmokeTest {

    public static void main(String[] args) {

        ExperimentTracker tracker = new ExperimentTracker();

        Model model = new DecisionTree("Baseline", 3);

        Experiment first = new Experiment(7, "First", model, "2026-11-27");
        Experiment second = new Experiment(7, "Second", model, "2026-11-27");

        if (!tracker.addExperiment(first)) {
            throw new AssertionError("First experiment was not added");
        }

        if (tracker.addExperiment(second)) {
            throw new AssertionError("Duplicate experiment ID was accepted");
        }

        if (tracker.findById(7) != first) {
            throw new AssertionError("Original experiment was not preserved");
        }

        if (tracker.getAll().size() != 1) {
            throw new AssertionError("Unexpected number of experiments");
        }

        System.out.println("PASS");
    }
}
