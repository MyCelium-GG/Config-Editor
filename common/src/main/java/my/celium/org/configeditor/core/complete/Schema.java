package my.celium.org.configeditor.core.complete;

import java.util.ArrayList;
import java.util.List;

/** Every setting of one mod's config file. Categories are one level deep, like Mycel writes them. */
public record Schema(String name, List<Field> fields) {
    /** Mycel's own bookkeeping key; always allowed, never suggested. */
    public static final String VERSION_KEY = "mycel_config_version";

    public Schema {
        fields = List.copyOf(fields);
    }

    public List<Field> in(String category) {
        List<Field> out = new ArrayList<>();
        for (Field f : fields) {
            if (f.category().equals(category)) {
                out.add(f);
            }
        }
        return out;
    }

    public Field find(String category, String key) {
        for (Field f : fields) {
            if (f.category().equals(category) && f.key().equals(key)) {
                return f;
            }
        }
        return null;
    }

    public boolean isCategory(String key) {
        for (Field f : fields) {
            if (!f.category().isEmpty() && f.category().equals(key)) {
                return true;
            }
        }
        return false;
    }

    public List<String> categories() {
        List<String> out = new ArrayList<>();
        for (Field f : fields) {
            if (!f.category().isEmpty() && !out.contains(f.category())) {
                out.add(f.category());
            }
        }
        return out;
    }
}
