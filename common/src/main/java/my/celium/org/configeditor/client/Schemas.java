package my.celium.org.configeditor.client;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.google.gson.JsonArray;
import com.google.gson.JsonPrimitive;

import my.celium.org.Mycel;
import my.celium.org.config.ConfigValue;
import my.celium.org.config.MycelConfig;
import my.celium.org.configeditor.core.complete.Field;
import my.celium.org.configeditor.core.complete.Schema;

/**
 * The settings of every mod that uses Mycel's config, found by the config file's path. Mods
 * register their configs while the game starts, so the list never changes after that.
 */
final class Schemas {
    private static final Map<Path, Optional<Schema>> CACHE = new HashMap<>();

    private Schemas() {
    }

    static synchronized Schema forFile(Path file) {
        if (file == null) {
            return null;
        }
        Path key = file.toAbsolutePath().normalize();
        return CACHE.computeIfAbsent(key, Schemas::build).orElse(null);
    }

    private static Optional<Schema> build(Path file) {
        try {
            for (MycelConfig config : Mycel.getConfigs()) {
                Path own = config.file();
                if (own != null && own.toAbsolutePath().normalize().equals(file)) {
                    List<Field> fields = new ArrayList<>();
                    for (ConfigValue<?> value : config.values()) {
                        Field f = field(value);
                        if (f != null) {
                            fields.add(f);
                        }
                    }
                    return Optional.of(new Schema(config.metadata().name(), fields));
                }
            }
        } catch (RuntimeException | LinkageError e) {
            // An older Mycel or a broken config: no suggestions beats a crash.
        }
        return Optional.empty();
    }

    private static Field field(ConfigValue<?> v) {
        String cat = v.category() == null ? "" : v.category();
        String desc = v.description();
        if (v instanceof ConfigValue.BooleanValue b) {
            return new Field(cat, v.key(), Field.Type.BOOLEAN, String.valueOf(b.getDefault()), desc, 0, 0, null, 0);
        }
        if (v instanceof ConfigValue.IntegerValue i) {
            return new Field(cat, v.key(), Field.Type.INTEGER, String.valueOf(i.getDefault()), desc, i.min(), i.max(), null, 0);
        }
        if (v instanceof ConfigValue.LongValue l) {
            return new Field(cat, v.key(), Field.Type.INTEGER, String.valueOf(l.getDefault()), desc, l.min(), l.max(), null, 0);
        }
        if (v instanceof ConfigValue.DoubleValue d) {
            return new Field(cat, v.key(), Field.Type.DECIMAL, Field.number(d.getDefault()), desc, d.min(), d.max(), null, 0);
        }
        if (v instanceof ConfigValue.StringValue s) {
            return new Field(cat, v.key(), Field.Type.TEXT, new JsonPrimitive(s.getDefault()).toString(), desc, 0, 0, null, s.maxLength());
        }
        if (v instanceof ConfigValue.EnumValue<?> e) {
            List<String> names = new ArrayList<>();
            for (Enum<?> c : e.constants()) {
                names.add(c.name());
            }
            return new Field(cat, v.key(), Field.Type.CHOICE, new JsonPrimitive(((Enum<?>) e.getDefault()).name()).toString(), desc, 0, 0, names, 0);
        }
        if (v instanceof ConfigValue.StringListValue list) {
            JsonArray array = new JsonArray();
            for (String s : list.getDefault()) {
                array.add(s);
            }
            return new Field(cat, v.key(), Field.Type.TEXT_LIST, array.toString().replace("\",\"", "\", \""), desc, 0, 0, null, 0);
        }
        return null;
    }
}
