I verified that JavaFX and the console can read each other’s saved changes when opened in turn with the same SQLite file, `yared-shared.sqlite`.

1. **JavaFX to console.** I imported `examples/comparison-runs.csv` into an empty test archive. JavaFX reported seven imported experiments. I changed run 302’s accuracy from `0.94` to `0.96`, saved it, and closed JavaFX. In the console, I searched for `Iris Network` and confirmed run 302 showed accuracy `0.96` and loss `0.15`.
2. **Console to JavaFX.** I renamed run 302 to `Iris Network QA` in the console and exited. I reopened the same archive in JavaFX and searched for the new name. Run 302 appeared as `Iris Network QA` and still showed accuracy `0.96` and loss `0.15`.

Both checks passed.
