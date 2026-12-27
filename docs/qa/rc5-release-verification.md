# MLTrack v1.0.0-rc.5 release verification

This Windows pre-release is prepared for the CS 2010 final-project presentation, not the first stable release. Instructor comments will be addressed before the final submission.

## Exact artifact

- Release: [MLTrack v1.0.0-rc.5 (ማለTrack) for Windows](https://github.com/AbdurahmanHussein/AI_G5_ML-experiment-Track-Project/releases/tag/v1.0.0-rc.5)
- Tagged candidate commit: [04d8c46d1a75eaf6cdac7b6dbaf12fc266a0f883](https://github.com/AbdurahmanHussein/AI_G5_ML-experiment-Track-Project/commit/04d8c46d1a75eaf6cdac7b6dbaf12fc266a0f883)
- Windows ZIP: [MLTrack-Windows-v1.0.0-rc.5.zip](https://github.com/AbdurahmanHussein/AI_G5_ML-experiment-Track-Project/releases/download/v1.0.0-rc.5/MLTrack-Windows-v1.0.0-rc.5.zip), 48,731,092 bytes
- SHA-256: `54E48C8099C3FAEBF0E7FD77CE163E38C75A760B20C330CEEF7E29DA774282FA`
- [Checksum file](https://github.com/AbdurahmanHussein/AI_G5_ML-experiment-Track-Project/releases/download/v1.0.0-rc.5/MLTrack-Windows-v1.0.0-rc.5.zip.sha256)

GitHub's asset metadata matched the exact ZIP size and SHA-256, as well as the checksum file's own digest. All 36 application class files were independently recompiled from the tagged source and byte-matched against the actual packaged application JAR. Packaged example files, the provenance document, reproduction script and then-current README also matched. No student or real experiment database is included.

## Checks completed

| Area | Result |
| --- | --- |
| SQLite storage | 16 tests passed, including legacy import, validation, duplicate/conflict handling, atomic replacement, selected IDs, verified backup/restore, stale selection, injected write failures and rollback. |
| Original comparison charts | 9 regression phases passed, including filter/cutoff, repeated configurations, dark theme, zoom, and empty results. |
| Adaptive chart layout | 10 phases passed, including 1, 2, 8, 15, 30, 38 and 60 scored records, 850px-wide resize, chart zoom and filtered/empty results. |
| Actual benchmark data | 30 measured runs (15 of each model) exactly reproduced by the documented script. See [source provenance](../../examples/EXAMPLE-SOURCES.md). |
| Packaged desktop workflow | Fresh startup, import, page navigation and full count, selection/cancel/delete, validated backup restore, 38-row ranking/chart/export consistency, wheel/event stress, and restart persistence verified in isolated archives. |
| Native Windows launcher | Exact extracted executable ran with its bundled Java/JavaFX/SQLite components without a system Java installation; project coordinator also exercised the app on Windows. |
| Source and package | Source matched exact tested binaries and GitHub assets. No source code was changed after tagging for the release. |

The saved and ranked tables now paginate eight visible rows at a time rather than competing with the surrounding vertical page. The full ranking and exported report are independent of the selected table page. Native wheel input was observed in a ranked-table test; saved-table Robot events did not reliably reach the Windows test scene, so deterministic JavaFX input and actual control actions were verified as well. The project coordinator subsequently tested the native app using the isolated 30-record archive. More physical-device coverage remains useful before a stable release.

## Runtime and security notes

The package bundles JDK and JavaFX 27.0.1.1 and SQLite JDBC 3.55.0.0, with third-party notices. Runtime versions and official security release information were checked on 28 December 2026 EAT: [Oracle JDK security release](https://www.oracle.com/java/technologies/javase/27-0-1-1-relnotes.html), [JavaFX downloads and licensing](https://www.oracle.com/java/technologies/downloads/javafx/), [Xerial JDBC releases](https://github.com/xerial/sqlite-jdbc/releases), [SQLite CVE status](https://www.sqlite.org/cves.html). The bundled SQLite driver is newer than fixes for the known [JDBC URL vulnerability](https://github.com/advisories/GHSA-6phf-6h5g-97j2), and SQLite's native 3.55.0 release follows the fixes currently listed. Dependency versions and verified runtime files have not changed from the previously tested package.

Application import is local; it uses controlled paths, prepared statements, read-only/query-only archive handling and restricted trusted schema, input validation, explicit destructive confirmations and transactional backups. Use only trusted local archives. This review is not a guarantee against all vulnerabilities; review the next runtime security update before stable release.

## Development disclosure

ChatGPT/Codex assisted the benchmark reproduction script, pre-release integration changes, debugging and regression-test development under the project coordinator's direction. The actual 30 results were executed and reproduced, not fabricated. Original team contribution records are preserved in the [README](../../README.md) and this QA directory.