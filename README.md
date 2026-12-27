# MLTrack (ማለTrack)

MLTrack is a Java desktop application for recording and comparing machine learning experiments. Use the console or JavaFX interface to save model settings and evaluation scores, link runs to datasets, and revisit results in the same local SQLite archive. It tracks and compares recorded experiments; it is not a general-purpose model-training platform.

Developed by Group 5 at Shaggar Institute of Technology for the CS 2010 Object-Oriented Programming final project, Fall 2026.

## Download for Windows

[**Download MLTrack v1.0.0-rc.5**](https://github.com/AbdurahmanHussein/AI_G5_ML-experiment-Track-Project/releases/download/v1.0.0-rc.5/MLTrack-Windows-v1.0.0-rc.5.zip) · [Release notes and SHA-256 checksum](https://github.com/AbdurahmanHussein/AI_G5_ML-experiment-Track-Project/releases/tag/v1.0.0-rc.5)

This is the presentation **pre-release**, not the final stable version. Extract the entire ZIP into a new folder and open `MLTrack.exe`. Keep its `app` and `runtime` folders together; no separate Java installation is required.

Start with **Load examples** (30 measured Iris and Wine benchmark runs). Use Previous/Next to browse Saved runs; scroll the surrounding page with the wheel, the Up/Down header controls, or Page Up/Down. Comparison charts and exports cover all matching runs, not merely the visible page.

[RC5 verification and known limitations](docs/qa/rc5-release-verification.md).

## Features

- Add, view, search, edit, and delete experiment records in the console or JavaFX; the desktop supports multi-selection with an exact confirmation list and validated backup before deletion.
- Record decision tree or neural network settings, parameters, and multiple evaluation metrics. Reuse dataset IDs when entering runs.
- Rank trials by a selected metric and view the results in a table, bar chart, and line chart. Filters cover dataset, score, run ID or name, model type, and repeated configurations.
- Load 30 reproducible measured Iris and Wine experiments, separately by model type or together.
- Preview imports, keep existing records or explicitly back up and replace them transactionally. Import current/legacy MLTrack CSV and SQLite archives; export and restore full backups.
- Paginated saved and ranked tables, dataset and metric dropdowns, adaptive bar/line charts, and independent chart navigation.
- Export the current JavaFX ranking as a CSV report for analysis in a spreadsheet or another tool.

## Project structure

- `mltrack.model` contains experiments, datasets, model types, parameters, scores, and shared input validation.
- `mltrack.core` manages runs and implements searches and ranking.
- `mltrack.storage` handles the SQLite archive, CSV backup and restore, and ranked CSV reports.
- `mltrack.console` and `mltrack.gui` provide the two user interfaces.

## Group 5 and how we worked

All six team members worked together on the initial MLTrack code. Abdurahman collected the team's files and used Copilot in VS Code to commit and push them. GitHub lists Copilot as a co-author on the [initial commit](https://github.com/AbdurahmanHussein/AI_G5_ML-experiment-Track-Project/commit/cfc3d8a).

During the early stages, teammates shared their work directly with Abdurahman, who integrated and pushed it to the team repository. Later in development, after the instructor asked everyone to commit and push from their own accounts, team members submitted work through individual commits and pull requests.

**AI assistance disclosure:** ChatGPT/Codex assisted with the pre-release integration, benchmark reproduction script, source modifications, debugging, and automated regression tests. The project coordinator directed the updates, inspected behavior, and exercised the exact packaged application. This assistance is recorded in the RC5 commit history; original team contributions and verification records remain credited below. Instructor feedback and any course-specific requirements will be addressed before the final submission.

| Team member | Contributions |
| --- | --- |
| **Abdurahman Hussein Beriso** | Collected the initial files, coordinated integration and repository updates, worked on the console and persistence, and integrated the JavaFX demo and SQLite release. [CSV persistence PR #1](https://github.com/AbdurahmanHussein/AI_G5_ML-experiment-Track-Project/pull/1), [JavaFX integration PR #6](https://github.com/AbdurahmanHussein/AI_G5_ML-experiment-Track-Project/pull/6), [SQLite release PR #11](https://github.com/AbdurahmanHussein/AI_G5_ML-experiment-Track-Project/pull/11) |
| **Bethelhem Gebretnsae (Betty)** | Co-led the group, checked search ordering during development, and verified JavaFX ranking and CSV export. Reported the chart alignment bug and submitted the Codex-assisted fix. [Ranking checks](docs/qa/betty-ranking-export.md), [chart retest](docs/qa/betty-chart-retest.md), [chart fix PR #10](https://github.com/AbdurahmanHussein/AI_G5_ML-experiment-Track-Project/pull/10) |
| **Bikila Garedow** | Contributed to research and writing, checked how the console displays empty parameter and result sections, and verified that an edited experiment survived a CSV backup and restore into a fresh SQLite archive. [Backup and restore check](docs/qa/bikila-sqlite-restore.md) |
| **Lami Ararso** | Worked on editing and documentation, built the CSV run-count utility, and verified the Windows setup from a clean checkout. Added console troubleshooting and recorded four passing regression tests. [RunCount PR #2](https://github.com/AbdurahmanHussein/AI_G5_ML-experiment-Track-Project/pull/2), [Windows setup check](docs/qa/lami-clean-setup.md) |
| **Sara Eyob** | Led the team, contributed the dataset model during development, and verified CSV validation and SQLite rollback for conflicting dataset names. Added a test fixture and documented the results. [Import rollback check](docs/qa/sara-import-rollback.md), [CSV fixture](tests/fixtures/existing-dataset-conflict.csv) |
| **Yared Cheru** | Added the duplicate-ID smoke test and verified that saved edits are visible in both directions when JavaFX and the console open the same SQLite archive in turn. [Duplicate-ID test PR #3](https://github.com/AbdurahmanHussein/AI_G5_ML-experiment-Track-Project/pull/3), [shared archive check](docs/qa/yared-shared-archive.md) |

## Compare trial examples

**Measured benchmark library:** Open **Experiments → Load examples** and select Decision Tree, Neural Network, or all 30 experiments. These are actual deterministic training and held-out evaluation runs on the public Iris and Wine datasets, not results copied from papers or generated placeholders. See [sources, attribution, methodology, and reproduction](examples/EXAMPLE-SOURCES.md). Experiment IDs 1001–1030 identify these measurements. Use each dataset's `accuracy` or `loss` (held-out multiclass log loss; lower is better) to compare results. Comparisons across different datasets should not be interpreted as generalization superiority.

The historical synthetic CSVs below remain source-repository test fixtures; they are not bundled in the portable app.

Import [the two model examples](examples/model-examples.csv) and compare `IRIS` by `accuracy`. Run 401 is a decision tree with a maximum depth of 4. Run 402 is a neural network with 2 layers. Use the **Model type** filter to show either model.

The synthetic [comparison CSV](examples/comparison-runs.csv) illustrates two datasets, an unlinked run, an unscored run, and repeated tree settings. Import it into a fresh SQLite archive to try these comparisons:

- Choose **6. Compare trials**, enter `IRIS` and `accuracy`, choose higher scores first, then press Enter for no cutoff. Expect IDs 302, 301, 303, and 307. The tied scores are ordered by experiment ID. Runs 301 and 303 share a configuration.
- Enter `IRIS` and `loss`, choose lower scores first, and enter `0.22` as the maximum. Expect IDs 302 and 303.
- Leave the dataset blank and rank by accuracy to include both datasets and the unlinked run.

Metric names are case-insensitive. If a run has multiple entries for one metric, comparison uses its last value. Runs without a finite value for that metric are skipped. Repeated configurations are flagged among ranked runs with the same dataset ID, model type, model size, and parameter name-value pairs. The order of the parameters can differ.

## Run the portable Windows app

Extract the entire Windows ZIP to a folder and open `MLTrack.exe`. Keep the extracted folders together. Java and JavaFX are included. MLTrack creates its archive at `%LOCALAPPDATA%\MLTrack\experiments.sqlite`. Choose **Load examples** to import one model type or both measured benchmark sets; the data and sources are also in the bundled `examples` folder.

To bring over existing runs, go to **Experiments → Import runs** and choose your older MLTrack SQLite file. Look in the old project's working folder or at the path passed to the previous launcher, such as `out/demo.sqlite`. You can also import a CSV backup. Preview the incoming and existing counts; **Keep and import** preserves all saved runs and rejects conflicting IDs or dataset names. Unchanged bundled examples are skipped rather than duplicated. Select **Back up and replace** only if you intend to remove all existing experiments; confirm again, and MLTrack writes and validates a restorable backup in the archive's sibling `backups` folder before performing an atomic replacement. Cancellation, malformed or empty imports, or a failed backup never clear the current archive. To restore a backup, select it through Import runs; do not open untrusted CSV backups in a spreadsheet application.

## Requirements for building from source

- JDK 21 is the team source baseline. Application classes target Java 21.
- Use a JavaFX SDK compatible with your installed JDK; the console needs only the JDK and SQLite driver. The verified Windows RC5 package bundles JDK and JavaFX **27.0.1.1**.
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

Both interfaces default to `%LOCALAPPDATA%\MLTrack\experiments.sqlite` on Windows. Pass a SQLite file path after the application class name to use a different archive. Close one interface before editing the same archive in the other so both open with current data.

## Run the JavaFX interface on Windows

Download and extract the [JavaFX SDK](https://openjfx.io/openjfx-docs/install-javafx) for your operating system. With JavaFX 21, use JDK 21 or newer. From the project root in PowerShell, set `$fx` to the SDK's `lib` folder:

```powershell
$fx = 'C:\path\to\javafx-sdk-21\lib'
.\check-sqlite.cmd
javac --release 21 --module-path $fx --add-modules javafx.controls -sourcepath src -d out src/mltrack/gui/MlTrackApp.java
Copy-Item src/mltrack/gui/sit.css,src/mltrack/gui/Poppins-*.ttf,src/mltrack/gui/Poppins-OFL.txt out/mltrack/gui/
java --enable-native-access=ALL-UNNAMED,javafx.graphics --module-path $fx --add-modules javafx.controls -cp "out;out/sqlite/sqlite-jdbc-3.55.0.0.jar" mltrack.gui.MlTrackApp
```

Select a saved row to inspect its parameters and results.

- Type part of an experiment or model name into **Search** to filter the saved-runs table. Clear it to see every run.
- Select a row and click **Edit**. The form opens with the saved fields and keeps the experiment ID fixed. Click **Save changes** to persist the edit or **Cancel edit** to discard it.
- Ctrl-click separate rows or Shift-click a range within the current page and click **Delete selected**. The confirmation lists exactly those records; **Cancel** leaves them untouched. Confirm **Back up and delete selected** only when all listed rows are intended for removal. Page and search changes clear selections.

## Import and back up an archive

- Choose **Import runs** in the Experiments tab or option **7** in the console to import an MLTrack CSV. Both the original nine-column format and the format with dataset columns are supported. A malformed row, duplicate experiment ID, or conflicting name for a dataset ID rejects the entire import. The source file is kept as it is.
- Choose **Export archive** or console option **8** and give the backup a new filename. The backup contains all runs and their settings, metrics, and dataset links. To restore it, launch MLTrack with a new SQLite file path and import the backup.
- **Export results** on the comparison tab still produces the ranked report. Use **Export archive** for a restorable copy.

Open **Compare trials**, choose saved dataset IDs and metric names from the editable dropdowns (or enter custom values), select the order and any cutoff, and rank runs. Select **Jump to chart** for the charts or **Jump to line** for the line graph. Small result sets sit side by side; larger ones stack, and the line graph grows horizontally while keeping a readable fixed height. Use its horizontal scrollbar or drag within it to view all points. Both saved and ranked tables show eight records per page, with visible range/total and Previous and Next controls. The surrounding page is the sole vertical scroll owner: vertical mouse-wheel/trackpad gestures over tables and charts move that page, and Page Up/Down or the always-visible Up/Down header buttons also navigate it. Horizontal line-chart navigation is retained. Every matching result still appears in the rank pages, charts and exported CSV report.

In **Experiments**, Ctrl-click multiple rows or Shift-click a range. The visible selected count and **Clear selection** control show your selection; changing the search or table page clears it. Edit requires just one selected row. **Delete selected** lists the exact experiment IDs and names, defaults to Cancel, and creates a validated CSV archive backup before deleting all and only those rows in one transaction. With only the comparison sample imported, try `IRIS` with `accuracy` and **Higher is better**. Runs 302, 301, 303, and 307 should appear in order, with 301 and 303 flagged as repeated configurations. **Ctrl + / Ctrl −** zooms the page, **Ctrl + 0** resets it, and the chart controls adjust chart zoom independently.

Choose **Export results** to save the entire current ranking to a new CSV file, regardless of the current table page. It includes position, ID, experiment name, dataset ID, model, parameters, metric, and score. Choose a new filename for each export. Only import archives from trusted sources; CSV cells can contain user-supplied text, so use an appropriate import workflow rather than executing formulas from unknown CSV files.

In the console, update an experiment with option **4**, then select the field to edit. Field **6** links or changes the dataset. Option **5** displays the selected experiment and asks you to type `yes` before deleting it.

## Check SQLite setup on Windows

With JDK 21 on your PATH, run `.\check-sqlite.cmd` from the project root. It opens or creates `experiments.sqlite` and prints its location after checking it. Run it again to verify reopening. Pass a file path as an argument to check a different archive.

The setup command initializes the schema for a new archive and checks an existing archive before reporting that it is ready.

## Build the portable Windows ZIP

From PowerShell, run the SQLite setup command, then build with a Windows JDK and Windows JavaFX SDK for the same CPU architecture.

```powershell
.\check-sqlite.cmd out/sqlite/check.sqlite
.\package-windows.ps1 -Jdk 'C:\path\to\jdk' -JavaFx 'C:\path\to\javafx-sdk\lib'
```

The script prints the path to the ZIP under `out`. Build with JDK 22 or later for the bundled runtime. The application classes target Java 21.

## Run the regression tests

From PowerShell at the repository root, use the [JUnit Console Launcher](https://docs.junit.org/5.13.4/user-guide/#running-tests-console-launcher). The tests use separate temporary databases.

```powershell
.\check-sqlite.cmd out/sqlite/check.sqlite
$junit = 'out/junit-platform-console-standalone-1.13.4.jar'
Invoke-WebRequest 'https://repo.maven.apache.org/maven2/org/junit/platform/junit-platform-console-standalone/1.13.4/junit-platform-console-standalone-1.13.4.jar' -OutFile $junit
$cp = "$junit;out/sqlite/sqlite-jdbc-3.55.0.0.jar"
$tests = (Get-ChildItem tests/mltrack/storage -Filter '*.java' -File).FullName
javac --release 21 -cp $cp -sourcepath src -d out/test $tests
java --enable-native-access=ALL-UNNAMED -jar $junit execute --class-path "out/test;out/sqlite/sqlite-jdbc-3.55.0.0.jar" --scan-class-path --fail-if-no-tests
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

- Add standalone model and dataset registration with reusable records.
- Expand automated tests for JavaFX workflows.
- Support additional machine learning model types.
