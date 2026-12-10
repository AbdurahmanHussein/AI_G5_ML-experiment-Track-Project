import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

final class SqliteArchive {
    private SqliteArchive() {}

    static Connection open(Path path) throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + path.toAbsolutePath().toUri());
        try (var statement = connection.createStatement()) {
            statement.execute("PRAGMA foreign_keys = ON");
            return connection;
        } catch (SQLException error) {
            try {
                connection.close();
            } catch (SQLException closeError) {
                error.addSuppressed(closeError);
            }
            throw error;
        }
    }

    public static void main(String[] args) {
        Path path = Path.of(args.length == 0 ? "experiments.sqlite" : args[0]).toAbsolutePath().normalize();
        boolean newArchive = Files.notExists(path);
        try {
            if (Files.exists(path) && !Files.isRegularFile(path)) {
                throw new IOException("Choose a file path for the archive.");
            }
            try (var connection = open(path); var statement = connection.createStatement()) {
                if (newArchive) {
                    // Write a database header without installing a schema.
                    statement.execute("PRAGMA user_version = 0");
                }
                try (var result = statement.executeQuery("PRAGMA quick_check")) {
                    if (!result.next() || !"ok".equals(result.getString(1))) {
                        throw new SQLException("SQLite archive integrity check failed.");
                    }
                }
            }
            System.out.println("SQLite archive ready: " + path);
        } catch (SQLException | IOException error) {
            System.err.println("Could not open the SQLite archive: " + error.getMessage());
            System.exit(1);
        }
    }
}
