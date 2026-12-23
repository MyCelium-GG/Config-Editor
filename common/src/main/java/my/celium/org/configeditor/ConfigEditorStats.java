package my.celium.org.configeditor;

import my.celium.org.stats.ModStats;

/**
 * Anonymous stats for the FastStats project {@code configeditor}, sent through Mycel under its
 * consent: which themes and file formats people use. Never file names or contents.
 */
public final class ConfigEditorStats {
    /** Project token from faststats.dev (public, ships in the jar). Empty until the project exists. */
    private static final String TOKEN = "";

    private static volatile ModStats stats;

    private ConfigEditorStats() {
    }

    static void start() {
        if (TOKEN.isEmpty()) {
            return;
        }
        stats = ModStats.builder(ConfigEditorMod.META, TOKEN)
                .counters("formats")
                .counters("saves")
                .errors("my.celium.org.configeditor.")
                .start();
    }

    /** Counts a file opened, by format. */
    public static void opened(String format) {
        ModStats current = stats;
        if (current != null) {
            current.count("formats", format);
        }
    }

    /** Counts a save, by format. */
    public static void saved(String format) {
        ModStats current = stats;
        if (current != null) {
            current.count("saves", format);
        }
    }
}
