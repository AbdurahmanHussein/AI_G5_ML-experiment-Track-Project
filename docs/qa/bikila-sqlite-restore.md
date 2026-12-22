JavaFX SQLite backup and restore test

I tested candidate commit b875f4f on Windows with JDK 27 and JavaFX 21.0.2. I used a separate SQLite archive and the sample file examples/comparison-runs.csv.

Sample import passed. All seven runs, IDs 301–307, appeared in the saved-runs table.

Duplicate import passed. Importing the same CSV again returned Import failed: CSV row 2: Duplicate experiment ID: 301. The table still contained seven runs.

Edit and restart passed. I changed run 302’s accuracy from 0.94 to 0.97 and kept its loss at 0.15. Both values appeared after I closed and reopened the original archive.

Backup and restore passed. I exported bikila-backup.csv and imported it into a fresh bikila-restored.sqlite archive. All seven runs appeared. Run 302 still showed accuracy 0.97 and loss 0.15.

During the restore test, PowerShell opened in C:\Windows\System32, so .\Open-MLTrack.cmd restore could not find the launcher. Running it from the test folder, or using its full path, opened the restore archive.
