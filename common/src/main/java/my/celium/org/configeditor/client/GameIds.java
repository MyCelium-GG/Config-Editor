package my.celium.org.configeditor.client;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import my.celium.org.configeditor.core.complete.IdEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Every name the game knows (items, blocks, entities, sounds, effects, and in a world also
 * biomes, enchantments, dimensions...), for completing values like {@code minecraft:diamond}.
 * Built once, and again when a world with its own registries is joined or left.
 */
final class GameIds {
    /** The kinds players type in configs most, listed first when a name has several. */
    private static final List<String> ORDER = List.of("item", "block", "entity_type", "mob_effect", "enchantment",
            "worldgen/biome", "sound_event", "particle_type", "dimension");

    private static List<IdEntry> cached;
    private static Object cachedFor;

    private GameIds() {
    }

    static synchronized List<IdEntry> get() {
        ClientPacketListener conn = Minecraft.getInstance().getConnection();
        Object key = conn == null ? "none" : conn;
        if (cached == null || cachedFor != key) {
            try {
                cached = build(conn);
            } catch (RuntimeException | LinkageError e) {
                cached = List.of();
            }
            cachedFor = key;
        }
        return cached;
    }

    private static List<IdEntry> build(ClientPacketListener conn) {
        Map<String, List<String>> kinds = new LinkedHashMap<>();
        Map<String, Item> icons = new LinkedHashMap<>();
        for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
            add(registry, kinds, icons);
        }
        if (conn != null) {
            conn.registryAccess().registries().forEach(entry -> add(entry.value(), kinds, icons));
        }
        List<IdEntry> out = new ArrayList<>(kinds.size());
        for (Map.Entry<String, List<String>> e : kinds.entrySet()) {
            List<String> k = e.getValue();
            k.sort((a, b) -> Integer.compare(rank(a), rank(b)));
            List<String> words = new ArrayList<>();
            for (String s : k) {
                String w = word(s);
                if (!words.contains(w)) {
                    words.add(w);
                }
                if (words.size() == 3) {
                    break;
                }
            }
            out.add(new IdEntry(e.getKey(), String.join(", ", words), icons.get(e.getKey())));
        }
        return List.copyOf(out);
    }

    private static void add(Registry<?> registry, Map<String, List<String>> kinds, Map<String, Item> icons) {
        String type = registry.key().identifier().getPath();
        for (Identifier id : registry.keySet()) {
            String name = id.toString();
            List<String> list = kinds.computeIfAbsent(name, n -> new ArrayList<>(2));
            if (!list.contains(type)) {
                list.add(type);
            }
            if (!icons.containsKey(name)) {
                Object value = registry.getValue(id);
                if (value instanceof Item item && item != Items.AIR) {
                    icons.put(name, item);
                } else if (value instanceof net.minecraft.world.level.block.Block block) {
                    Item item = block.asItem();
                    if (item != Items.AIR && item instanceof BlockItem) {
                        icons.put(name, item);
                    }
                }
            }
        }
    }

    private static int rank(String type) {
        int i = ORDER.indexOf(type);
        return i < 0 ? ORDER.size() : i;
    }

    /** "entity_type" -> "Entity", "worldgen/biome" -> "Biome". */
    private static String word(String type) {
        return switch (type) {
            case "entity_type" -> "Entity";
            case "mob_effect" -> "Effect";
            case "sound_event" -> "Sound";
            case "particle_type" -> "Particle";
            case "block_entity_type" -> "Block entity";
            default -> {
                String last = type.substring(type.lastIndexOf('/') + 1).replace('_', ' ');
                yield last.isEmpty() ? type : last.substring(0, 1).toUpperCase(Locale.ROOT) + last.substring(1);
            }
        };
    }
}
