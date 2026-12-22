package mltrack.model;

public final class Dataset {
    private final String id;
    private final String name;

    public Dataset(String id, String name) {
        this.id = required(id, "Dataset ID");
        this.name = required(name, "Dataset Name");
    }

    private static String required(String value, String field) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(field + " is required");
        }
        return value.trim();
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}
