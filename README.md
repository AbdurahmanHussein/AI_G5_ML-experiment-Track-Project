# ML Experiment Tracker

A Java console application for recording, evaluating, searching, updating, and deleting machine-learning experiments. The project demonstrates object-oriented design, inheritance, polymorphism, collections, and console input validation.

## Initial commit attribution

The team members supplied the initial MLTrack source files. Project lead (Abdurahman) collected the files and used Copilot in VS Code to commit and push them to GitHub. The [initial commit](https://github.com/AbdurahmanHussein/AI_G5_ML-experiment-Track-Project/commit/cfc3d8a) lists Copilot as a co-author. That label records commit attribution and does not identify who wrote individual lines.

## Features

- Create experiments with a selected model and parameters
- Record multiple evaluation results
- Search experiments by name or model
- Update and delete experiments
- Display all experiments and details
- Validate blank input and invalid numeric values
- Save experiments to CSV and reload them at startup
- Link experiments to a dataset by ID and reuse that dataset on other runs

## Project structure

- `Model.java` — base model abstraction
- `DecisionTree.java` / `NeuralNetwork.java` — model implementations
- `Parameter.java` — experiment parameter data
- `EvaluationResult.java` — model evaluation metrics
- `Experiment.java` — model and parameters for one experiment
- `ExperimentTracker.java` — experiment collection and operations
- `Main.java` — console interface and application workflow

## Compare trial examples

The synthetic [comparison CSV](examples/comparison-runs.csv) includes runs from two datasets, an unlinked run, an unscored run, and repeated tree settings. To try it, compile the app and run it from a scratch directory containing a copy of this file named `experiments.csv`. Use the compiled project directory as the Java classpath.

- Choose **6. Compare trials**, enter `IRIS` and `accuracy`, choose higher scores first, then press Enter for no cutoff. Expect IDs 302, 301, 303, and 307. The tied scores are ordered by experiment ID. Runs 301 and 303 share a configuration.
- Enter `IRIS` and `loss`, choose lower scores first, and enter `0.22` as the maximum. Expect IDs 302 and 303.
- Leave the dataset blank and rank by accuracy to include both datasets and the unlinked run.

Metric names are case-insensitive. If a run has multiple entries for one metric, comparison uses its last value. Runs without a finite value for that metric are skipped. Repeated configurations are flagged among ranked runs with the same dataset ID, model type, model size, and parameter name-value pairs. The order of the parameters can differ.

## Requirements

- Java Development Kit (JDK) 17 or newer

## Run locally

From the repository root:

```bash
javac *.java
java Main
```

Enter menu options and follow the prompts to manage experiments.

## Run the JavaFX interface on Windows

Download and extract the [JavaFX SDK](https://openjfx.io/openjfx-docs/install-javafx) for your operating system. With JavaFX 21, use JDK 21 or newer. From the project root in PowerShell, set `$fx` to the SDK's `lib` folder:

```powershell
$fx = 'C:\path\to\javafx-sdk-21\lib'
javac --module-path $fx --add-modules javafx.controls -d out (Get-ChildItem -File -Path .,gui -Filter *.java).FullName
java --module-path $fx --add-modules javafx.controls -cp out MlTrackApp
```

The app opens `experiments.csv` in the working directory. To try the form with sample data, copy `examples/comparison-runs.csv` to a scratch location and pass that copy's path after `MlTrackApp` in the launch command. Use one editor at a time for each CSV. Select a saved row to inspect its parameters and results.

Open the **Compare trials** tab to rank runs in a table and bar chart. Enter a dataset ID or leave it blank for all datasets. For the sample runs, try `IRIS` with `accuracy` and **Higher is better**. Runs 302, 301, 303, and 307 should appear in order, with 301 and 303 flagged as repeated configurations.

Choose **Export results** to save the current ranking to a new CSV file. It includes position, ID, experiment name, dataset ID, model, parameters, metric, and score. Choose a new filename for each export.

In the console, update an experiment with option **4**, then select the field to edit. Field **6** links or changes the dataset. Option **5** displays the selected experiment and asks you to type `yes` before deleting it.

## Check SQLite setup on Windows

With JDK 17 or newer on your PATH, run `.\check-sqlite.cmd` from the project root. The first run downloads and verifies the [Xerial SQLite JDBC driver](https://github.com/xerial/sqlite-jdbc) in the ignored build folder. It opens or creates `experiments.sqlite` and prints its location after checking it. Run the same command again to verify reopening. Pass a file path as an argument to check a different archive.

This setup check creates an empty archive. The experiment screens and menus still use CSV until SQLite persistence is wired into them.

## Example workflow

1. Start the application.
2. Add a new experiment and choose a model.
3. Enter a dataset ID or press Enter to skip. For a new ID, enter a dataset name. Runs with the same ID share that dataset. Then enter parameters and evaluation values.
4. Search or update the experiment as needed.
5. Display the complete experiment list or delete a record.

Existing nine-column CSV files load with no dataset assigned. To link an older run, choose **Update experiment** and enter its dataset ID when prompted. The next save adds the dataset columns to the file. Builds predating dataset support cannot open the updated format.

## Object-oriented design

The project applies encapsulation for domain data, inheritance for shared model behavior, polymorphism for model-specific implementations, and `ArrayList` collections for parameters and evaluation results.

## Possible extensions

- Add test coverage
- Export comparison reports
- Support additional machine-learning models
