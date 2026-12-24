package my.celium.org.configeditor.core.complete;

import java.util.List;
import java.util.Set;

import my.celium.org.configeditor.core.Pos;

/**
 * What the caret is in the middle of.
 *
 * @param where       typing a key, a value, or neither
 * @param path        the keys of the groups around it ({@code []} at the top, {@code ["sidebar"]} inside "sidebar")
 * @param key         for a value: the key it belongs to (for a list item: the list's key)
 * @param prefix      what was typed so far (without the opening quote)
 * @param line        the caret's line
 * @param start       first column the suggestion replaces (an opening quote included)
 * @param end         column after the last one it replaces (a closing quote included)
 * @param quote       the quote char the typed text is in, or 0
 * @param present     keys the group already has (the one being typed left out)
 * @param inList      the value is an item of a list
 * @param separatorFollows a ':' or '=' already comes after the key, so only the key is inserted
 * @param commaAt     where a missing comma before goes, or {@code null}
 * @param commaAfter  something follows that needs a comma after the insert
 */
public record Context(Where where, List<String> path, String key, String prefix, int line, int start, int end,
                      char quote, Set<String> present, boolean inList, boolean separatorFollows,
                      Pos commaAt, boolean commaAfter) {

    public enum Where { KEY, VALUE, NONE }

    static Context none(int line, int col) {
        return new Context(Where.NONE, List.of(), null, "", line, col, col, (char) 0, Set.of(), false, false, null, false);
    }
}
