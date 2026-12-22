package mltrack.core;

import mltrack.model.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class ExperimentTracker {
    private final InMemoryExperimentRepository repository = new InMemoryExperimentRepository();
    private final Map<String, Dataset> datasets = new HashMap<>();

    public boolean addExperiment(Experiment experiment) {
        if (repository.findById(experiment.getId()) != null) {
            return false;
        }
        experiment.setDataset(sharedDataset(experiment.getDataset()));
        return repository.add(experiment);
    }

    public Dataset findDataset(String id) {
        return datasets.get(id);
    }

    public void replaceWith(ExperimentTracker source) {
        repository.replaceWith(source.repository);
        datasets.clear();
        datasets.putAll(source.datasets);
    }

    public void assignDataset(int experimentId, Dataset dataset) {
        Experiment experiment = repository.findById(experimentId);
        Dataset previous = experiment.getDataset();
        experiment.setDataset(sharedDataset(dataset));
        forgetUnusedDataset(previous);
    }

    private void forgetUnusedDataset(Dataset dataset) {
        if (dataset != null && getAll().stream().noneMatch(e -> e.getDataset() == dataset)) {
            datasets.remove(dataset.getId());
        }
    }

    private Dataset sharedDataset(Dataset dataset) {
        if (dataset == null) return null;
        Dataset existing = datasets.putIfAbsent(dataset.getId(), dataset);
        if (existing == null) return dataset;
        if (!existing.getName().equals(dataset.getName())) {
            throw new IllegalArgumentException("Conflicting names for dataset " + dataset.getId());
        }
        return existing;
    }

    public ArrayList<Experiment> getAll() {
        return repository.getAll();
    }

    public void displayAll() {
        ArrayList<Experiment> all = getAll();
        if (all.isEmpty()) {
            System.out.println("No experiments available.");
            return;
        }

        for (Experiment e : all) {
            System.out.println(e);
            System.out.println();
        }
    }

    public ArrayList<Experiment> search(String keyword) {
        ArrayList<Experiment> found = new ArrayList<>();
        String target = keyword.trim().toLowerCase();

        if (target.isEmpty()) {
            return found;
        }

        for (Experiment e : repository.getAll()) {
            String name = e.getName().toLowerCase();
            String modelName = e.getModel().getName().toLowerCase();
            if (name.contains(target) || modelName.contains(target)) {
                found.add(e);
            }
        }
        found.sort(Comparator.comparingInt(Experiment::getId));
        return found;
    }

    public Experiment findById(int id) {
        return repository.findById(id);
    }

    public record ScoredRun(Experiment experiment, double score) {}

    public List<ScoredRun> compareTrials(String datasetId, String metric, Double cutoff, boolean higherIsBetter) {
        List<ScoredRun> ranked = new ArrayList<>();
        for (Experiment experiment : getAll()) {
            Dataset dataset = experiment.getDataset();
            if (!datasetId.isEmpty() && (dataset == null || !datasetId.equals(dataset.getId()))) {
                continue;
            }
            double score = Double.NaN;
            for (EvaluationResult result : experiment.getResults()) {
                if (result.getMetricName().equalsIgnoreCase(metric)) {
                    score = result.getValue();
                }
            }
            if (Double.isFinite(score) && (cutoff == null || (higherIsBetter ? score >= cutoff : score <= cutoff))) {
                ranked.add(new ScoredRun(experiment, score));
            }
        }
        Comparator<ScoredRun> byScore = Comparator.comparingDouble(ScoredRun::score);
        if (higherIsBetter) byScore = byScore.reversed();
        ranked.sort(byScore.thenComparingInt(run -> run.experiment().getId()));
        return ranked;
    }

    private record Setting(String name, double value) {}
    private record Configuration(String datasetId, Class<? extends Model> modelType,
                                 int modelSize, List<Setting> settings) {}

    public List<List<Integer>> repeatedConfigurations(List<ScoredRun> ranked) {
        Map<Configuration, List<Integer>> groups = new LinkedHashMap<>();
        for (ScoredRun run : ranked) {
            Experiment experiment = run.experiment();
            Dataset dataset = experiment.getDataset();
            if (dataset == null) continue;
            Model model = experiment.getModel();
            int modelSize;
            if (model instanceof DecisionTree tree) {
                modelSize = tree.getMaxDepth();
            } else if (model instanceof NeuralNetwork network) {
                modelSize = network.getLayers();
            } else {
                continue;
            }
            List<Setting> settings = experiment.getParameters().stream()
                    .map(parameter -> new Setting(parameter.getName(), parameter.getValue()))
                    .sorted(Comparator.comparing(Setting::name).thenComparingDouble(Setting::value))
                    .toList();
            Configuration configuration = new Configuration(dataset.getId(), model.getClass(), modelSize, settings);
            groups.computeIfAbsent(configuration, key -> new ArrayList<>()).add(experiment.getId());
        }
        return groups.values().stream().filter(ids -> ids.size() > 1).toList();
    }

    public boolean updateExperiment(int id, String name, Model model, String date) {
        Experiment existing = repository.findById(id);
        if (existing == null) {
            return false;
        }

        existing.setName(name);
        existing.setModel(model);
        existing.setDate(date);
        return repository.update(existing);
    }

    public void replaceExperiment(Experiment replacement) {
        Experiment previous = repository.findById(replacement.getId());
        replacement.setDataset(sharedDataset(replacement.getDataset()));
        repository.update(replacement);
        forgetUnusedDataset(previous.getDataset());
    }

    public boolean removeExperiment(int id) {
        Experiment experiment = repository.findById(id);
        if (!repository.delete(id)) return false;
        forgetUnusedDataset(experiment.getDataset());
        return true;
    }
}
