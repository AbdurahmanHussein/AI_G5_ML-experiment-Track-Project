package mltrack.storage;

import mltrack.core.ExperimentTracker;
import mltrack.model.Dataset;
import mltrack.model.Experiment;
import mltrack.model.Parameter;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.stream.Collectors;

public final class ComparisonCsv {
    private ComparisonCsv() {}

    public static void save(Path destination, String metric, List<ExperimentTracker.ScoredRun> ranked) throws IOException {
        StringBuilder report = new StringBuilder("Position,Experiment ID,Experiment,Dataset ID,Model,Parameters,Metric,Score\r\n");
        for (int i = 0; i < ranked.size(); i++) {
            ExperimentTracker.ScoredRun run = ranked.get(i);
            Experiment experiment = run.experiment();
            Dataset dataset = experiment.getDataset();
            String settings = experiment.getParameters().stream()
                    .map(Parameter::toString).collect(Collectors.joining("; "));
            List<String> fields = List.of(Integer.toString(i + 1), Integer.toString(experiment.getId()),
                    experiment.getName(), dataset == null ? "" : dataset.getId(),
                    experiment.getModel().getSummary(), settings, metric, Double.toString(run.score()));
            report.append(fields.stream().map(ComparisonCsv::quote).collect(Collectors.joining(","))).append("\r\n");
        }
        Files.writeString(destination, report, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    }

    private static String quote(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
