package my.celium.org.configeditor.core;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import my.celium.org.configeditor.core.syntax.Language;

/**
 * The files the editor shows: the game folder as a tree, holding only text files the editor can
 * open and the folders that contain some. Folders are read when first opened, so a huge "saves"
 * folder costs nothing until the player looks inside.
 */
public final class FileTree {
    /** Folders never shown: game files, caches and jars, never config. */
    private static final Set<String> SKIP = Set.of("libraries", "versions", "assets", "natives", "mods", "jre", "runtime",
            "crash-reports", "screenshots", "resourcepacks", "shaderpacks", "texturepacks", "backups", "region", "entities",
            "poi", "DIM-1", "DIM1", "playerdata", "stats", "advancements", "data", "datapacks", "node_modules", "cache", ".cache",
            ".git", ".gradle", ".fabric", ".mixin.out", "configeditor", "logs", "debug", "downloads", "replay_recordings",
            "schematics", "XaeroWorldMap", ".connector");
    /** How deep and how wide the "does this folder hold any text file" probe may look. */
    private static final int PROBE_DEPTH = 4;
    private static final int PROBE_BUDGET = 1500;

    private final Path root;
    private final Node top;

    /** A file or folder in the tree. */
    public static final class Node {
        public final Path path;
        public final String name;
        public final boolean folder;
        public final int depth;
        private List<Node> children;
        public boolean open;

        Node(Path path, String name, boolean folder, int depth) {
            this.path = path;
            this.name = name;
            this.folder = folder;
            this.depth = depth;
        }

        public boolean loaded() {
            return children != null;
        }
    }

    public FileTree(Path root) {
        this.root = root.toAbsolutePath().normalize();
        this.top = new Node(this.root, "", true, -1);
        this.top.open = true;
    }

    public Path root() {
        return root;
    }

    /** The path relative to the game folder, with '/' separators. */
    public String relative(Path path) {
        Path abs = path.toAbsolutePath().normalize();
        if (!abs.startsWith(root)) {
            return abs.toString();
        }
        return root.relativize(abs).toString().replace('\\', '/');
    }

    /** Whether a path lies inside the game folder (the editor never opens anything else). */
    public boolean contains(Path path) {
        return path.toAbsolutePath().normalize().startsWith(root);
    }

    /** The rows to draw: every node under open folders, in order. */
    public List<Node> visibleRows() {
        List<Node> rows = new ArrayList<>();
        addRows(top, rows);
        return rows;
    }

    private void addRows(Node node, List<Node> rows) {
        for (Node child : children(node)) {
            rows.add(child);
            if (child.folder && child.open) {
                addRows(child, rows);
            }
        }
    }

    public List<Node> children(Node node) {
        if (node.children == null) {
            node.children = list(node);
        }
        return node.children;
    }

    /** Forgets what was read, so new and deleted files show up; folders stay open. */
    public void refresh() {
        refresh(top);
    }

    private void refresh(Node node) {
        if (node.children == null) {
            return;
        }
        List<Node> old = node.children;
        node.children = list(node);
        for (Node fresh : node.children) {
            for (Node was : old) {
                if (was.path.equals(fresh.path) && was.folder && fresh.folder) {
                    fresh.open = was.open;
                    fresh.children = was.children;
                    refresh(fresh);
                }
            }
        }
    }

    /** Opens the folders down to a file, so it can be shown selected. */
    public void reveal(Path file) {
        Path rel = root.relativize(file.toAbsolutePath().normalize());
        Node node = top;
        for (int i = 0; i < rel.getNameCount() - 1; i++) {
            Node next = null;
            for (Node child : children(node)) {
                if (child.folder && child.name.equals(rel.getName(i).toString())) {
                    next = child;
                    break;
                }
            }
            if (next == null) {
                return;
            }
            next.open = true;
            node = next;
        }
    }

    /** Opens the "config" folder on start, where nearly every mod keeps its settings. */
    public void openDefaults() {
        for (Node child : children(top)) {
            if (child.folder && (child.name.equals("config") || child.name.equals("defaultconfigs"))) {
                child.open = true;
            }
        }
    }

    private List<Node> list(Node node) {
        List<Node> out = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(node.path)) {
            int count = 0;
            for (Path child : stream) {
                if (++count > 5000) {
                    break;
                }
                String name = child.getFileName().toString();
                if (Files.isDirectory(child)) {
                    if (skipFolder(name, node.depth + 1) || !holdsText(child)) {
                        continue;
                    }
                    out.add(new Node(child, name, true, node.depth + 1));
                } else if (Language.isEditable(name) && !name.endsWith(".tmp") && Files.isRegularFile(child)) {
                    out.add(new Node(child, name, false, node.depth + 1));
                }
            }
        } catch (IOException | SecurityException e) {
            // Unreadable folder: show it empty.
        }
        out.sort(ORDER);
        return out;
    }

    private static final Comparator<Node> ORDER = Comparator
            .comparing((Node n) -> !n.folder)
            .thenComparing((Node n) -> !n.name.equals("config"))
            .thenComparing(n -> n.name.toLowerCase(Locale.ROOT));

    private static boolean skipFolder(String name, int depth) {
        if (name.startsWith(".")) {
            return true;
        }
        // Deeper down only skip what is surely not config (world data, caches).
        return depth == 0 ? SKIP.contains(name) : SKIP.contains(name) && !name.equals("data") && !name.equals("mods");
    }

    /** Whether a folder holds at least one text file the editor opens, looking a few levels down. */
    private static boolean holdsText(Path folder) {
        Deque<Path> queue = new ArrayDeque<>();
        Deque<Integer> depths = new ArrayDeque<>();
        queue.add(folder);
        depths.add(0);
        int budget = PROBE_BUDGET;
        while (!queue.isEmpty() && budget > 0) {
            Path dir = queue.poll();
            int depth = depths.poll();
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
                for (Path child : stream) {
                    if (--budget <= 0) {
                        // Too big to be sure: show it rather than hide a config.
                        return true;
                    }
                    String name = child.getFileName().toString();
                    if (Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS)) {
                        if (depth + 1 < PROBE_DEPTH && !skipFolder(name, 1)) {
                            queue.add(child);
                            depths.add(depth + 1);
                        }
                    } else if (Language.isEditable(name)) {
                        return true;
                    }
                }
            } catch (IOException | SecurityException e) {
                // Skip unreadable folders.
            }
        }
        return false;
    }

    /**
     * Files whose path matches every word of {@code query} (case ignored), best first: name matches
     * before folder matches, then shorter paths.
     */
    public List<Path> search(String query, int limit) {
        String[] words = query.toLowerCase(Locale.ROOT).trim().split("\\s+");
        List<Path> hits = new ArrayList<>();
        if (words.length == 0 || words[0].isEmpty()) {
            return hits;
        }
        Deque<Path> queue = new ArrayDeque<>();
        Deque<Integer> depths = new ArrayDeque<>();
        queue.add(root);
        depths.add(0);
        int budget = 30000;
        while (!queue.isEmpty() && budget > 0 && hits.size() < 2000) {
            Path dir = queue.poll();
            int depth = depths.poll();
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
                for (Path child : stream) {
                    if (--budget <= 0) {
                        break;
                    }
                    String name = child.getFileName().toString();
                    if (Files.isDirectory(child, LinkOption.NOFOLLOW_LINKS)) {
                        if (depth < 8 && !skipFolder(name, depth)) {
                            queue.add(child);
                            depths.add(depth + 1);
                        }
                    } else if (Language.isEditable(name) && !name.endsWith(".tmp")) {
                        String rel = relative(child).toLowerCase(Locale.ROOT);
                        boolean all = true;
                        for (String word : words) {
                            if (!rel.contains(word)) {
                                all = false;
                                break;
                            }
                        }
                        if (all) {
                            hits.add(child);
                        }
                    }
                }
            } catch (IOException | SecurityException e) {
                // Skip unreadable folders.
            }
        }
        String first = words[0];
        hits.sort(Comparator
                .comparing((Path p) -> !p.getFileName().toString().toLowerCase(Locale.ROOT).startsWith(first))
                .thenComparing(p -> !p.getFileName().toString().toLowerCase(Locale.ROOT).contains(first))
                .thenComparingInt(p -> relative(p).length())
                .thenComparing(p -> relative(p).toLowerCase(Locale.ROOT)));
        return hits.size() > limit ? new ArrayList<>(hits.subList(0, limit)) : hits;
    }
}
