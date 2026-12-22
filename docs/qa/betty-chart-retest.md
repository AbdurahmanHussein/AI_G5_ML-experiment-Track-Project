I retested MLTrack on Windows using a local build with the uncommitted chart-label fix. I loaded `examples/comparison-runs.csv` into a fresh SQLite test archive.

- **All-dataset accuracy.** With **Higher is better** and no cutoff, the table and chart showed six runs in this order: 305, 302, 301, 303, 307, 306.
- **IRIS accuracy.** I entered `IRIS` and clicked **Compare** again in the same window. The stale labels `#305` and `#306` disappeared. The table and `betty-retest-accuracy.csv` matched in Excel: 302 (0.94), 301 (0.91), 303 (0.91), and 307 (0.88), in that order. The chart still showed a vertical alignment issue in this view. The `#302` label appeared beside the second bar, while the top bar represented the `0.94` score.
- **IRIS loss.** With **Lower is better** and a maximum score of `0.22`, the table, chart, and `betty-retest-loss.csv` showed 302 (0.15) followed by 303 (0.21). I checked both exported rows in Excel.

Both CSV exports passed. The stale-label issue did not recur in this retest. The IRIS accuracy bar alignment still needs a follow-up.
