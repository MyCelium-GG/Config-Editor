package my.celium.org.configeditor.core.complete;

import java.util.List;

import my.celium.org.configeditor.core.Pos;

/**
 * What the popup offers and where an accepted line goes: it replaces columns {@code start..end}
 * of {@code line}. {@code commaAt} (or {@code null}) is where a missing comma goes before it, and
 * {@code commaAfter} adds one after it, so accepting never leaves broken JSON behind.
 */
public record Completion(int line, int start, int end, String prefix, List<Suggestion> items,
                         Pos commaAt, boolean commaAfter) {
}
