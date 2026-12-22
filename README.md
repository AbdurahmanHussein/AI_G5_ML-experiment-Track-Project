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
- Save experiments to SQLite and reload them at startup
- Link experiments to a dataset by ID and reuse that dataset on other runs

## Project structure

- `mltrack.model` contains experiments, datasets, model types, parameters, scores, and shared input validation.
- `mltrack.core` manages runs and implements searches and ranking.
- `mltrack.storage` handles the SQLite archive, CSV backup and restore, and ranked CSV reports.
- `mltrack.console` and `mltrack.gui` provide the two user interfaces.

## Group 5

Abdurahman Hussein Beriso coordinated integration and repository updates. Sara Eyob led the team and supplied the dataset model. Yared Cheru wrote the duplicate-ID smoke test. Lami Ararso built the CSV run-count utility. Bethelhem Gebretnsae was assigned comparison work and Bikila Garedow was assigned interface work. Use GitHub commits, reviews, and test results to record completed individual contributions.

## Compare trial examples

The synthetic [comparison CSV](examples/comparison-runs.csv) illustrates two datasets, an unlinked run, an unscored run, and repeated tree settings. Import it into a fresh SQLite archive to try these comparisons:

- Choose **6. Compare trials**, enter `IRIS` and `accuracy`, choose higher scores first, then press Enter for no cutoff. Expect IDs 302, 301, 303, and 307. The tied scores are ordered by experiment ID. Runs 301 and 303 share a configuration.
- Enter `IRIS` and `loss`, choose lower scores first, and enter `0.22` as the maximum. Expect IDs 302 and 303.
- Leave the dataset blank and rank by accuracy to include both datasets and the unlinked run.

Metric names are case-insensitive. If a run has multiple entries for one metric, comparison uses its last value. Runs without a finite value for that metric are skipped. Repeated configurations are flagged among ranked runs with the same dataset ID, model type, model size, and parameter name-value pairs. The order of the parameters can differ.

## Requirements

- JDK 21 as the team baseline. The build targets Java 21.
- JavaFX 21 for the graphical interface. The console runs with the JDK and SQLite driver's JAR.
- The [Xerial SQLite JDBC driver](https://github.com/xerial/sqlite-jdbc) provides the connection to SQLite. The setup command downloads and verifies version 3.55.0.0.

## Run locally

From the repository root in PowerShell:

```powershell
.\check-sqlite.cmd
javac --release 21 -sourcepath src -d out src/mltrack/console/Main.java src/mltrack/console/RunCount.java
java --enable-native-access=ALL-UNNAMED -cp "out;out/sqlite/sqlite-jdbc-3.55.0.0.jar" mltrack.console.Main
```
**If the console stays blank on Windows**

From the repository root, run `Get-Command java` to see which executable PowerShell is using. If the console stays blank after launch, press `Ctrl+C` and retry with `java.exe` from your JDK's `bin` folder. Replace the example path below with your installed JDK path.

```powershell
$jdk = 'C:\Program Files\Java\jdk-21\bin'
& "$jdk\java.exe" --enable-native-access=ALL-UNNAMED -cp 'out;out/sqlite/sqlite-jdbc-3.55.0.0.jar' mltrack.console.Main
```

A successful launch prints the SQLite archive path and the **ML Experiment Tracker** menu. On a fresh archive, option `2` displays `No experiments available.` Use option `0` to exit.

Both interfaces use `experiments.sqlite` in the working directory. Pass a SQLite file path after the application class name to use a different archive. Close one interface before editing the same archive in the other so both open with current data.

## Run the JavaFX interface on Windows

Download and extract the [JavaFX SDK](https://openjfx.io/openjfx-docs/install-javafx) for your operating system. With JavaFX 21, use JDK 21 or newer. From the project root in PowerShell, set `$fx` to the SDK's `lib` folder:

```powershell
$fx = 'C:\path\to\javafx-sdk-21\lib'
.\check-sqlite.cmd
javac --release 21 --module-path $fx --add-modules javafx.controls -sourcepath src -d out src/mltrack/gui/MlTrackApp.java
java --enable-native-access=ALL-UNNAMED,javafx.graphics --module-path $fx --add-modules javafx.controls -cp "out;out/sqlite/sqlite-jdbc-3.55.0.0.jar" mltrack.gui.MlTrackApp
```

Select a saved row to inspect its parameters and results.

- Type part of an experiment or model name into **Search** to filter the saved-runs table. Clear it to see every run.
- Select a row and click **Edit**. The form opens with the saved fields and keeps the experiment ID fixed. Click **Save changes** to persist the edit or **Cancel edit** to discard it.
- Select a row and click **Delete**. The confirmation shows the experiment ID and name. Choose **Delete** only when that is the run you want removed.

## Import and back up an archive

- Choose **Import CSV** in the Experiments tab or option **7** in the console. Select an existing MLTrack archive CSV. Both the original nine-column format and the format with dataset columns are supported. A malformed row, duplicate experiment ID, or conflicting name for a dataset ID rejects the entire import. The source file is kept as it is.
- Choose **Export archive** or console option **8** and give the backup a new filename. The backup contains all runs and their settings, metrics, and dataset links. To restore it, launch MLTrack with a new SQLite file path and import the backup.
- **Export results** on the comparison tab still produces the ranked report. Use **Export archive** for a restorable copy.

Open the **Compare trials** tab to rank runs in a table and bar chart. Enter a dataset ID or leave it blank for all datasets. For the sample runs, try `IRIS` with `accuracy` and **Higher is better**. Runs 302, 301, 303, and 307 should appear in order, with 301 and 303 flagged as repeated configurations.

Choose **Export results** to save the current ranking to a new CSV file. It includes position, ID, experiment name, dataset ID, model, parameters, metric, and score. Choose a new filename for each export.

In the console, update an experiment with option **4**, then select the field to edit. Field **6** links or changes the dataset. Option **5** displays the selected experiment and asks you to type `yes` before deleting it.

## Check SQLite setup on Windows

With JDK 21 on your PATH, run `.\check-sqlite.cmd` from the project root. It opens or creates `experiments.sqlite` and prints its location after checking it. Run it again to verify reopening. Pass a file path as an argument to check a different archive.

The setup command initializes the schema for a new archive and checks an existing archive before reporting that it is ready.

## Run the regression tests

From PowerShell at the repository root, use the [JUnit Console Launcher](https://docs.junit.org/5.13.4/user-guide/#running-tests-console-launcher). The tests use separate temporary databases.

```powershell
.\check-sqlite.cmd out/sqlite/check.sqlite
$junit = 'out/junit-platform-console-standalone-1.13.4.jar'
Invoke-WebRequest 'https://repo.maven.apache.org/maven2/org/junit/platform/junit-platform-console-standalone/1.13.4/junit-platform-console-standalone-1.13.4.jar' -OutFile $junit
$cp = "$junit;out/sqlite/sqlite-jdbc-3.55.0.0.jar"
javac --release 21 -cp $cp -sourcepath src -d out/test tests/mltrack/storage/SqliteArchiveTest.java
java --enable-native-access=ALL-UNNAMED -cp "out/test;$cp" org.junit.platform.console.ConsoleLauncher execute --select-class mltrack.storage.SqliteArchiveTest --fail-if-no-tests
```

## Example workflow

1. Start the application.
2. Add a new experiment and choose a model.
3. Enter a dataset ID or press Enter to skip. For a new ID, enter a dataset name. Runs with the same ID share that dataset. Then enter parameters and evaluation values.
4. Search or update the experiment as needed.
5. Display the complete experiment list or delete a record.

Existing CSV files can be imported into an empty SQLite archive or added to an archive with distinct experiment IDs.

## Object-oriented design

The project applies encapsulation for domain data, inheritance for shared model behavior, polymorphism for model-specific implementations, and `ArrayList` collections for parameters and evaluation results.

## Possible extensions

- Add test coverage
- Export comparison reports
- Support additional machine-learning models
