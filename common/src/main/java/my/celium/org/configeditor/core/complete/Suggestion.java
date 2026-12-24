package my.celium.org.configeditor.core.complete;

/**
 * One line of the popup.
 *
 * @param label      what the list shows (and what is matched against the typed text)
 * @param insert     what replaces the typed text
 * @param kind       decides the little badge in front
 * @param detail     short faint text on the right
 * @param doc        longer help for the side panel, or empty
 * @param icon       an item to draw instead of the badge, or {@code null}
 * @param caretBack  after inserting, move the caret this many chars back from the insert's end
 * @param select     then select this many chars before the caret (so typing replaces a default)
 * @param reopen     open the popup again right away (a key was inserted, now pick its value)
 * @param rank       lower comes first when the match is equally good
 * @param score      how well the typed text matched (lower is better), set by the completer
 * @param hits       indexes into {@code label} of the matched characters, for highlighting
 */
public record Suggestion(String label, String insert, Kind kind, String detail, String doc, Object icon,
                         int caretBack, int select, boolean reopen, int rank, int score, int[] hits) {

    public enum Kind { SETTING, CATEGORY, VALUE, ID, KEY, WORD }

    public static Suggestion of(String label, String insert, Kind kind, String detail, String doc, int rank) {
        return new Suggestion(label, insert, kind, detail, doc, null, 0, 0, false, rank, 0, new int[0]);
    }

    public Suggestion withIcon(Object icon) {
        return new Suggestion(label, insert, kind, detail, doc, icon, caretBack, select, reopen, rank, score, hits);
    }

    public Suggestion withCaret(int caretBack, int select, boolean reopen) {
        return new Suggestion(label, insert, kind, detail, doc, icon, caretBack, select, reopen, rank, score, hits);
    }

    Suggestion matched(int score, int[] hits) {
        return new Suggestion(label, insert, kind, detail, doc, icon, caretBack, select, reopen, rank, score, hits);
    }
}
