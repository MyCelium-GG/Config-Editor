package my.celium.org.configeditor.core;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import my.celium.org.configeditor.core.syntax.Highlighting;
import my.celium.org.configeditor.core.syntax.Language;
import my.celium.org.configeditor.core.syntax.Problem;
import my.celium.org.configeditor.core.syntax.Syntax;

/**
 * One open file: its text, how it was stored (encoding, BOM, line breaks, so saving writes it back
 * the same way), its colors and its problems. Saving is atomic: the new text goes to a temporary
 * file first, so a crash mid-save never leaves half a config behind.
 */
public final class Document {
    /** Files above this size are not opened; nobody edits such files by hand and drawing them would stall the game. */
    public static final long MAX_BYTES = 4L * 1024 * 1024;
    private static final int BACKUPS_KEPT = 10;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");

    private final Path path;
    private final String relative;
    private final Language language;
    private final Syntax syntax;
    private final TextBuffer buffer;
    private final Highlighting highlighting;
    private String lineBreak;
    private boolean bom;
    private Charset charset;
    private FileTime modified;
    private long size;

    private int checkedRevision = -1;
    private List<Problem> problems = List.of();
    private int coloredRevision = -1;

    private Document(Path path, String relative, Language language, Loaded loaded) {
        this.path = path;
        this.relative = relative;
        this.language = language;
        this.syntax = language.syntax();
        this.buffer = new TextBuffer(loaded.text);
        this.highlighting = new Highlighting(syntax);
        take(loaded);
    }

    private void take(Loaded loaded) {
        this.lineBreak = loaded.lineBreak;
        this.bom = loaded.bom;
        this.charset = loaded.charset;
        this.modified = loaded.modified;
        this.size = loaded.size;
    }

    /** The result of reading a file: the text and how it was stored. */
    private record Loaded(String text, String lineBreak, boolean bom, Charset charset, FileTime modified, long size) {
    }

    /** Opening failed, with a reason a player understands. */
    public static final class OpenException extends Exception {
        public OpenException(String message) {
            super(message);
        }
    }

    public static Document open(Path path, String relative) throws OpenException {
        Language language = Language.forFile(path.getFileName().toString());
        if (language == null) {
            language = Language.TEXT;
        }
        return new Document(path, relative, language, read(path));
    }

    private static Loaded read(Path path) throws OpenException {
        try {
            if (!Files.isRegularFile(path)) {
                throw new OpenException("The file no longer exists.");
            }
            long size = Files.size(path);
            if (size > MAX_BYTES) {
                throw new OpenException("This file is too big to edit here (" + (size / 1024) + " KB, the limit is "
                        + (MAX_BYTES / 1024) + " KB).");
            }
            FileTime modified = Files.getLastModifiedTime(path);
            byte[] bytes = Files.readAllBytes(path);
            return decode(bytes, modified, bytes.length);
        } catch (IOException e) {
            throw new OpenException("Could not read the file: " + reason(e));
        }
    }

    static Loaded decode(byte[] bytes, FileTime modified, long size) throws OpenException {
        int probe = Math.min(bytes.length, 8192);
        for (int i = 0; i < probe; i++) {
            if (bytes[i] == 0) {
                throw new OpenException("This is not a text file (it holds binary data), so it can't be edited here.");
            }
        }
        boolean bom = bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF;
        int offset = bom ? 3 : 0;
        Charset charset = StandardCharsets.UTF_8;
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset)).toString();
        } catch (CharacterCodingException e) {
            // Not UTF-8: read it byte for byte (ISO-8859-1), which saves back exactly as it was.
            charset = StandardCharsets.ISO_8859_1;
            text = new String(bytes, offset, bytes.length - offset, StandardCharsets.ISO_8859_1);
        }
        int crlf = 0;
        int lf = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                if (i > 0 && text.charAt(i - 1) == '\r') {
                    crlf++;
                } else {
                    lf++;
                }
            }
        }
        String lineBreak = crlf > lf ? "\r\n" : "\n";
        text = text.replace("\r\n", "\n").replace('\r', '\n');
        return new Loaded(text, lineBreak, bom, charset, modified, size);
    }

    // ---- state ----

    public Path path() {
        return path;
    }

    public String relative() {
        return relative;
    }

    public String name() {
        return path.getFileName().toString();
    }

    public Language language() {
        return language;
    }

    public Syntax syntax() {
        return syntax;
    }

    public TextBuffer buffer() {
        return buffer;
    }

    public boolean dirty() {
        return buffer.dirty();
    }

    public String lineBreakName() {
        return lineBreak.equals("\r\n") ? "CRLF" : "LF";
    }

    public String charsetName() {
        return (charset == StandardCharsets.UTF_8 ? "UTF-8" : "ISO-8859-1") + (bom ? " BOM" : "");
    }

    /** The colors, brought up to date with the text. */
    public Highlighting highlighting() {
        if (coloredRevision != buffer.revision()) {
            highlighting.update(buffer.lines());
            coloredRevision = buffer.revision();
        }
        return highlighting;
    }

    /**
     * The game's options.txt starts with version:<number>. Without it (or with a broken one) the game
     * converts the file from the oldest format and fails, so it would not load any of it.
     */
    static Problem optionsVersion(List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.startsWith("version:")) {
                String value = line.substring("version:".length());
                return value.matches("[0-9]{1,9}") ? null
                        : Problem.error(i, 0, line.length(), "The version must stay a whole number, like version:4671. The game can't read options.txt without it.");
            }
        }
        return Problem.error(0, 0, lines.isEmpty() ? 0 : lines.get(0).length(),
                "The line version:<number> is missing. The game can't read options.txt without it; undo to get it back.");
    }

    /**
     * More checks for some files (a mod's own settings), set by the game side. Gets the file and
     * its lines, returns extra problems; must not throw.
     */
    public static volatile java.util.function.BiFunction<Path, List<String>, List<Problem>> extraCheck = (p, l) -> List.of();

    /** The problems, brought up to date with the text. */
    public List<Problem> problems() {
        if (checkedRevision != buffer.revision()) {
            checkedRevision = buffer.revision();
            try {
                problems = buffer.lineCount() > 50_000 ? List.of() : syntax.check(buffer.lines());
                List<Problem> extra = problems.isEmpty() || problems.stream().noneMatch(Problem::isError)
                        ? extraCheck.apply(path, buffer.lines()) : List.of();
                if (!extra.isEmpty()) {
                    List<Problem> all = new java.util.ArrayList<>(problems);
                    all.addAll(extra);
                    problems = all;
                }
                if (path.getFileName() != null && path.getFileName().toString().equals("options.txt")) {
                    Problem version = optionsVersion(buffer.lines());
                    if (version != null) {
                        List<Problem> all = new java.util.ArrayList<>(problems);
                        all.add(0, version);
                        problems = all;
                    }
                }
            } catch (RuntimeException | StackOverflowError e) {
                problems = List.of();
            }
        }
        return problems;
    }

    public long errorCount() {
        return problems().stream().filter(Problem::isError).count();
    }

    /** The indent one Tab adds: a tab if the file indents with tabs, else spaces as wide as the file uses. */
    public String indentUnit(int tabSize) {
        int tabs = 0;
        int spaces = 0;
        int smallest = Integer.MAX_VALUE;
        for (int i = 0; i < buffer.lineCount() && i < 2000; i++) {
            String line = buffer.line(i);
            if (line.startsWith("\t")) {
                tabs++;
            } else if (line.startsWith(" ") && !line.isBlank()) {
                spaces++;
                int n = TextBuffer.indentOf(line).length();
                if (n >= 2 && n < smallest) {
                    smallest = n;
                }
            }
        }
        if (tabs > spaces) {
            return "\t";
        }
        int width = smallest == Integer.MAX_VALUE || smallest > 8 ? tabSize : smallest;
        if (language == Language.YAML && width > 4) {
            width = 2;
        }
        return " ".repeat(Math.max(1, width));
    }

    // ---- disk ----

    /** Whether something else changed the file since we read or saved it. */
    public boolean changedOnDisk() {
        try {
            if (!Files.exists(path)) {
                return true;
            }
            return !Files.getLastModifiedTime(path).equals(modified) || Files.size(path) != size;
        } catch (IOException e) {
            return false;
        }
    }

    public boolean existsOnDisk() {
        return Files.isRegularFile(path);
    }

    /** Reads the file again, as one undo step (so a reload can be undone). */
    public void reload() throws OpenException {
        Loaded loaded = read(path);
        buffer.replaceAll(loaded.text);
        take(loaded);
        buffer.markSaved();
    }

    /** The bytes a save would write. */
    byte[] encode() throws IOException {
        String text = buffer.text();
        if (!lineBreak.equals("\n")) {
            text = text.replace("\n", lineBreak);
        }
        CharsetEncoder encoder = charset.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        ByteBuffer encoded;
        try {
            encoded = encoder.encode(java.nio.CharBuffer.wrap(text));
        } catch (CharacterCodingException e) {
            if (charset == StandardCharsets.ISO_8859_1) {
                // A char the old encoding can't hold was typed: switch the file to UTF-8.
                charset = StandardCharsets.UTF_8;
                return encode();
            }
            throw new IOException("the text holds a broken character");
        }
        byte[] out = new byte[encoded.remaining() + (bom ? 3 : 0)];
        int at = 0;
        if (bom) {
            out[0] = (byte) 0xEF;
            out[1] = (byte) 0xBB;
            out[2] = (byte) 0xBF;
            at = 3;
        }
        encoded.get(out, at, encoded.remaining());
        return out;
    }

    /**
     * Saves the text. The old file is first copied to {@code backups} (when not {@code null}), then
     * the new text replaces it atomically where the system allows.
     */
    public void save(Path backups) throws IOException {
        byte[] bytes = encode();
        if (backups != null && Files.isRegularFile(path)) {
            backup(backups);
        }
        Path target = path;
        if (Files.isSymbolicLink(path)) {
            // Write through the link instead of replacing the link with a file.
            target = path.toRealPath();
        }
        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Path temp = parent == null ? Files.createTempFile("configeditor", ".tmp")
                : Files.createTempFile(parent, "." + target.getFileName() + ".", ".tmp");
        try {
            Files.write(temp, bytes, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE, StandardOpenOption.SYNC);
            try {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                // Windows refuses to replace a file another program holds open; write it in place then.
                Files.write(target, bytes);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
        modified = Files.getLastModifiedTime(path);
        size = Files.size(path);
        buffer.markSaved();
    }

    private void backup(Path backups) throws IOException {
        String safe = relative.replace('\\', '/');
        Path dir = backups;
        String[] parts = safe.split("/");
        for (int i = 0; i < parts.length - 1; i++) {
            if (!parts[i].isEmpty() && !parts[i].equals("..") && !parts[i].equals(".")) {
                dir = dir.resolve(parts[i]);
            }
        }
        Files.createDirectories(dir);
        String name = path.getFileName().toString();
        Files.copy(path, dir.resolve(name + "." + LocalDateTime.now().format(STAMP) + ".bak"), StandardCopyOption.REPLACE_EXISTING);
        List<Path> old = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            files.filter(p -> {
                String n = p.getFileName().toString();
                return n.startsWith(name + ".") && n.endsWith(".bak") && n.length() == name.length() + 1 + 19 + 4;
            }).forEach(old::add);
        }
        old.sort(Comparator.comparing(p -> p.getFileName().toString()));
        for (int i = 0; i < old.size() - BACKUPS_KEPT; i++) {
            Files.deleteIfExists(old.get(i));
        }
    }

    static String reason(IOException e) {
        if (e instanceof java.nio.file.AccessDeniedException) {
            return "access denied (is the file read-only or open in another program?)";
        }
        if (e instanceof java.nio.file.NoSuchFileException) {
            return "the file does not exist";
        }
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }

    public static String describe(IOException e) {
        return reason(e);
    }
}
