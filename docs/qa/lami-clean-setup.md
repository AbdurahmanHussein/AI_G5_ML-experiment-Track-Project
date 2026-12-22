I verified the MLTrack setup on Windows using a clean checkout of `main` at `8efa294`. I used Windows PowerShell 5.1, JDK 27, JavaFX 21.0.2, and JUnit Console Launcher 1.13.4. I compiled the application with `--release 21`.

- **SQLite setup passed.** Running `.\check-sqlite.cmd` printed `SQLite archive ready` and created `experiments.sqlite` in the checkout.
- **Console launch passed after retrying.** The first launch using `java` stayed blank. I retried with `java.exe` directly from the JDK's `bin` folder. The menu opened, option `2` displayed `No experiments available.`, and option `0` exited normally.
- **JavaFX launch passed.** The window opened with the same `experiments.sqlite` path and displayed `No saved runs`.
- **Regression tests passed.** `SqliteArchiveTest` reported **4 successful tests and 0 failures**. JUnit printed a reflection warning on JDK 27 and completed the run.
