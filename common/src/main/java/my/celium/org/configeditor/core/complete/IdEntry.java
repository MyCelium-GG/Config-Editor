package my.celium.org.configeditor.core.complete;

/**
 * A name the game knows, like {@code minecraft:diamond}: what kind of thing it is ("Item, Block")
 * and something to draw next to it (an item, opaque here so this package needs no game classes).
 */
public record IdEntry(String id, String kind, Object icon) {
}
