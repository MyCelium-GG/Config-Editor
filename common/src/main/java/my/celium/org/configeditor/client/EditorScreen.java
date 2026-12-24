package my.celium.org.configeditor.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.blaze3d.platform.InputConstants;

import my.celium.org.Mycel;
import my.celium.org.config.MycelConfig;
import my.celium.org.configeditor.ConfigEditorMod;
import my.celium.org.configeditor.compat.Keys;
import my.celium.org.configeditor.ConfigEditorStats;
import my.celium.org.configeditor.compat.CompatScreen;
import my.celium.org.configeditor.core.Document;
import my.celium.org.configeditor.core.FileTree;
import my.celium.org.configeditor.core.Pos;
import my.celium.org.configeditor.core.QuickEdit;
import my.celium.org.configeditor.core.TextBuffer;
import my.celium.org.configeditor.core.complete.Completer;
import my.celium.org.configeditor.core.complete.Completion;
import my.celium.org.configeditor.core.complete.JsonScan;
import my.celium.org.configeditor.core.complete.Schema;
import my.celium.org.configeditor.core.complete.SchemaCheck;
import my.celium.org.configeditor.core.complete.Suggestion;
import my.celium.org.configeditor.core.Theme;
import my.celium.org.configeditor.core.syntax.Highlighting;
import my.celium.org.configeditor.core.syntax.Language;
import my.celium.org.configeditor.core.syntax.Problem;
import my.celium.org.configeditor.core.syntax.Token;
import my.celium.org.configeditor.core.syntax.TokenType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * The editor: files on the left, open files as tabs, the text with line numbers, colors and live
 * error marks, a status bar with the problems, and find/replace. Everything is drawn here in the
 * chosen theme; no vanilla widgets, so it looks like a code editor and not like a menu.
 *
 * <p>Open files survive closing the screen (for this game session), so F10 brings you back where
 * you were.
 */
public final class EditorScreen extends CompatScreen {
    private static final int TOP = 18;
    private static final int TABS = 15;
    private static final int STATUS = 13;
    private static final int ROW = 11;
    private static final int BAR = 18;
    private static final int SCROLLBAR = 6;

    // ---- what stays between openings ----
    private static FileTree tree;
    private static final List<Tab> TABS_OPEN = new ArrayList<>();
    private static int activeIndex = -1;
    private static int sidebarWidth = -1;

    /** One open file and where it was scrolled to. */
    private static final class Tab {
        final Document doc;
        double scrollY;
        double scrollX;
        boolean deleted;

        Tab(Document doc) {
            this.doc = doc;
        }
    }

    private final Screen parent;
    private Theme theme;

    // ---- suggestions popup ----
    private static final int POP_ROW = 12;
    private static final int POP_ROWS = 10;
    private Completion popup;
    private int popupSel;
    private int popupTop;
    private boolean popupExplicit;
    private Tab popupTab;
    private int popupRevision;
    private int popX;
    private int popY;
    private int popW;
    private int popH;
    private int popRows;
    private Document membersDoc;
    private int membersRevision = -1;
    private List<JsonScan.Member> members = List.of();

    static {
        // A mod's own config file is also checked against the settings the mod declared.
        Document.extraCheck = (path, lines) -> {
            try {
                Schema schema = Schemas.forFile(path);
                return schema == null ? List.of() : SchemaCheck.check(lines, schema);
            } catch (RuntimeException e) {
                return List.of();
            }
        };
    }
    private Theme preview;
    private TextMetrics metrics;
    private float scale = 1;
    private int vw;
    private int vh;

    private final Field filter = new Field("Search files (Ctrl+P)");
    private final Field find = new Field("Find");
    private final Field replace = new Field("Replace with");
    private final Field gotoLine = new Field("Go to line (and :column)");

    private enum Focus { EDITOR, TREE, FILTER, FIND, REPLACE, GOTO }

    private Focus focus = Focus.TREE;
    private boolean findOpen;
    private boolean replaceOpen;
    private boolean gotoOpen;
    private boolean matchCase;
    private List<Pos[]> matches = List.of();
    private String matchedFor = "";
    private int matchedRevision = -1;
    private boolean matchedCase;

    private double treeScroll;
    private List<FileTree.Node> rows = List.of();
    private List<Path> results = List.of();
    private String resultsFor = "";
    private int resultSel;

    private enum Menu { NONE, THEME, SETTINGS }

    private Menu menu = Menu.NONE;
    private Dialog dialog;
    private String toast;
    private int toastColor;
    private long toastUntil;
    private final List<Button> buttons = new ArrayList<>();

    private enum Drag { NONE, TEXT, VBAR, HBAR, TREEBAR, SPLIT }

    private Drag drag = Drag.NONE;
    private double dragOffset;
    private long lastClick;
    private int clicks;
    private Pos lastClickPos;
    private Pos dragWordStart;
    private Pos dragWordEnd;
    private double lastMouseX;
    private double lastMouseY;
    private int ticks;
    private int widthRevision = -1;
    private Document widthDoc;
    private int maxLineWidth;
    private Map<Integer, List<Problem>> problemLines = Map.of();
    private int problemRevision = -1;
    private Document problemDoc;
    private int problemCursor = -1;

    // Layout, in virtual (scaled) units.
    private int sideW;
    private int edX;
    private int textTop;
    private int textBottom;
    private int gutterW;
    private int textX;
    private int textRight;

    /** A clickable thing in a bar. */
    private record Button(int x, int y, int w, int h, String label, String tip, Runnable action, boolean on) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    /** A question in a box over everything, with buttons; Enter picks the first, Escape the {@code cancel} one. */
    private record Dialog(String title, List<String> lines, List<String> labels, List<Runnable> actions, int cancel) {
        Dialog(String title, List<String> lines, List<String> labels, List<Runnable> actions) {
            this(title, lines, labels, actions, labels.size() - 1);
        }
    }

    private EditorScreen(Screen parent) {
        super(Component.translatableWithFallback("configeditor.title", "Config Editor"));
        this.parent = parent;
    }

    /** The editor screen, opening on the files that were open last time. */
    public static Screen create(Screen parent) {
        return new EditorScreen(parent);
    }

    // ---- life cycle ----

    @Override
    protected void init() {
        theme = Theme.byId(ConfigEditorMod.theme.get());
        if (tree == null) {
            tree = new FileTree(minecraft.gameDirectory.toPath());
            tree.openDefaults();
        } else {
            tree.refresh();
        }
        if (activeIndex >= TABS_OPEN.size()) {
            activeIndex = TABS_OPEN.size() - 1;
        }
        focus = active() != null ? Focus.EDITOR : Focus.TREE;
        checkDisk(true);
        // Without this, 26.3+ (SDL) sends no typed characters to a screen without vanilla text boxes.
        my.celium.org.configeditor.compat.TextInput.start(this);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public void onClose() {
        requestClose();
    }

    private void requestClose() {
        List<Tab> dirty = TABS_OPEN.stream().filter(t -> t.doc.dirty()).toList();
        if (dirty.isEmpty()) {
            closeNow();
            return;
        }
        String which = dirty.size() == 1 ? dirty.get(0).doc.name() : dirty.size() + " files";
        dialog = new Dialog("Unsaved changes", List.of("You changed " + which + " without saving."),
                List.of("Save all", "Don't save", "Cancel"),
                List.of(() -> saveAllChecked(this::closeNow), () -> {
                    for (Tab t : dirty) {
                        revert(t);
                    }
                    closeNow();
                }, () -> { }));
    }

    private void closeNow() {
        minecraft.setScreenAndShow(parent);
    }

    /** Throws away unsaved changes by reading the file again. */
    private void revert(Tab tab) {
        try {
            if (tab.doc.existsOnDisk()) {
                tab.doc.reload();
            } else {
                TABS_OPEN.remove(tab);
                activeIndex = Math.min(activeIndex, TABS_OPEN.size() - 1);
            }
        } catch (Document.OpenException e) {
            TABS_OPEN.remove(tab);
            activeIndex = Math.min(activeIndex, TABS_OPEN.size() - 1);
        }
    }

    @Override
    public void tick() {
        ticks++;
        if (ticks % 40 == 0) {
            checkDisk(false);
        }
    }

    /** Picks up changes other programs (or the mods themselves) made to open files. */
    private void checkDisk(boolean quiet) {
        for (Tab tab : new ArrayList<>(TABS_OPEN)) {
            if (!tab.doc.existsOnDisk()) {
                tab.deleted = true;
                continue;
            }
            tab.deleted = false;
            if (tab.doc.changedOnDisk() && !tab.doc.dirty()) {
                try {
                    tab.doc.reload();
                    if (!quiet) {
                        toast(tab.doc.name() + " changed on disk and was reloaded.", theme.accent());
                    }
                } catch (Document.OpenException e) {
                    tab.deleted = true;
                }
            }
        }
    }

    // ---- helpers ----

    private Tab activeTab() {
        return activeIndex >= 0 && activeIndex < TABS_OPEN.size() ? TABS_OPEN.get(activeIndex) : null;
    }

    private Document active() {
        Tab t = activeTab();
        return t == null ? null : t.doc;
    }

    private TextBuffer buffer() {
        Document d = active();
        return d == null ? null : d.buffer();
    }

    private Theme t() {
        return preview != null ? preview : theme;
    }

    private static int argb(int rgb) {
        return 0xFF000000 | rgb;
    }

    private static int alpha(int rgb, int a) {
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    private int lh() {
        return metrics.lineHeight() + 2;
    }

    private void toast(String message, int color) {
        toast = message;
        toastColor = color;
        toastUntil = System.currentTimeMillis() + 4500;
    }

    private int targetScale() {
        int gui = minecraft.getWindow().getGuiScale();
        int set = ConfigEditorMod.scale.get();
        int target = set <= 0 ? Math.min(gui, 3) : set;
        // Keep at least 400 x 240 units of room.
        while (target > 1 && (minecraft.getWindow().getWidth() / target < 400 || minecraft.getWindow().getHeight() / target < 240)) {
            target--;
        }
        return Math.max(1, target);
    }

    private void layout() {
        int gui = minecraft.getWindow().getGuiScale();
        scale = (float) targetScale() / gui;
        vw = (int) (width / scale);
        vh = (int) (height / scale);
        boolean mono = ConfigEditorMod.monospace.get();
        int tab = ConfigEditorMod.tabSize.get();
        if (metrics == null || !metrics.sameAs(font, mono, tab)) {
            metrics = new TextMetrics(font, mono, tab);
            widthRevision = -1;
        }
        if (sidebarWidth < 0) {
            sidebarWidth = Math.max(120, Math.min(200, vw / 4));
        }
        sideW = Math.max(80, Math.min(vw / 2, sidebarWidth));
        edX = sideW + 1;
        int bars = (findOpen ? BAR : 0) + (findOpen && replaceOpen ? BAR : 0) + (gotoOpen ? BAR : 0);
        textTop = TOP + TABS + bars;
        textBottom = vh - STATUS;
        Document doc = active();
        int lines = doc == null ? 1 : doc.buffer().lineCount();
        gutterW = font.width(String.valueOf(Math.max(99, lines))) + 14;
        textX = edX + gutterW + 4;
        textRight = vw - SCROLLBAR;
    }

    private int viewH() {
        return Math.max(1, textBottom - textTop - SCROLLBAR);
    }

    private int viewW() {
        return Math.max(1, textRight - textX);
    }

    private void clampScroll(Tab tab) {
        int lh = lh();
        double maxY = Math.max(0, (tab.doc.buffer().lineCount() - 1) * lh);
        tab.scrollY = Math.max(0, Math.min(maxY, tab.scrollY));
        double maxX = Math.max(0, maxLineWidth(tab.doc) - viewW() + 40);
        tab.scrollX = Math.max(0, Math.min(maxX, tab.scrollX));
    }

    private int maxLineWidth(Document doc) {
        if (doc != widthDoc || doc.buffer().revision() != widthRevision) {
            int max = 0;
            TextBuffer b = doc.buffer();
            for (int i = 0; i < b.lineCount() && i < 20000; i++) {
                String line = b.line(i);
                if (line.length() * 12 > max) {
                    max = Math.max(max, metrics.width(line));
                }
            }
            maxLineWidth = max;
            widthDoc = doc;
            widthRevision = doc.buffer().revision();
        }
        return maxLineWidth;
    }

    private Map<Integer, List<Problem>> problemLines(Document doc) {
        List<Problem> problems = doc.problems();
        if (doc != problemDoc || doc.buffer().revision() != problemRevision) {
            Map<Integer, List<Problem>> map = new HashMap<>();
            for (Problem p : problems) {
                map.computeIfAbsent(p.line(), k -> new ArrayList<>()).add(p);
            }
            problemLines = map;
            problemDoc = doc;
            problemRevision = doc.buffer().revision();
        }
        return problemLines;
    }

    /** Scrolls so the caret can be seen. */
    private void revealCaret() {
        Tab tab = activeTab();
        if (tab == null) {
            return;
        }
        layout();
        TextBuffer b = tab.doc.buffer();
        int lh = lh();
        int y = b.caret().line() * lh;
        int view = viewH();
        if (y < tab.scrollY) {
            tab.scrollY = y;
        } else if (y + lh > tab.scrollY + view) {
            tab.scrollY = y + lh - view;
        }
        int x = metrics.x(b.line(b.caret().line()), b.caret().col());
        int w = viewW();
        if (x < tab.scrollX + 4) {
            tab.scrollX = Math.max(0, x - 30);
        } else if (x > tab.scrollX + w - 12) {
            tab.scrollX = x - w + 40;
        }
        clampScroll(tab);
    }

    private void centerOnCaret() {
        Tab tab = activeTab();
        if (tab == null) {
            return;
        }
        layout();
        tab.scrollY = tab.doc.buffer().caret().line() * lh() - viewH() / 2.0;
        clampScroll(tab);
        revealCaret();
    }

    // ---- files ----

    private void open(Path path) {
        for (int i = 0; i < TABS_OPEN.size(); i++) {
            if (TABS_OPEN.get(i).doc.path().equals(path)) {
                activeIndex = i;
                focus = Focus.EDITOR;
                return;
            }
        }
        if (!tree.contains(path)) {
            toast("Only files inside the game folder can be opened.", t().error());
            return;
        }
        Path options = minecraft.gameDirectory.toPath().resolve("options.txt").toAbsolutePath().normalize();
        if (path.toAbsolutePath().normalize().equals(options)) {
            // Write the game's current settings first, so the file shows what is really set.
            minecraft.options.save();
        }
        try {
            Document doc = Document.open(path, tree.relative(path));
            TABS_OPEN.add(activeIndex + 1 > TABS_OPEN.size() || activeIndex < 0 ? TABS_OPEN.size() : activeIndex + 1, new Tab(doc));
            activeIndex = activeIndex < 0 ? TABS_OPEN.size() - 1 : Math.min(activeIndex + 1, TABS_OPEN.size() - 1);
            focus = Focus.EDITOR;
            ConfigEditorStats.opened(doc.language().display());
            if (TABS_OPEN.size() > 30) {
                // Close the oldest clean tab so tabs never pile up without end.
                for (int i = 0; i < TABS_OPEN.size(); i++) {
                    if (i != activeIndex && !TABS_OPEN.get(i).doc.dirty()) {
                        TABS_OPEN.remove(i);
                        if (i < activeIndex) {
                            activeIndex--;
                        }
                        break;
                    }
                }
            }
        } catch (Document.OpenException e) {
            dialog = info("Can't open " + path.getFileName(), e.getMessage());
        }
    }

    private static Dialog info(String title, String message) {
        return new Dialog(title, List.of(message), List.of("OK"), List.of(() -> { }));
    }

    private void closeTab(int index) {
        if (index < 0 || index >= TABS_OPEN.size()) {
            return;
        }
        Tab tab = TABS_OPEN.get(index);
        Runnable remove = () -> {
            int i = TABS_OPEN.indexOf(tab);
            if (i < 0) {
                return;
            }
            TABS_OPEN.remove(i);
            if (activeIndex >= i && activeIndex > 0) {
                activeIndex--;
            }
            if (TABS_OPEN.isEmpty()) {
                activeIndex = -1;
                focus = Focus.TREE;
            }
        };
        if (!tab.doc.dirty()) {
            remove.run();
            return;
        }
        activeIndex = index;
        dialog = new Dialog("Save " + tab.doc.name() + "?", List.of("Your changes are lost if you don't save them."),
                List.of("Save", "Don't save", "Cancel"),
                List.of(() -> save(tab, remove), remove, () -> { }));
    }

    /** Save all, but ask first when a changed file still has mistakes, like a single save does. */
    private void saveAllChecked(Runnable then) {
        List<Tab> broken = TABS_OPEN.stream().filter(t -> t.doc.dirty() && t.doc.errorCount() > 0).toList();
        Runnable write = () -> {
            if (saveAll()) {
                then.run();
            }
        };
        if (broken.isEmpty()) {
            write.run();
            return;
        }
        Tab first = broken.get(0);
        String which = broken.size() == 1 ? first.doc.name() + " has" : broken.size() + " files have";
        dialog = new Dialog("Save with errors?", List.of(which + " mistakes the mod may not be able to read.",
                "Many mods then reset the whole file to its defaults."),
                List.of("Fix it first", "Save anyway"), List.of(() -> {
                    activeIndex = TABS_OPEN.indexOf(first);
                    focus = Focus.EDITOR;
                    jumpToProblem(true);
                }, write), 0);
    }

    private boolean saveAll() {
        for (Tab tab : TABS_OPEN) {
            if (tab.doc.dirty() && !write(tab)) {
                return false;
            }
        }
        return true;
    }

    /** Ctrl+S: checks first (errors, changes on disk), then writes. */
    private void save(Tab tab, Runnable then) {
        if (tab == null) {
            return;
        }
        Document doc = tab.doc;
        if (!doc.dirty() && doc.existsOnDisk() && !doc.changedOnDisk()) {
            toast("No changes to save.", t().faint());
            if (then != null) {
                then.run();
            }
            return;
        }
        Runnable write = () -> {
            if (write(tab) && then != null) {
                then.run();
            }
        };
        Runnable checkErrors = () -> {
            long errors = doc.errorCount();
            if (errors > 0) {
                dialog = new Dialog("Save with " + errors + (errors == 1 ? " error?" : " errors?"),
                        List.of("The file has " + (errors == 1 ? "a mistake" : "mistakes") + " the mod may not be able to read.",
                                "Many mods then reset the whole file to its defaults."),
                        List.of("Fix it first", "Save anyway"), List.of(() -> jumpToProblem(true), write), 0);
            } else {
                write.run();
            }
        };
        if (doc.existsOnDisk() && doc.changedOnDisk()) {
            dialog = new Dialog("Changed on disk", List.of(doc.name() + " was changed by something else since you opened it.",
                    "Saving replaces those changes with yours."),
                    List.of("Save mine", "Load theirs", "Cancel"), List.of(checkErrors, () -> {
                        try {
                            doc.reload();
                        } catch (Document.OpenException e) {
                            dialog = info("Can't reload", e.getMessage());
                        }
                    }, () -> { }));
            return;
        }
        checkErrors.run();
    }

    private boolean write(Tab tab) {
        Document doc = tab.doc;
        try {
            Path backups = ConfigEditorMod.backups.get() ? minecraft.gameDirectory.toPath().resolve("configeditor").resolve("backups") : null;
            doc.save(backups);
            tab.deleted = false;
            ConfigEditorStats.saved(doc.language().display());
            toast(afterSave(doc), t().ok());
            return true;
        } catch (IOException e) {
            dialog = info("Can't save " + doc.name(), Document.describe(e));
            return false;
        }
    }

    /** Applies a saved file where we can, and says what happens next. */
    private String afterSave(Document doc) {
        Path saved = doc.path().toAbsolutePath().normalize();
        Path options = minecraft.gameDirectory.toPath().resolve("options.txt").toAbsolutePath().normalize();
        if (saved.equals(options)) {
            minecraft.options.load();
            KeyMapping.resetMapping();
            return "Saved options.txt and loaded it into the game.";
        }
        try {
            for (MycelConfig config : Mycel.getConfigs()) {
                Path file = config.file();
                if (file != null && file.toAbsolutePath().normalize().equals(saved)) {
                    String error = config.tryReload();
                    return error == null ? "Saved and applied to " + config.metadata().name() + "."
                            : "Saved, but " + config.metadata().name() + " could not read it: " + error;
                }
            }
        } catch (RuntimeException ignored) {
            // Mycel's list is best effort here.
        }
        return "Saved " + doc.name() + ". Some mods only read their config when the game starts.";
    }

    // ---- drawing ----

    @Override
    protected void extractBg(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        // The editor fills the whole screen itself.
    }

    @Override
    protected void extract(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        layout();
        double mx = mouseX / scale;
        double my = mouseY / scale;
        lastMouseX = mx;
        lastMouseY = my;
        gfx.pose().pushMatrix();
        gfx.pose().scale(scale, scale);
        Theme th = t();
        buttons.clear();
        gfx.fill(0, 0, vw, vh, argb(th.panel()));
        drawTopBar(gfx, th, mx, my);
        drawSidebar(gfx, th, mx, my);
        gfx.fill(sideW, TOP, sideW + 1, vh - STATUS, argb(th.border()));
        drawTabs(gfx, th, mx, my);
        drawBars(gfx, th, mx, my);
        drawEditor(gfx, th, mx, my);
        drawStatus(gfx, th, mx, my);
        gfx.nextStratum();
        drawPopup(gfx, th, mx, my);
        drawMenu(gfx, th, mx, my);
        drawTooltip(gfx, th, mx, my);
        drawToast(gfx, th);
        if (dialog != null) {
            gfx.nextStratum();
            drawDialog(gfx, th, mx, my);
        }
        gfx.pose().popMatrix();
    }

    private void drawTopBar(GuiGraphicsExtractor gfx, Theme th, double mx, double my) {
        gfx.fill(0, 0, vw, TOP, argb(th.panelAlt()));
        gfx.fill(0, TOP - 1, vw, TOP, argb(th.border()));
        gfx.text(font, "Config Editor", 6, 5, argb(th.accent()), false);
        int x = vw - 4;
        String[][] items = {{"Close", "Close the editor (Esc)"}, {"Settings", "Font, tab size, size, backups"},
                {"Theme", "Pick colors: IntelliJ, VS Code and more"}, {"Save", "Save this file (Ctrl+S)"}};
        Runnable[] actions = {this::requestClose, () -> menu = menu == Menu.SETTINGS ? Menu.NONE : Menu.SETTINGS,
                () -> menu = menu == Menu.THEME ? Menu.NONE : Menu.THEME, () -> save(activeTab(), null)};
        for (int i = 0; i < items.length; i++) {
            int w = font.width(items[i][0]) + 12;
            x -= w;
            boolean on = i == 1 && menu == Menu.SETTINGS || i == 2 && menu == Menu.THEME;
            Button b = new Button(x, 2, w, TOP - 5, items[i][0], items[i][1], actions[i], on);
            boolean enabled = i != 3 || active() != null;
            drawButton(gfx, th, b, mx, my, enabled, i == 3 && active() != null && active().dirty());
            if (enabled) {
                buttons.add(b);
            }
            x -= 3;
        }
        Document doc = active();
        if (doc != null) {
            String path = doc.relative();
            int room = x - 90;
            if (font.width(path) > room) {
                path = "..." + font.plainSubstrByWidth(new StringBuilder(path).reverse().toString(), Math.max(10, room - 10));
                path = "..." + new StringBuilder(path.substring(3)).reverse();
            }
            gfx.text(font, path, 84, 5, argb(th.faint()), false);
        }
    }

    private void drawButton(GuiGraphicsExtractor gfx, Theme th, Button b, double mx, double my, boolean enabled, boolean strong) {
        boolean hover = enabled && b.contains(mx, my);
        if (b.on() || hover) {
            gfx.fill(b.x(), b.y(), b.x() + b.w(), b.y() + b.h(), argb(th.hover()));
        }
        if (strong) {
            gfx.fill(b.x(), b.y() + b.h() - 1, b.x() + b.w(), b.y() + b.h(), argb(th.accent()));
        }
        int color = !enabled ? th.faint() : strong ? th.accent() : th.panelText();
        gfx.text(font, b.label(), b.x() + (b.w() - font.width(b.label())) / 2, b.y() + (b.h() - 8) / 2, argb(color), false);
    }

    private int treeTop() {
        return TOP + 20;
    }

    private void drawSidebar(GuiGraphicsExtractor gfx, Theme th, double mx, double my) {
        gfx.fill(0, TOP, sideW, vh - STATUS, argb(th.panel()));
        filter.x = 4;
        filter.y = TOP + 3;
        filter.w = sideW - 8;
        filter.draw(gfx, font, th, focus == Focus.FILTER, System.currentTimeMillis());
        int top = treeTop();
        int bottom = vh - STATUS;
        gfx.enableScissor(0, top, sideW, bottom);
        String q = filter.value().trim();
        if (!q.isEmpty()) {
            if (!q.equals(resultsFor)) {
                results = tree.search(q, 300);
                resultsFor = q;
                resultSel = 0;
                treeScroll = 0;
            }
            if (results.isEmpty()) {
                gfx.text(font, "No matching files", 8, top + 4, argb(th.faint()), false);
            }
            for (int i = 0; i < results.size(); i++) {
                int y = top + i * ROW - (int) treeScroll;
                if (y + ROW < top || y > bottom) {
                    continue;
                }
                Path p = results.get(i);
                boolean hover = mx >= 0 && mx < sideW - SCROLLBAR && my >= y && my < y + ROW && my >= top && dialog == null && menu == Menu.NONE;
                if (i == resultSel && focus == Focus.FILTER) {
                    gfx.fill(0, y, sideW, y + ROW, argb(th.selection()));
                } else if (hover) {
                    gfx.fill(0, y, sideW, y + ROW, argb(th.hover()));
                }
                String name = p.getFileName().toString();
                drawFileBadge(gfx, name, 6, y + 2);
                gfx.text(font, name, 14, y + 2, argb(th.panelText()), false);
                String rel = tree.relative(p);
                String folder = rel.length() > name.length() ? rel.substring(0, rel.length() - name.length() - 1) : "";
                gfx.text(font, folder, 18 + font.width(name), y + 2, argb(th.faint()), false);
            }
        } else {
            rows = tree.visibleRows();
            Document doc = active();
            for (int i = 0; i < rows.size(); i++) {
                int y = top + i * ROW - (int) treeScroll;
                if (y + ROW < top || y > bottom) {
                    continue;
                }
                FileTree.Node node = rows.get(i);
                boolean hover = mx >= 0 && mx < sideW - SCROLLBAR && my >= y && my < y + ROW && my >= top && dialog == null && menu == Menu.NONE;
                boolean selected = doc != null && node.path.equals(doc.path());
                if (selected) {
                    gfx.fill(0, y, sideW, y + ROW, alpha(th.selection(), focus == Focus.TREE ? 0xFF : 0xA0));
                } else if (hover) {
                    gfx.fill(0, y, sideW, y + ROW, argb(th.hover()));
                }
                int x = 6 + node.depth * 9;
                if (node.folder) {
                    drawArrow(gfx, x, y + 3, node.open, th.faint());
                    gfx.text(font, node.name, x + 9, y + 2, argb(th.panelText()), false);
                } else {
                    drawFileBadge(gfx, node.name, x + 1, y + 2);
                    boolean dirty = isDirty(node.path);
                    gfx.text(font, node.name, x + 9, y + 2, argb(dirty ? th.accent() : th.panelText()), false);
                }
            }
        }
        gfx.disableScissor();
        int content = (q.isEmpty() ? rows.size() : results.size()) * ROW;
        drawScrollbar(gfx, th, sideW - SCROLLBAR, top, bottom - top, content, treeScroll, mx, my, drag == Drag.TREEBAR);
    }

    private boolean isDirty(Path path) {
        for (Tab tab : TABS_OPEN) {
            if (tab.doc.path().equals(path)) {
                return tab.doc.dirty();
            }
        }
        return false;
    }

    private void drawArrow(GuiGraphicsExtractor gfx, int x, int y, boolean open, int rgb) {
        int c = argb(rgb);
        if (open) {
            for (int i = 0; i < 3; i++) {
                gfx.fill(x + i, y + 1 + i, x + 5 - i, y + 2 + i, c);
            }
        } else {
            for (int i = 0; i < 3; i++) {
                gfx.fill(x + 1 + i, y + i, x + 2 + i, y + 5 - i, c);
            }
        }
    }

    /** A small colored mark in front of a file name, one color per format. */
    private void drawFileBadge(GuiGraphicsExtractor gfx, String name, int x, int y) {
        Language language = Language.forFile(name);
        int color = language == null ? 0x888888 : switch (language) {
            case JSON, JSON5 -> 0xE8BF6A;
            case TOML -> 0x9C7CF4;
            case YAML -> 0xE5734A;
            case PROPERTIES, INI -> 0x6AAB73;
            case CFG, HOCON -> 0x4FA3D9;
            case SNBT -> 0xD9534F;
            default -> 0x9AA0A6;
        };
        gfx.fill(x, y + 1, x + 5, y + 7, argb(color));
    }

    private void drawScrollbar(GuiGraphicsExtractor gfx, Theme th, int x, int y, int h, int content, double scroll,
                               double mx, double my, boolean dragging) {
        if (content <= h || h <= 0) {
            return;
        }
        int thumb = Math.max(12, (int) ((long) h * h / content));
        int pos = (int) ((h - thumb) * Math.min(1, scroll / (content - h)));
        boolean hover = mx >= x && mx < x + SCROLLBAR && my >= y && my < y + h;
        gfx.fill(x + 1, y + pos, x + SCROLLBAR - 1, y + pos + thumb, alpha(th.faint(), dragging || hover ? 0xC0 : 0x70));
    }

    private void drawTabs(GuiGraphicsExtractor gfx, Theme th, double mx, double my) {
        int y = TOP;
        // IntelliJ: tabs sit on the editor's own color and the open one is underlined.
        boolean ij = th.intellij();
        gfx.fill(edX, y, vw, y + TABS, argb(ij ? th.background() : th.panelAlt()));
        gfx.fill(edX, y + TABS - 1, vw, y + TABS, argb(th.border()));
        int x = edX - tabOffset();
        gfx.enableScissor(edX, y, vw, y + TABS);
        for (int i = 0; i < TABS_OPEN.size(); i++) {
            Tab tab = TABS_OPEN.get(i);
            int w = tabWidth(tab);
            boolean act = i == activeIndex;
            boolean hover = my >= y && my < y + TABS && mx >= x && mx < x + w && dialog == null && menu == Menu.NONE;
            if (act) {
                gfx.fill(x, y, x + w, y + TABS, argb(th.background()));
                if (ij) {
                    gfx.fill(x, y + TABS - 2, x + w, y + TABS, argb(th.accent()));
                } else {
                    gfx.fill(x, y, x + w, y + 2, argb(th.accent()));
                }
            } else if (hover) {
                gfx.fill(x, y, x + w, y + TABS - 1, argb(th.hover()));
            }
            drawFileBadge(gfx, tab.doc.name(), x + 5, y + 3);
            int color = tab.deleted ? th.error() : act ? th.foreground() : th.panelText();
            gfx.text(font, tab.doc.name(), x + 13, y + 4, argb(color), false);
            int cx = x + w - 11;
            if (tab.doc.dirty() && !(hover && mx >= cx)) {
                gfx.fill(cx + 2, y + 5, cx + 6, y + 9, argb(th.accent()));
            } else if (hover || act) {
                boolean overX = hover && mx >= cx && mx < cx + 9;
                if (overX) {
                    gfx.fill(cx, y + 3, cx + 9, y + 12, argb(th.hover()));
                }
                gfx.text(font, "x", cx + 2, y + 3, argb(overX ? th.foreground() : th.faint()), false);
            }
            if (!act) {
                gfx.fill(x + w - 1, y + 3, x + w, y + TABS - 3, argb(th.border()));
            }
            x += w;
        }
        gfx.disableScissor();
    }

    private int tabWidth(Tab tab) {
        return font.width(tab.doc.name()) + 28;
    }

    /** How far the tab row is shifted so the active tab is always in view. */
    private int tabOffset() {
        int total = 0;
        int start = 0;
        int end = 0;
        for (int i = 0; i < TABS_OPEN.size(); i++) {
            int w = tabWidth(TABS_OPEN.get(i));
            if (i == activeIndex) {
                start = total;
                end = total + w;
            }
            total += w;
        }
        int room = vw - edX;
        if (total <= room || end <= room) {
            return 0;
        }
        return Math.min(total - room, end - room + 20);
    }

    private void drawBars(GuiGraphicsExtractor gfx, Theme th, double mx, double my) {
        int y = TOP + TABS;
        if (findOpen) {
            gfx.fill(edX, y, vw, y + BAR, argb(th.panelAlt()));
            find.x = edX + 6;
            find.y = y + 2;
            find.w = Math.min(220, vw - edX - 190);
            refreshMatches();
            find.error = !find.value().isEmpty() && matches.isEmpty();
            find.draw(gfx, font, th, focus == Focus.FIND, System.currentTimeMillis());
            int x = find.x + find.w + 4;
            x = barButton(gfx, th, mx, my, x, y, "Aa", "Match case", matchCase, () -> matchCase = !matchCase);
            x = barButton(gfx, th, mx, my, x, y, "Prev", "Previous match (Shift+Enter)", false, () -> nextMatch(-1));
            x = barButton(gfx, th, mx, my, x, y, "Next", "Next match (Enter)", false, () -> nextMatch(1));
            String count = find.value().isEmpty() ? "" : matches.isEmpty() ? "No results" : (currentMatch() + 1 > 0
                    ? (currentMatch() + 1) + " of " + matches.size() : matches.size() + " found");
            gfx.text(font, count, x + 4, y + 5, argb(matches.isEmpty() ? th.error() : th.faint()), false);
            barButton(gfx, th, mx, my, vw - 18, y, "x", "Close (Esc)", false, this::closeBars);
            y += BAR;
            if (replaceOpen) {
                gfx.fill(edX, y, vw, y + BAR, argb(th.panelAlt()));
                replace.x = edX + 6;
                replace.y = y + 2;
                replace.w = find.w;
                replace.draw(gfx, font, th, focus == Focus.REPLACE, System.currentTimeMillis());
                int rx = replace.x + replace.w + 4;
                rx = barButton(gfx, th, mx, my, rx, y, "Replace", "Replace this match (Enter)", false, this::replaceOne);
                barButton(gfx, th, mx, my, rx, y, "All", "Replace every match", false, this::replaceEvery);
                y += BAR;
            }
            gfx.fill(edX, y - 1, vw, y, argb(th.border()));
        }
        if (gotoOpen) {
            gfx.fill(edX, y, vw, y + BAR, argb(th.panelAlt()));
            gotoLine.x = edX + 6;
            gotoLine.y = y + 2;
            gotoLine.w = Math.min(160, vw - edX - 60);
            gotoLine.draw(gfx, font, th, focus == Focus.GOTO, System.currentTimeMillis());
            barButton(gfx, th, mx, my, vw - 18, y, "x", "Close (Esc)", false, this::closeBars);
            gfx.fill(edX, y + BAR - 1, vw, y + BAR, argb(th.border()));
        }
    }

    private int barButton(GuiGraphicsExtractor gfx, Theme th, double mx, double my, int x, int y, String label, String tip,
                          boolean on, Runnable action) {
        Button b = new Button(x, y + 2, font.width(label) + 10, 14, label, tip, action, on);
        drawButton(gfx, th, b, mx, my, true, false);
        if (on) {
            gfx.outline(b.x(), b.y(), b.w(), b.h(), argb(th.accent()));
        }
        buttons.add(b);
        return x + b.w() + 2;
    }

    private void drawEditor(GuiGraphicsExtractor gfx, Theme th, double mx, double my) {
        Tab tab = activeTab();
        gfx.fill(edX, textTop, vw, textBottom, argb(th.background()));
        if (tab == null) {
            drawWelcome(gfx, th);
            return;
        }
        Document doc = tab.doc;
        TextBuffer b = doc.buffer();
        clampScroll(tab);
        Highlighting colors = doc.highlighting();
        Map<Integer, List<Problem>> problems = problemLines(doc);
        int lh = lh();
        int first = Math.max(0, (int) (tab.scrollY / lh));
        int last = Math.min(b.lineCount() - 1, first + viewH() / lh + 1);
        int baseX = textX - (int) tab.scrollX;
        int bottom = textBottom - SCROLLBAR;
        Pos selStart = b.selectionStart();
        Pos selEnd = b.selectionEnd();
        int caretLine = b.caret().line();
        String unitWidthSource = doc.indentUnit(ConfigEditorMod.tabSize.get());
        int indentW = Math.max(2, metrics.width(unitWidthSource));
        int[] bracket = matchingBracket(doc);
        String word = b.hasSelection() && selStart.line() == selEnd.line() ? b.selectedText() : "";
        boolean wordHighlight = word.length() >= 2 && word.length() < 80 && word.chars().allMatch(c -> Character.isLetterOrDigit(c) || c == '_' || c == '.' || c == '-');

        // Gutter.
        gfx.fill(edX, textTop, edX + gutterW, textBottom, argb(th.gutter()));
        gfx.enableScissor(edX, textTop, edX + gutterW, bottom);
        for (int i = first; i <= last; i++) {
            int y = textTop + i * lh - (int) tab.scrollY;
            String num = String.valueOf(i + 1);
            int color = i == caretLine ? th.lineNumberActive() : th.lineNumber();
            gfx.text(font, num, edX + gutterW - 6 - font.width(num), y + 2, argb(color), false);
            List<Problem> ps = problems.get(i);
            if (ps != null) {
                boolean error = ps.stream().anyMatch(Problem::isError);
                gfx.fill(edX + 3, y + 3, edX + 7, y + lh - 3, argb(error ? th.error() : th.warning()));
            }
        }
        gfx.disableScissor();

        // Text.
        gfx.enableScissor(edX + gutterW, textTop, textRight, bottom);
        refreshMatches();
        for (int i = first; i <= last; i++) {
            int y = textTop + i * lh - (int) tab.scrollY;
            String line = b.line(i);
            if (i == caretLine && !b.hasSelection()) {
                gfx.fill(edX + gutterW, y, textRight, y + lh, argb(th.currentLine()));
            }
            // Indent guides.
            String indent = TextBuffer.indentOf(line.isBlank() ? nearestIndent(b, i) : line);
            int indentPx = metrics.width(indent);
            for (int gx = indentW; gx < indentPx; gx += indentW) {
                gfx.fill(baseX + gx, y, baseX + gx + 1, y + lh, alpha(th.border(), 0xFF));
            }
            // Find matches and same-word marks.
            int fromCol = Math.max(0, metrics.col(line, (int) tab.scrollX) - 2);
            int toCol = Math.min(line.length(), metrics.col(line, (int) tab.scrollX + viewW()) + 2);
            if (findOpen && !matches.isEmpty()) {
                for (Pos[] m : matchesOnLine(i)) {
                    gfx.fill(baseX + metrics.x(line, m[0].col()), y, baseX + metrics.x(line, m[1].col()), y + lh, argb(th.match()));
                }
            } else if (wordHighlight && line.length() < Highlighting.MAX_LINE) {
                int at = line.indexOf(word);
                while (at >= 0) {
                    boolean whole = (at == 0 || !Character.isLetterOrDigit(line.charAt(at - 1)))
                            && (at + word.length() >= line.length() || !Character.isLetterOrDigit(line.charAt(at + word.length())));
                    if (whole && !(i == selStart.line() && at == selStart.col())) {
                        gfx.fill(baseX + metrics.x(line, at), y, baseX + metrics.x(line, at + word.length()), y + lh, alpha(th.match(), 0xC0));
                    }
                    at = line.indexOf(word, at + word.length());
                }
            }
            // Selection.
            if (b.hasSelection() && i >= selStart.line() && i <= selEnd.line()) {
                int s = i == selStart.line() ? selStart.col() : 0;
                int e = i == selEnd.line() ? selEnd.col() : line.length();
                int x0 = baseX + metrics.x(line, s);
                int x1 = baseX + metrics.x(line, e) + (i < selEnd.line() ? metrics.charWidth(' ') : 0);
                gfx.fill(x0, y, x1, y + lh, argb(th.selection()));
            }
            // Matching brackets.
            if (bracket != null) {
                for (int k = 0; k < 2; k++) {
                    if (bracket[k * 2] == i) {
                        int c = bracket[k * 2 + 1];
                        gfx.fill(baseX + metrics.x(line, c), y, baseX + metrics.x(line, c + 1), y + lh, argb(th.bracket()));
                    }
                }
            }
            // Whitespace marks.
            if (ConfigEditorMod.whitespace.get()) {
                for (int c = fromCol; c < toCol; c++) {
                    char ch = line.charAt(c);
                    if (ch == ' ') {
                        int x = baseX + metrics.x(line, c) + metrics.charWidth(' ') / 2;
                        gfx.fill(x, y + lh / 2, x + 1, y + lh / 2 + 1, alpha(th.faint(), 0x90));
                    } else if (ch == '\t') {
                        int x0 = baseX + metrics.x(line, c) + 1;
                        int x1 = baseX + metrics.x(line, c + 1) - 2;
                        gfx.fill(x0, y + lh / 2, x1, y + lh / 2 + 1, alpha(th.faint(), 0x90));
                    }
                }
            }
            drawLine(gfx, th, line, colors.tokens(i), baseX, y + 2, fromCol, toCol);
            // Problem squiggles.
            List<Problem> ps = problems.get(i);
            if (ps != null) {
                for (Problem p : ps) {
                    int s = Math.min(p.start(), line.length());
                    int e = Math.min(Math.max(p.end(), p.start() + 1), line.length());
                    int x0 = baseX + metrics.x(line, s);
                    int x1 = Math.max(x0 + 6, baseX + metrics.x(line, e));
                    squiggle(gfx, x0, x1, y + lh - 2, p.isError() ? th.error() : th.warning());
                }
            }
        }
        // Caret.
        if (focus == Focus.EDITOR && dialog == null && (System.currentTimeMillis() - lastClick) % 1000 < 600 || drag == Drag.TEXT) {
            String line = b.line(caretLine);
            int cx = baseX + metrics.x(line, b.caret().col());
            int cy = textTop + caretLine * lh - (int) tab.scrollY;
            gfx.fill(cx, cy, cx + 1, cy + lh, argb(th.caret()));
        }
        gfx.disableScissor();

        // Scrollbars, with error marks on the vertical one.
        int contentH = (b.lineCount() - 1) * lh + viewH();
        int trackX = vw - SCROLLBAR;
        gfx.fill(trackX, textTop, vw, bottom, alpha(th.background(), 0xFF));
        for (Map.Entry<Integer, List<Problem>> e : problems.entrySet()) {
            int py = textTop + (int) ((long) e.getKey() * (bottom - textTop) / Math.max(1, b.lineCount()));
            boolean error = e.getValue().stream().anyMatch(Problem::isError);
            gfx.fill(trackX + 1, py, vw - 1, py + 2, argb(error ? th.error() : th.warning()));
        }
        drawScrollbar(gfx, th, trackX, textTop, bottom - textTop, contentH, tab.scrollY, mx, my, drag == Drag.VBAR);
        int contentW = maxLineWidth(doc) + 40;
        if (contentW > viewW()) {
            int trackW = textRight - textX;
            int thumb = Math.max(12, (int) ((long) trackW * trackW / contentW));
            int pos = (int) ((trackW - thumb) * Math.min(1, tab.scrollX / (contentW - viewW())));
            boolean hover = my >= bottom && my < textBottom && mx >= textX && mx < textRight;
            gfx.fill(textX + pos, bottom + 1, textX + pos + thumb, textBottom - 1,
                    alpha(th.faint(), drag == Drag.HBAR || hover ? 0xC0 : 0x70));
        }
    }

    /** For a blank line, the indent of the next non-blank line around it, so guides don't break. */
    private static String nearestIndent(TextBuffer b, int line) {
        for (int i = line + 1; i < b.lineCount() && i < line + 50; i++) {
            if (!b.line(i).isBlank()) {
                for (int j = line - 1; j >= 0 && j > line - 50; j--) {
                    if (!b.line(j).isBlank()) {
                        String a = TextBuffer.indentOf(b.line(i));
                        String c = TextBuffer.indentOf(b.line(j));
                        return a.length() < c.length() ? a : c;
                    }
                }
                return "";
            }
        }
        return "";
    }

    private void drawLine(GuiGraphicsExtractor gfx, Theme th, String line, List<Token> tokens, int baseX, int y, int from, int to) {
        if (line.isEmpty() || to <= from) {
            return;
        }
        int at = from;
        for (Token token : tokens) {
            if (token.end() <= from) {
                continue;
            }
            if (token.start() >= to) {
                break;
            }
            if (token.start() > at) {
                metrics.draw(gfx, line, at, Math.min(token.start(), to), baseX, y, th.color(TokenType.TEXT));
            }
            int s = Math.max(token.start(), at);
            int e = Math.min(token.end(), to);
            metrics.draw(gfx, line, s, e, baseX, y, th.color(token.type()));
            at = e;
        }
        if (at < to) {
            metrics.draw(gfx, line, at, to, baseX, y, th.color(TokenType.TEXT));
        }
    }

    private static void squiggle(GuiGraphicsExtractor gfx, int x0, int x1, int y, int rgb) {
        int c = argb(rgb);
        for (int x = x0; x < x1; x += 2) {
            int dy = ((x - x0) / 2) % 2;
            gfx.fill(x, y + dy, Math.min(x + 2, x1), y + dy + 1, c);
        }
    }

    /** Line and column of the bracket at (or just before) the caret and of its partner, or {@code null}. */
    private int[] matchingBracket(Document doc) {
        TextBuffer b = doc.buffer();
        Pos caret = b.caret();
        String line = b.line(caret.line());
        Highlighting colors = doc.highlighting();
        for (int col : new int[] {caret.col(), caret.col() - 1}) {
            if (col < 0 || col >= line.length()) {
                continue;
            }
            char c = line.charAt(col);
            int dir = "([{".indexOf(c) >= 0 ? 1 : ")]}".indexOf(c) >= 0 ? -1 : 0;
            if (dir == 0) {
                continue;
            }
            Token tok = colors.tokenAt(caret.line(), col);
            if (tok != null && tok.type() != TokenType.PUNCT) {
                continue;
            }
            char open = dir > 0 ? c : "([{".charAt(")]}".indexOf(c));
            char close = dir > 0 ? ")]}".charAt("([{".indexOf(c)) : c;
            int depth = 0;
            int l = caret.line();
            int k = col;
            int budget = 200_000;
            while (budget-- > 0) {
                String text = b.line(l);
                if (k >= 0 && k < text.length()) {
                    char d = text.charAt(k);
                    if (d == open || d == close) {
                        Token tt = colors.tokenAt(l, k);
                        if (tt == null || tt.type() == TokenType.PUNCT) {
                            depth += d == open ? dir : -dir;
                            if (depth == 0) {
                                return new int[] {caret.line(), col, l, k};
                            }
                        }
                    }
                }
                k += dir;
                if (k < 0) {
                    if (--l < 0) {
                        return null;
                    }
                    k = b.line(l).length() - 1;
                } else if (k >= b.line(l).length() && dir > 0) {
                    if (++l >= b.lineCount()) {
                        return null;
                    }
                    k = 0;
                    if (b.line(l).isEmpty()) {
                        k = -1;
                        while (l < b.lineCount() && b.line(l).isEmpty()) {
                            l++;
                        }
                        if (l >= b.lineCount()) {
                            return null;
                        }
                        k = 0;
                    }
                }
            }
            return null;
        }
        return null;
    }

    private void drawWelcome(GuiGraphicsExtractor gfx, Theme th) {
        int cx = edX + (vw - edX) / 2;
        int y = textTop + Math.max(10, (textBottom - textTop) / 2 - 70);
        gfx.centeredText(font, "Config Editor", cx, y, argb(th.foreground()));
        gfx.centeredText(font, "Pick a file on the left, or search with Ctrl+P.", cx, y + 14, argb(th.faint()));
        String[][] keys = {{"Ctrl+S", "Save"}, {"Ctrl+F / Ctrl+R", "Find / Replace"}, {"Ctrl+G", "Go to line"},
                {"Ctrl+Z / Ctrl+Y", "Undo / Redo"}, {"Ctrl+/", "Comment line"}, {"Ctrl+D", "Duplicate line"},
                {"Alt+Up / Down", "Move line"}, {"F2 / F8", "Next problem"}, {"Ctrl+Space", "Suggestions"}, {"Ctrl+Click", "Flip true / false"},
                {"Ctrl+Scroll", "Change a number"}};
        int ky = y + 36;
        for (String[] k : keys) {
            gfx.text(font, k[0], cx - 6 - font.width(k[0]), ky, argb(th.accent()), false);
            gfx.text(font, k[1], cx + 6, ky, argb(th.panelText()), false);
            ky += 11;
        }
    }

    private void drawStatus(GuiGraphicsExtractor gfx, Theme th, double mx, double my) {
        int y = vh - STATUS;
        gfx.fill(0, y, vw, vh, argb(th.panelAlt()));
        gfx.fill(0, y, vw, y + 1, argb(th.border()));
        Document doc = active();
        if (doc == null) {
            gfx.text(font, tree.root().getFileName() == null ? "" : "Game folder: " + tree.root(), 6, y + 3, argb(th.faint()), false);
            return;
        }
        TextBuffer b = doc.buffer();
        List<Problem> problems = doc.problems();
        long errors = problems.stream().filter(Problem::isError).count();
        long warnings = problems.size() - errors;
        String right = "Ln " + (b.caret().line() + 1) + ", Col " + (b.caret().col() + 1)
                + (b.hasSelection() ? " (" + b.selectedText().length() + " selected)" : "")
                + "   " + doc.language().display() + "   " + doc.charsetName() + "   " + doc.lineBreakName();
        int rx = vw - 6 - font.width(right);
        gfx.text(font, right, rx, y + 3, argb(th.panelText()), false);
        String left;
        int color;
        Problem here = null;
        for (Problem p : problems) {
            if (p.line() == b.caret().line()) {
                here = p;
                break;
            }
        }
        if (problems.isEmpty()) {
            left = doc.language() == Language.TEXT || doc.language() == Language.MARKDOWN ? "Plain text" : "No problems";
            color = th.ok();
        } else if (here != null) {
            left = "Line " + (here.line() + 1) + ": " + here.message();
            color = here.isError() ? th.error() : th.warning();
        } else {
            left = (errors > 0 ? errors + (errors == 1 ? " error" : " errors") : "")
                    + (errors > 0 && warnings > 0 ? ", " : "")
                    + (warnings > 0 ? warnings + (warnings == 1 ? " warning" : " warnings") : "") + "   (F2 jumps there)";
            color = errors > 0 ? th.error() : th.warning();
        }
        int room = rx - 16;
        if (font.width(left) > room) {
            left = font.plainSubstrByWidth(left, Math.max(0, room - font.width("..."))) + "...";
        }
        gfx.fill(6, y + 4, 10, y + 8, argb(color));
        gfx.text(font, left, 14, y + 3, argb(color), false);
        if (!problems.isEmpty()) {
            buttons.add(new Button(0, y, Math.min(room + 14, font.width(left) + 16), STATUS, "", null, () -> jumpToProblem(true), false));
        }
    }

    private void drawMenu(GuiGraphicsExtractor gfx, Theme th, double mx, double my) {
        if (menu == Menu.NONE) {
            preview = null;
            return;
        }
        int w = menu == Menu.THEME ? 150 : 210;
        int x = Math.max(4, vw - w - 50);
        int y = TOP;
        if (menu == Menu.THEME) {
            int h = Theme.ALL.size() * 13 + 6;
            box(gfx, th, x, y, w, h);
            Theme hovered = null;
            for (int i = 0; i < Theme.ALL.size(); i++) {
                Theme option = Theme.ALL.get(i);
                int ry = y + 3 + i * 13;
                boolean hover = mx >= x && mx < x + w && my >= ry && my < ry + 13;
                if (hover) {
                    hovered = option;
                    gfx.fill(x + 1, ry, x + w - 1, ry + 13, argb(theme.hover()));
                }
                gfx.fill(x + 6, ry + 3, x + 12, ry + 10, argb(option.background()));
                gfx.fill(x + 12, ry + 3, x + 16, ry + 10, argb(option.color(TokenType.KEY)));
                gfx.fill(x + 16, ry + 3, x + 20, ry + 10, argb(option.color(TokenType.STRING)));
                gfx.outline(x + 6, ry + 3, 14, 7, argb(theme.border()));
                int color = option == theme ? theme.accent() : theme.panelText();
                gfx.text(font, option.name(), x + 26, ry + 3, argb(color), false);
                buttons.add(new Button(x, ry, w, 13, "", null, () -> {
                    theme = option;
                    preview = null;
                    menu = Menu.NONE;
                    ConfigEditorMod.theme.set(option.id());
                    ConfigEditorMod.config.save();
                }, false));
            }
            preview = hovered;
            return;
        }
        preview = null;
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        labels.add(check(ConfigEditorMod.monospace.get()) + "Monospace font (Unifont)");
        actions.add(() -> toggle(ConfigEditorMod.monospace));
        labels.add(check(ConfigEditorMod.whitespace.get()) + "Show spaces and tabs");
        actions.add(() -> toggle(ConfigEditorMod.whitespace));
        labels.add(check(ConfigEditorMod.autoClose.get()) + "Auto-close brackets and quotes");
        actions.add(() -> toggle(ConfigEditorMod.autoClose));
        labels.add(check(ConfigEditorMod.autoComplete.get()) + "Suggestions while typing (Ctrl+Space)");
        actions.add(() -> toggle(ConfigEditorMod.autoComplete));
        labels.add(check(ConfigEditorMod.backups.get()) + "Keep backups when saving");
        actions.add(() -> toggle(ConfigEditorMod.backups));
        labels.add("Tab size: " + ConfigEditorMod.tabSize.get());
        actions.add(() -> {
            int next = ConfigEditorMod.tabSize.get() >= 8 ? 2 : ConfigEditorMod.tabSize.get() == 2 ? 4 : 8;
            ConfigEditorMod.tabSize.set(next);
            ConfigEditorMod.config.save();
        });
        int s = ConfigEditorMod.scale.get();
        labels.add("Editor size: " + (s == 0 ? "Auto (" + targetScale() + ")" : String.valueOf(s)));
        actions.add(() -> {
            ConfigEditorMod.scale.set((ConfigEditorMod.scale.get() + 1) % 7);
            ConfigEditorMod.config.save();
        });
        labels.add("Open backups folder");
        actions.add(() -> {
            Path dir = minecraft.gameDirectory.toPath().resolve("configeditor").resolve("backups");
            try {
                Files.createDirectories(dir);
            } catch (IOException ignored) {
                // Opening still shows the parent.
            }
            if (!Platform.openFolder(dir)) {
                toast("Backups are in " + dir, theme.accent());
            }
        });
        labels.add("Refresh file list");
        actions.add(() -> {
            tree.refresh();
            resultsFor = "";
            toast("File list refreshed.", theme.accent());
        });
        labels.add("Keyboard shortcuts");
        actions.add(() -> dialog = shortcuts());
        int h = labels.size() * 13 + 6;
        x = Math.max(4, vw - w - 4);
        box(gfx, th, x, y, w, h);
        for (int i = 0; i < labels.size(); i++) {
            int ry = y + 3 + i * 13;
            boolean hover = mx >= x && mx < x + w && my >= ry && my < ry + 13;
            if (hover) {
                gfx.fill(x + 1, ry, x + w - 1, ry + 13, argb(th.hover()));
            }
            gfx.text(font, labels.get(i), x + 8, ry + 3, argb(th.panelText()), false);
            Runnable action = actions.get(i);
            buttons.add(new Button(x, ry, w, 13, "", null, action, false));
        }
    }

    private static String check(boolean on) {
        return on ? "[x] " : "[  ] ";
    }

    private static void toggle(my.celium.org.config.ConfigValue<Boolean> value) {
        value.set(!value.get());
        ConfigEditorMod.config.save();
    }

    private Dialog shortcuts() {
        return new Dialog("Keyboard shortcuts", List.of(
                "Ctrl+S save, Ctrl+Shift+S save all, Ctrl+W close tab, Ctrl+Tab next tab",
                "Ctrl+P search files, Ctrl+F find, Ctrl+R replace, Ctrl+G go to line",
                "Ctrl+Z undo, Ctrl+Y or Ctrl+Shift+Z redo, Ctrl+A select all",
                "Ctrl+C / Ctrl+X copy / cut (the whole line when nothing is selected)",
                "Ctrl+D duplicate, Ctrl+Shift+K delete line, Alt+Up/Down move line",
                "Ctrl+/ comment, Tab / Shift+Tab indent, Ctrl+Backspace delete word",
                "F2 or F8 next problem, Shift+F2 previous problem",
                "Ctrl+Click on true/false flips it, Ctrl+Scroll on a number changes it",
                "(Shift+Ctrl+Scroll changes it by whole units)"),
                List.of("OK"), List.of(() -> { }));
    }

    private void box(GuiGraphicsExtractor gfx, Theme th, int x, int y, int w, int h) {
        gfx.fill(x + 2, y + 2, x + w + 2, y + h + 2, 0x40000000);
        gfx.fill(x, y, x + w, y + h, argb(th.panel()));
        gfx.outline(x, y, w, h, argb(th.border()));
    }

    private void drawTooltip(GuiGraphicsExtractor gfx, Theme th, double mx, double my) {
        if (dialog != null || menu != Menu.NONE || drag != Drag.NONE || overPopup(mx, my)) {
            return;
        }
        String tip = null;
        for (Button b : buttons) {
            if (b.tip() != null && b.contains(mx, my)) {
                tip = b.tip();
            }
        }
        Tab tab = activeTab();
        if (tip == null && tab != null && my >= textTop && my < textBottom - SCROLLBAR && mx >= edX && mx < textRight) {
            Map<Integer, List<Problem>> problems = problemLines(tab.doc);
            int line = (int) ((my - textTop + tab.scrollY) / lh());
            List<Problem> ps = problems.get(line);
            if (ps != null && line < tab.doc.buffer().lineCount()) {
                String text = tab.doc.buffer().line(line);
                int col = metrics.col(text, (int) (mx - textX + tab.scrollX));
                for (Problem p : ps) {
                    int s = Math.min(p.start(), text.length());
                    int e = Math.max(Math.min(p.end(), text.length()), s + 1);
                    if (mx < textX || col >= s && col <= e) {
                        tip = p.message();
                        break;
                    }
                }
            }
            if (tip == null && line < tab.doc.buffer().lineCount() && mx >= textX) {
                tip = settingTip(tab.doc, line, metrics.col(tab.doc.buffer().line(line), (int) (mx - textX + tab.scrollX)));
            }
            if (tip == null && line < tab.doc.buffer().lineCount() && mx >= textX) {
                String text = tab.doc.buffer().line(line);
                int col = metrics.col(text, (int) (mx - textX + tab.scrollX));
                Token token = tab.doc.highlighting().tokenAt(line, Math.min(col, Math.max(0, text.length() - 1)));
                if (token != null && (token.type() == TokenType.KEYWORD || token.type() == TokenType.NUMBER) && col < text.length()) {
                    String word = text.substring(token.start(), token.end());
                    if (QuickEdit.toggle(word) != null) {
                        tip = "Ctrl+Click: change to " + QuickEdit.toggle(word);
                    } else if (QuickEdit.step(word, 1, false) != null) {
                        tip = "Ctrl+Scroll: change the number";
                    }
                }
            }
        }
        if (tip == null) {
            return;
        }
        List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal(tip), 220);
        int w = 0;
        for (var l : lines) {
            w = Math.max(w, font.width(l));
        }
        int h = lines.size() * 10 + 6;
        int x = (int) Math.min(mx + 10, vw - w - 10);
        int y = (int) my + 14;
        if (y + h > vh - 2) {
            y = (int) my - h - 4;
        }
        box(gfx, th, x, y, w + 8, h);
        for (int i = 0; i < lines.size(); i++) {
            gfx.text(font, lines.get(i), x + 4, y + 4 + i * 10, argb(th.panelText()), false);
        }
    }

    private void drawToast(GuiGraphicsExtractor gfx, Theme th) {
        if (toast == null || System.currentTimeMillis() > toastUntil) {
            return;
        }
        List<net.minecraft.util.FormattedCharSequence> lines = font.split(Component.literal(toast), Math.min(260, vw - edX - 20));
        int w = 0;
        for (var l : lines) {
            w = Math.max(w, font.width(l));
        }
        int h = lines.size() * 10 + 8;
        int x = vw - w - 22;
        int y = vh - STATUS - h - 8;
        box(gfx, th, x, y, w + 14, h);
        gfx.fill(x, y, x + 2, y + h, argb(toastColor));
        for (int i = 0; i < lines.size(); i++) {
            gfx.text(font, lines.get(i), x + 8, y + 5 + i * 10, argb(th.panelText()), false);
        }
    }

    private int[] dialogBox() {
        int w = 300;
        for (String line : dialog.lines()) {
            w = Math.max(w, Math.min(vw - 40, font.width(line) + 24));
        }
        int textLines = 0;
        for (String line : dialog.lines()) {
            textLines += font.split(Component.literal(line), w - 24).size();
        }
        int h = 30 + textLines * 10 + 30;
        return new int[] {(vw - w) / 2, (vh - h) / 2, w, h};
    }

    private void drawDialog(GuiGraphicsExtractor gfx, Theme th, double mx, double my) {
        gfx.fill(0, 0, vw, vh, 0x80000000);
        int[] r = dialogBox();
        int x = r[0];
        int y = r[1];
        int w = r[2];
        int h = r[3];
        box(gfx, th, x, y, w, h);
        gfx.fill(x, y, x + w, y + 2, argb(th.accent()));
        gfx.text(font, dialog.title(), x + 12, y + 10, argb(th.foreground()), false);
        int ty = y + 26;
        for (String line : dialog.lines()) {
            for (var part : font.split(Component.literal(line), w - 24)) {
                gfx.text(font, part, x + 12, ty, argb(th.panelText()), false);
                ty += 10;
            }
        }
        int bx = x + w - 10;
        for (int i = dialog.labels().size() - 1; i >= 0; i--) {
            String label = dialog.labels().get(i);
            int bw = Math.max(60, font.width(label) + 16);
            bx -= bw;
            int by = y + h - 24;
            boolean hover = mx >= bx && mx < bx + bw && my >= by && my < by + 16;
            boolean primary = i == 0;
            gfx.fill(bx, by, bx + bw, by + 16, argb(primary ? th.accent() : hover ? th.hover() : th.panelAlt()));
            if (hover && primary) {
                gfx.fill(bx, by, bx + bw, by + 16, 0x30FFFFFF);
            }
            gfx.outline(bx, by, bw, 16, argb(primary ? th.accent() : th.border()));
            int color = primary ? 0xFFFFFF : th.panelText();
            gfx.text(font, label, bx + (bw - font.width(label)) / 2, by + 4, argb(color), false);
            bx -= 6;
        }
    }

    private void dialogClick(double mx, double my) {
        int[] r = dialogBox();
        int bx = r[0] + r[2] - 10;
        for (int i = dialog.labels().size() - 1; i >= 0; i--) {
            String label = dialog.labels().get(i);
            int bw = Math.max(60, font.width(label) + 16);
            bx -= bw;
            int by = r[1] + r[3] - 24;
            if (mx >= bx && mx < bx + bw && my >= by && my < by + 16) {
                runDialog(i);
                return;
            }
            bx -= 6;
        }
    }

    private void runDialog(int index) {
        Dialog d = dialog;
        dialog = null;
        d.actions().get(index).run();
    }

    // ---- find / replace / go to ----

    private void openFind(boolean withReplace) {
        TextBuffer b = buffer();
        if (b == null) {
            return;
        }
        gotoOpen = false;
        findOpen = true;
        replaceOpen = withReplace;
        if (b.hasSelection() && b.selectionStart().line() == b.selectionEnd().line()) {
            find.set(b.selectedText());
        } else {
            find.text.selectAll();
        }
        focus = withReplace && !find.value().isEmpty() ? Focus.REPLACE : Focus.FIND;
        if (focus == Focus.REPLACE) {
            replace.text.selectAll();
        }
    }

    private void closeBars() {
        findOpen = false;
        replaceOpen = false;
        gotoOpen = false;
        focus = active() != null ? Focus.EDITOR : Focus.TREE;
    }

    private void refreshMatches() {
        Document doc = active();
        if (doc == null || !findOpen) {
            matches = List.of();
            return;
        }
        String q = find.value();
        if (!q.equals(matchedFor) || doc.buffer().revision() != matchedRevision || matchCase != matchedCase) {
            matches = doc.buffer().findAll(q, matchCase);
            matchedFor = q;
            matchedRevision = doc.buffer().revision();
            matchedCase = matchCase;
        }
    }

    private List<Pos[]> matchesOnLine(int line) {
        List<Pos[]> out = new ArrayList<>();
        int lo = 0;
        int hi = matches.size() - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (matches.get(mid)[0].line() < line) {
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        for (int i = lo; i < matches.size() && matches.get(i)[0].line() == line; i++) {
            out.add(matches.get(i));
        }
        return out;
    }

    private int currentMatch() {
        TextBuffer b = buffer();
        if (b == null) {
            return -1;
        }
        for (int i = 0; i < matches.size(); i++) {
            if (matches.get(i)[0].equals(b.selectionStart()) && matches.get(i)[1].equals(b.selectionEnd())) {
                return i;
            }
        }
        return -1;
    }

    private void nextMatch(int dir) {
        TextBuffer b = buffer();
        refreshMatches();
        if (b == null || matches.isEmpty()) {
            return;
        }
        Pos from = dir > 0 ? b.selectionEnd() : b.selectionStart();
        Pos[] pick = null;
        if (dir > 0) {
            for (Pos[] m : matches) {
                if (!m[0].before(from)) {
                    pick = m;
                    break;
                }
            }
            if (pick == null) {
                pick = matches.get(0);
            }
        } else {
            for (int i = matches.size() - 1; i >= 0; i--) {
                if (matches.get(i)[1].compareTo(from) <= 0 && !matches.get(i)[0].equals(from)) {
                    pick = matches.get(i);
                    break;
                }
            }
            if (pick == null) {
                pick = matches.get(matches.size() - 1);
            }
        }
        b.select(pick[0], pick[1]);
        centerIfHidden();
    }

    private void centerIfHidden() {
        Tab tab = activeTab();
        if (tab == null) {
            return;
        }
        int y = tab.doc.buffer().caret().line() * lh();
        if (y < tab.scrollY || y > tab.scrollY + viewH() - lh()) {
            centerOnCaret();
        } else {
            revealCaret();
        }
    }

    private void replaceOne() {
        TextBuffer b = buffer();
        if (b == null || find.value().isEmpty()) {
            return;
        }
        if (currentMatch() >= 0) {
            b.paste(replace.value());
        }
        refreshMatches();
        nextMatch(1);
    }

    private void replaceEvery() {
        TextBuffer b = buffer();
        if (b == null || find.value().isEmpty()) {
            return;
        }
        int n = b.replaceAllMatches(find.value(), replace.value(), matchCase);
        toast(n == 0 ? "Nothing to replace." : "Replaced " + n + (n == 1 ? " match." : " matches."), t().accent());
    }

    private void goToLine() {
        TextBuffer b = buffer();
        if (b == null) {
            return;
        }
        String v = gotoLine.value().trim();
        try {
            String[] parts = v.split("[:,\\s]+");
            int line = Integer.parseInt(parts[0]) - 1;
            int col = parts.length > 1 ? Integer.parseInt(parts[1]) - 1 : 0;
            b.setCaret(new Pos(Math.max(0, line), Math.max(0, col)), false);
            gotoOpen = false;
            focus = Focus.EDITOR;
            centerOnCaret();
        } catch (NumberFormatException e) {
            gotoLine.error = true;
        }
    }

    private void jumpToProblem(boolean forward) {
        Document doc = active();
        if (doc == null) {
            return;
        }
        List<Problem> problems = doc.problems();
        if (problems.isEmpty()) {
            toast("No problems in this file.", t().ok());
            return;
        }
        Pos caret = doc.buffer().caret();
        Problem pick = null;
        List<Problem> sorted = new ArrayList<>(problems);
        sorted.sort((a, c) -> a.line() != c.line() ? Integer.compare(a.line(), c.line()) : Integer.compare(a.start(), c.start()));
        if (forward) {
            for (Problem p : sorted) {
                if (p.line() > caret.line() || p.line() == caret.line() && p.start() > caret.col()) {
                    pick = p;
                    break;
                }
            }
            if (pick == null) {
                pick = sorted.get(0);
            }
        } else {
            for (int i = sorted.size() - 1; i >= 0; i--) {
                Problem p = sorted.get(i);
                if (p.line() < caret.line() || p.line() == caret.line() && p.start() < caret.col()) {
                    pick = p;
                    break;
                }
            }
            if (pick == null) {
                pick = sorted.get(sorted.size() - 1);
            }
        }
        doc.buffer().setCaret(new Pos(pick.line(), pick.start()), false);
        focus = Focus.EDITOR;
        centerIfHidden();
        toast(pick.message(), pick.isError() ? t().error() : t().warning());
    }

    // ---- input ----

    private double vx(double x) {
        return x / scale;
    }

    private double vy(double y) {
        return y / scale;
    }

    @Override
    public void mouseMoved(double x, double y) {
        lastMouseX = vx(x);
        lastMouseY = vy(y);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        layout();
        double mx = vx(event.x());
        double my = vy(event.y());
        lastMouseX = mx;
        lastMouseY = my;
        int button = event.button();
        boolean left = button == InputConstants.MOUSE_BUTTON_LEFT;
        boolean middle = button == InputConstants.MOUSE_BUTTON_MIDDLE;
        if (popup != null && dialog == null) {
            if (overPopup(mx, my)) {
                int row = (int) ((my - popY - 2) / POP_ROW);
                if (left && row >= 0 && row < popRows) {
                    acceptPopup(popupTop + row);
                }
                return true;
            }
            popup = null;
        }
        if (dialog != null) {
            if (left) {
                dialogClick(mx, my);
            }
            return true;
        }
        if (menu != Menu.NONE) {
            for (Button b : new ArrayList<>(buttons)) {
                if (b.label().isEmpty() && b.tip() == null && b.contains(mx, my)) {
                    b.action().run();
                    if (menu == Menu.THEME) {
                        menu = Menu.NONE;
                    }
                    return true;
                }
            }
            boolean onMenuButton = buttons.stream().anyMatch(b -> ("Theme".equals(b.label()) || "Settings".equals(b.label())) && b.contains(mx, my));
            if (!onMenuButton) {
                menu = Menu.NONE;
                return true;
            }
        }
        if (left) {
            for (Button b : new ArrayList<>(buttons)) {
                if (b.contains(mx, my)) {
                    b.action().run();
                    return true;
                }
            }
        }
        // Sidebar resize handle.
        if (left && Math.abs(mx - sideW) <= 2 && my > TOP && my < vh - STATUS) {
            drag = Drag.SPLIT;
            return true;
        }
        if (mx < sideW) {
            return clickSidebar(mx, my, left, middle);
        }
        if (my >= TOP && my < TOP + TABS) {
            return clickTabs(mx, left, middle);
        }
        if (findOpen && find.contains(mx, my)) {
            focus = Focus.FIND;
            find.click(font, mx, event.hasShiftDown());
            return true;
        }
        if (findOpen && replaceOpen && replace.contains(mx, my)) {
            focus = Focus.REPLACE;
            replace.click(font, mx, event.hasShiftDown());
            return true;
        }
        if (gotoOpen && gotoLine.contains(mx, my)) {
            focus = Focus.GOTO;
            gotoLine.click(font, mx, event.hasShiftDown());
            return true;
        }
        Tab tab = activeTab();
        if (tab != null && left && my >= textTop && my < textBottom) {
            int bottom = textBottom - SCROLLBAR;
            if (mx >= vw - SCROLLBAR && my < bottom) {
                drag = Drag.VBAR;
                scrollBarTo(tab, my);
                return true;
            }
            if (my >= bottom) {
                drag = Drag.HBAR;
                hScrollTo(tab, mx);
                return true;
            }
            focus = Focus.EDITOR;
            TextBuffer b = tab.doc.buffer();
            Pos pos = posAt(tab, mx, my);
            if (mx < textX - 2) {
                // Gutter: select the whole line.
                b.select(new Pos(pos.line(), 0), pos.line() + 1 < b.lineCount() ? new Pos(pos.line() + 1, 0) : new Pos(pos.line(), b.line(pos.line()).length()));
                dragWordStart = new Pos(pos.line(), 0);
                dragWordEnd = b.caret();
                drag = Drag.TEXT;
                return true;
            }
            if (event.hasControlDown() && quickToggle(tab, pos)) {
                return true;
            }
            long now = System.currentTimeMillis();
            clicks = doubleClick || (now - lastClick < 350 && pos.equals(lastClickPos)) ? clicks + 1 : 1;
            lastClick = now;
            lastClickPos = pos;
            if (clicks == 2) {
                Pos[] word = b.wordAt(pos);
                b.select(word[0], word[1]);
                dragWordStart = word[0];
                dragWordEnd = word[1];
            } else if (clicks >= 3) {
                b.select(new Pos(pos.line(), 0), pos.line() + 1 < b.lineCount() ? new Pos(pos.line() + 1, 0) : new Pos(pos.line(), b.line(pos.line()).length()));
                dragWordStart = new Pos(pos.line(), 0);
                dragWordEnd = b.caret();
                clicks = 3;
            } else {
                b.setCaret(pos, event.hasShiftDown());
                dragWordStart = null;
            }
            drag = Drag.TEXT;
            return true;
        }
        if (tab != null && middle && my >= textTop) {
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    private boolean clickSidebar(double mx, double my, boolean left, boolean middle) {
        if (filter.contains(mx, my)) {
            focus = Focus.FILTER;
            filter.click(font, mx, false);
            return true;
        }
        int top = treeTop();
        if (my < top || my >= vh - STATUS) {
            return true;
        }
        if (mx >= sideW - SCROLLBAR) {
            drag = Drag.TREEBAR;
            treeBarTo(my);
            return true;
        }
        int index = (int) ((my - top + treeScroll) / ROW);
        if (!filter.value().trim().isEmpty()) {
            if (index >= 0 && index < results.size() && left) {
                open(results.get(index));
                filter.set("");
                filter.text.setCaret(Pos.START, false);
                resultsFor = "";
                tree.reveal(results.get(index));
                revealCaret();
            }
            return true;
        }
        focus = Focus.TREE;
        if (index >= 0 && index < rows.size()) {
            FileTree.Node node = rows.get(index);
            if (node.folder) {
                node.open = !node.open;
            } else if (left || middle) {
                open(node.path);
                if (middle) {
                    focus = Focus.TREE;
                }
            }
        }
        return true;
    }

    private boolean clickTabs(double mx, boolean left, boolean middle) {
        int x = edX - tabOffset();
        for (int i = 0; i < TABS_OPEN.size(); i++) {
            int w = tabWidth(TABS_OPEN.get(i));
            if (mx >= x && mx < x + w) {
                if (middle || left && mx >= x + w - 11) {
                    closeTab(i);
                } else if (left) {
                    activeIndex = i;
                    focus = Focus.EDITOR;
                }
                return true;
            }
            x += w;
        }
        return true;
    }

    /** Ctrl+click on true/false (or yes/no, on/off) flips it. */
    private boolean quickToggle(Tab tab, Pos pos) {
        TextBuffer b = tab.doc.buffer();
        Pos[] word = b.wordAt(pos);
        String text = b.textBetween(word[0], word[1]);
        String flipped = QuickEdit.toggle(text);
        if (flipped == null) {
            return false;
        }
        Token token = tab.doc.highlighting().tokenAt(pos.line(), word[0].col());
        if (token != null && (token.type() == TokenType.KEY || token.type() == TokenType.COMMENT)) {
            return false;
        }
        b.replace(word[0], word[1], flipped, TextBuffer.Kind.OTHER);
        b.setCaret(new Pos(pos.line(), word[0].col() + flipped.length()), false);
        toast(text + " -> " + flipped + "   (Ctrl+S saves)", t().accent());
        return true;
    }

    /** Ctrl+scroll on a number steps it. */
    private boolean quickStep(Tab tab, double mx, double my, int dir, boolean coarse) {
        Pos pos = posAt(tab, mx, my);
        TextBuffer b = tab.doc.buffer();
        String line = b.line(pos.line());
        if (line.isEmpty()) {
            return false;
        }
        Token token = tab.doc.highlighting().tokenAt(pos.line(), Math.min(pos.col(), line.length() - 1));
        if (token == null || pos.col() > token.end()) {
            return false;
        }
        int s = token.start();
        int e = token.end();
        String text = line.substring(s, e);
        if (token.type() == TokenType.STRING) {
            // Plain values (properties, YAML) are colored as text; step them when they are numbers.
            String strip = text.strip();
            if (QuickEdit.step(strip, 1, false) == null) {
                return false;
            }
            s += text.indexOf(strip);
            e = s + strip.length();
            text = strip;
        } else if (token.type() != TokenType.NUMBER) {
            return false;
        }
        String next = QuickEdit.step(text, dir, coarse);
        if (next == null) {
            return false;
        }
        b.replace(new Pos(pos.line(), s), new Pos(pos.line(), e), next, TextBuffer.Kind.OTHER);
        b.setCaret(new Pos(pos.line(), s + next.length()), false);
        return true;
    }

    private Pos posAt(Tab tab, double mx, double my) {
        TextBuffer b = tab.doc.buffer();
        int line = (int) Math.floor((my - textTop + tab.scrollY) / lh());
        if (line < 0) {
            return new Pos(0, 0);
        }
        if (line >= b.lineCount()) {
            return b.end();
        }
        String text = b.line(line);
        return new Pos(line, metrics.col(text, (int) Math.round(mx - textX + tab.scrollX)));
    }

    private void scrollBarTo(Tab tab, double my) {
        int h = textBottom - SCROLLBAR - textTop;
        double frac = (my - textTop) / Math.max(1, h);
        tab.scrollY = frac * (tab.doc.buffer().lineCount() * lh()) - viewH() / 2.0;
        clampScroll(tab);
    }

    private void hScrollTo(Tab tab, double mx) {
        double frac = (mx - textX) / Math.max(1, textRight - textX);
        tab.scrollX = frac * (maxLineWidth(tab.doc) + 40) - viewW() / 2.0;
        clampScroll(tab);
    }

    private void treeBarTo(double my) {
        int top = treeTop();
        int h = vh - STATUS - top;
        int content = (filter.value().trim().isEmpty() ? rows.size() : results.size()) * ROW;
        treeScroll = Math.max(0, Math.min(content - h, (my - top) / Math.max(1, h) * content - h / 2.0));
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        double mx = vx(event.x());
        double my = vy(event.y());
        lastMouseX = mx;
        lastMouseY = my;
        Tab tab = activeTab();
        switch (drag) {
            case SPLIT -> sidebarWidth = (int) Math.max(80, Math.min(vw / 2.0, mx));
            case TREEBAR -> treeBarTo(my);
            case VBAR -> {
                if (tab != null) {
                    scrollBarTo(tab, my);
                }
            }
            case HBAR -> {
                if (tab != null) {
                    hScrollTo(tab, mx);
                }
            }
            case TEXT -> {
                if (tab != null) {
                    dragSelect(tab, mx, my);
                }
            }
            default -> {
                return super.mouseDragged(event, dx, dy);
            }
        }
        return true;
    }

    private void dragSelect(Tab tab, double mx, double my) {
        TextBuffer b = tab.doc.buffer();
        // Dragging past the edges scrolls.
        if (my < textTop) {
            tab.scrollY -= lh();
        } else if (my > textBottom - SCROLLBAR) {
            tab.scrollY += lh();
        }
        if (mx > textRight) {
            tab.scrollX += 8;
        } else if (mx < textX && tab.scrollX > 0) {
            tab.scrollX -= 8;
        }
        clampScroll(tab);
        Pos pos = posAt(tab, Math.max(textX, mx), my);
        if (dragWordStart != null && clicks >= 2) {
            Pos[] word = clicks == 2 ? b.wordAt(pos)
                    : new Pos[] {new Pos(pos.line(), 0), pos.line() + 1 < b.lineCount() ? new Pos(pos.line() + 1, 0) : new Pos(pos.line(), b.line(pos.line()).length())};
            if (pos.before(dragWordStart)) {
                b.select(dragWordEnd, word[0]);
            } else {
                b.select(dragWordStart, word[1]);
            }
        } else if (dragWordStart != null) {
            Pos end = pos.line() + 1 < b.lineCount() ? new Pos(pos.line() + 1, 0) : new Pos(pos.line(), b.line(pos.line()).length());
            if (pos.line() < dragWordStart.line()) {
                b.select(dragWordEnd, new Pos(pos.line(), 0));
            } else {
                b.select(dragWordStart, end);
            }
        } else {
            b.setCaret(pos, true);
        }
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        drag = Drag.NONE;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        layout();
        double mx = vx(x);
        double my = vy(y);
        if (dialog != null || menu != Menu.NONE) {
            return true;
        }
        if (overPopup(mx, my)) {
            int n = popup.items().size();
            popupTop = Math.max(0, Math.min(popupTop - (int) Math.signum(scrollY) * 2, n - popRows));
            popupSel = Math.max(popupTop, Math.min(popupSel, popupTop + popRows - 1));
            return true;
        }
        if (mx < sideW) {
            int top = treeTop();
            int h = vh - STATUS - top;
            int content = (filter.value().trim().isEmpty() ? rows.size() : results.size()) * ROW;
            treeScroll = Math.max(0, Math.min(Math.max(0, content - h), treeScroll - scrollY * ROW * 3));
            return true;
        }
        Tab tab = activeTab();
        if (tab == null || my < textTop) {
            return true;
        }
        boolean ctrl = minecraft.hasControlDown();
        boolean shift = minecraft.hasShiftDown();
        if (ctrl && scrollY != 0) {
            quickStep(tab, mx, my, scrollY > 0 ? 1 : -1, shift);
            return true;
        }
        if (shift && scrollX == 0) {
            tab.scrollX -= scrollY * 30;
        } else {
            tab.scrollY -= scrollY * lh() * 3;
            tab.scrollX -= scrollX * 30;
        }
        clampScroll(tab);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        layout();
        int key = event.key();
        int sc = Keys.shortcut(event);
        boolean ctrl = event.hasControlDown();
        boolean shift = event.hasShiftDown();
        boolean alt = event.hasAltDown();
        if (dialog != null) {
            if (key == InputConstants.KEY_ESCAPE) {
                runDialog(dialog.cancel());
            } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                runDialog(0);
            }
            return true;
        }
        if (menu != Menu.NONE && key == InputConstants.KEY_ESCAPE) {
            menu = Menu.NONE;
            return true;
        }
        menu = Menu.NONE;
        if (popup != null && key == InputConstants.KEY_ESCAPE) {
            popup = null;
            return true;
        }
        // Shortcuts that work everywhere in the editor.
        if (ctrl && sc == 's') {
            if (shift) {
                saveAllChecked(() -> toast("All files saved.", t().ok()));
            } else {
                save(activeTab(), null);
            }
            return true;
        }
        if (ctrl && (sc == 'p' || sc == 'e' && !shift)) {
            focus = Focus.FILTER;
            filter.text.selectAll();
            return true;
        }
        if (ctrl && sc == 'w') {
            closeTab(activeIndex);
            return true;
        }
        if (ctrl && key == InputConstants.KEY_TAB && !TABS_OPEN.isEmpty()) {
            activeIndex = Math.floorMod(activeIndex + (shift ? -1 : 1), TABS_OPEN.size());
            focus = Focus.EDITOR;
            return true;
        }
        if (active() != null) {
            if (ctrl && sc == 'f') {
                openFind(false);
                return true;
            }
            if (ctrl && (sc == 'r' || sc == 'h')) {
                openFind(true);
                return true;
            }
            if (ctrl && sc == 'g') {
                findOpen = false;
                gotoOpen = true;
                gotoLine.set("");
                gotoLine.error = false;
                focus = Focus.GOTO;
                return true;
            }
            if (key == InputConstants.KEY_F2 || key == InputConstants.KEY_F8) {
                jumpToProblem(!shift);
                return true;
            }
        }
        if (key == InputConstants.KEY_ESCAPE) {
            if (findOpen || gotoOpen) {
                closeBars();
            } else if (focus == Focus.FILTER && !filter.value().isEmpty()) {
                filter.set("");
                resultsFor = "";
            } else if (focus == Focus.FILTER) {
                focus = active() != null ? Focus.EDITOR : Focus.TREE;
            } else {
                requestClose();
            }
            return true;
        }
        return switch (focus) {
            case FILTER -> filterKey(event);
            case FIND -> findKey(event, find);
            case REPLACE -> findKey(event, replace);
            case GOTO -> gotoKey(event);
            case TREE -> treeKey(event);
            case EDITOR -> editorKey(event, ctrl, shift, alt);
        };
    }

    private boolean filterKey(KeyEvent e) {
        int key = e.key();
        if (!filter.value().trim().isEmpty()) {
            if (key == InputConstants.KEY_DOWN) {
                resultSel = Math.min(results.size() - 1, resultSel + 1);
                keepResultVisible();
                return true;
            }
            if (key == InputConstants.KEY_UP) {
                resultSel = Math.max(0, resultSel - 1);
                keepResultVisible();
                return true;
            }
            if ((key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) && !results.isEmpty()) {
                Path pick = results.get(Math.max(0, Math.min(resultSel, results.size() - 1)));
                open(pick);
                tree.reveal(pick);
                filter.set("");
                resultsFor = "";
                return true;
            }
        } else if (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_RETURN) {
            focus = Focus.TREE;
            return true;
        }
        return filter.key(e) || true;
    }

    private void keepResultVisible() {
        int top = treeTop();
        int h = vh - STATUS - top;
        double y = resultSel * ROW;
        if (y < treeScroll) {
            treeScroll = y;
        } else if (y + ROW > treeScroll + h) {
            treeScroll = y + ROW - h;
        }
    }

    private boolean findKey(KeyEvent e, Field field) {
        int key = e.key();
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            if (field == replace) {
                replaceOne();
            } else {
                nextMatch(e.hasShiftDown() ? -1 : 1);
            }
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            if (replaceOpen) {
                focus = focus == Focus.FIND ? Focus.REPLACE : Focus.FIND;
            }
            return true;
        }
        if (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_UP) {
            nextMatch(key == InputConstants.KEY_DOWN ? 1 : -1);
            return true;
        }
        field.key(e);
        return true;
    }

    private boolean gotoKey(KeyEvent e) {
        int key = e.key();
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            goToLine();
            return true;
        }
        gotoLine.error = false;
        gotoLine.key(e);
        return true;
    }

    private boolean treeKey(KeyEvent e) {
        int key = e.key();
        if (rows.isEmpty()) {
            return true;
        }
        Document doc = active();
        int index = -1;
        for (int i = 0; i < rows.size(); i++) {
            if (doc != null && rows.get(i).path.equals(doc.path())) {
                index = i;
            }
        }
        if (key == InputConstants.KEY_RETURN && doc != null) {
            focus = Focus.EDITOR;
            return true;
        }
        if (key == InputConstants.KEY_DOWN || key == InputConstants.KEY_UP) {
            int dir = key == InputConstants.KEY_DOWN ? 1 : -1;
            for (int i = index + dir; i >= 0 && i < rows.size(); i += dir) {
                if (!rows.get(i).folder) {
                    open(rows.get(i).path);
                    focus = Focus.TREE;
                    int top = treeTop();
                    int h = vh - STATUS - top;
                    if (i * ROW < treeScroll) {
                        treeScroll = i * ROW;
                    } else if ((i + 1) * ROW > treeScroll + h) {
                        treeScroll = (i + 1) * ROW - h;
                    }
                    break;
                }
            }
            return true;
        }
        return true;
    }

    private boolean editorKey(KeyEvent e, boolean ctrl, boolean shift, boolean alt) {
        Tab tab = activeTab();
        if (tab == null) {
            return true;
        }
        TextBuffer b = tab.doc.buffer();
        int key = e.key();
        int sc = Keys.shortcut(e);
        boolean moved = true;
        lastClick = System.currentTimeMillis();
        if (ctrl && key == InputConstants.KEY_SPACE) {
            refreshPopup(true);
            if (popup == null) {
                toast("No suggestions here.", t().faint());
            }
            return true;
        }
        if (modifierKey(key)) {
            return true;
        }
        boolean hadPopup = popup != null;
        boolean wasExplicit = popupExplicit;
        if (popup != null && !ctrl && !alt) {
            int n = popup.items().size();
            if (key == InputConstants.KEY_DOWN) {
                popupSel = (popupSel + 1) % n;
                return true;
            }
            if (key == InputConstants.KEY_UP) {
                popupSel = (popupSel - 1 + n) % n;
                return true;
            }
            if (key == InputConstants.KEY_PAGEDOWN) {
                popupSel = Math.min(n - 1, popupSel + POP_ROWS);
                return true;
            }
            if (key == InputConstants.KEY_PAGEUP) {
                popupSel = Math.max(0, popupSel - POP_ROWS);
                return true;
            }
            if (!shift && (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_TAB)) {
                acceptPopup(popupSel);
                return true;
            }
        }
        popup = null;
        if (hadPopup && (key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_DELETE)) {
            if (key == InputConstants.KEY_BACKSPACE) {
                b.deleteBackward(false);
            } else {
                b.deleteForward(false);
            }
            revealCaret();
            refreshPopup(wasExplicit);
            return true;
        }
        if (e.isSelectAll()) {
            b.selectAll();
            return true;
        }
        if (e.isCopy()) {
            minecraft.keyboardHandler.setClipboard(b.copyText());
            return true;
        }
        if (e.isCut()) {
            minecraft.keyboardHandler.setClipboard(b.cut());
            revealCaret();
            return true;
        }
        if (e.isPaste()) {
            String clip = minecraft.keyboardHandler.getClipboard();
            if (clip != null && !clip.isEmpty()) {
                if (clip.length() > 2_000_000) {
                    toast("The clipboard is too big to paste here.", t().error());
                } else {
                    b.paste(clip);
                }
            }
            revealCaret();
            return true;
        }
        if (ctrl && sc == 'z') {
            if (shift ? b.redo() : b.undo()) {
                revealCaret();
            }
            return true;
        }
        if (ctrl && sc == 'y') {
            if (b.redo()) {
                revealCaret();
            }
            return true;
        }
        if (ctrl && sc == 'd') {
            b.duplicate();
            revealCaret();
            return true;
        }
        if (ctrl && shift && sc == 'k') {
            b.deleteLines();
            revealCaret();
            return true;
        }
        if (ctrl && (sc == '/' || sc == '#')) {
            b.toggleComment(tab.doc.syntax().lineComment());
            return true;
        }
        if ((alt || ctrl && shift) && (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN)) {
            b.moveLines(key == InputConstants.KEY_UP ? -1 : 1);
            revealCaret();
            return true;
        }
        String unit = tab.doc.indentUnit(ConfigEditorMod.tabSize.get());
        if (key == InputConstants.KEY_LEFT) {
            b.moveLeft(shift, ctrl);
        } else if (key == InputConstants.KEY_RIGHT) {
            b.moveRight(shift, ctrl);
        } else if (key == InputConstants.KEY_UP) {
            if (ctrl) {
                tab.scrollY -= lh();
                clampScroll(tab);
                return true;
            }
            b.moveVertical(-1, shift);
        } else if (key == InputConstants.KEY_DOWN) {
            if (ctrl) {
                tab.scrollY += lh();
                clampScroll(tab);
                return true;
            }
            b.moveVertical(1, shift);
        } else if (key == InputConstants.KEY_PAGEUP) {
            b.moveVertical(-Math.max(1, viewH() / lh() - 1), shift);
            tab.scrollY -= viewH() - lh();
        } else if (key == InputConstants.KEY_PAGEDOWN) {
            b.moveVertical(Math.max(1, viewH() / lh() - 1), shift);
            tab.scrollY += viewH() - lh();
        } else if (key == InputConstants.KEY_HOME) {
            if (ctrl) {
                b.setCaret(Pos.START, shift);
            } else {
                b.moveHome(shift);
            }
        } else if (key == InputConstants.KEY_END) {
            if (ctrl) {
                b.setCaret(b.end(), shift);
            } else {
                b.moveEnd(shift);
            }
        } else if (key == InputConstants.KEY_BACKSPACE) {
            b.deleteBackward(ctrl);
        } else if (key == InputConstants.KEY_DELETE) {
            b.deleteForward(ctrl);
        } else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
            b.newline(unit);
        } else if (key == InputConstants.KEY_TAB) {
            if (shift || b.hasSelection() && b.selectionStart().line() != b.selectionEnd().line()) {
                b.indentLines(unit, shift);
            } else if (unit.equals("\t")) {
                b.type("\t");
            } else {
                // Spaces up to the next tab stop.
                int col = visualColumn(b.line(b.caret().line()), b.caret().col(), unit.length());
                int n = unit.length() - Math.floorMod(col, unit.length());
                b.type(" ".repeat(Math.max(1, n)));
            }
        } else {
            moved = false;
        }
        if (moved) {
            clampScroll(tab);
            revealCaret();
        }
        return true;
    }

    /** The column as a code editor counts it: tabs go to the next multiple of {@code tab}. */
    private static int visualColumn(String line, int col, int tab) {
        int v = 0;
        for (int i = 0; i < col && i < line.length(); i++) {
            v = line.charAt(i) == '\t' ? (v / tab + 1) * tab : v + 1;
        }
        return v;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        int cp = event.codepoint();
        if (cp < 0x20 || cp == 0x7F || dialog != null) {
            return true;
        }
        if (cp == ' ' && minecraft.hasControlDown()) {
            // Ctrl+Space opens suggestions; it must not type a space too.
            return true;
        }
        String s = new String(Character.toChars(cp));
        switch (focus) {
            case FILTER -> filter.type(s);
            case FIND -> find.type(s);
            case REPLACE -> replace.type(s);
            case GOTO -> {
                gotoLine.error = false;
                gotoLine.type(s);
            }
            case TREE -> {
                // Typing in the tree starts a file search.
                focus = Focus.FILTER;
                filter.set("");
                filter.type(s);
            }
            case EDITOR -> {
                typeInEditor(s);
                afterTyped(cp);
            }
        }
        return true;
    }

    // ---- suggestions ----

    private static boolean modifierKey(int key) {
        return key == InputConstants.KEY_LSHIFT || key == InputConstants.KEY_RSHIFT
                || key == InputConstants.KEY_LCONTROL || key == InputConstants.KEY_RCONTROL
                || key == InputConstants.KEY_LALT || key == InputConstants.KEY_RALT;
    }

    private void afterTyped(int cp) {
        Tab tab = activeTab();
        if (tab == null) {
            return;
        }
        boolean word = Character.isLetterOrDigit(cp) || "_:#.-/".indexOf(cp) >= 0;
        boolean quote = (cp == '"' || cp == '\'') && openedQuote(tab.doc.buffer(), (char) cp);
        boolean open = popup != null;
        if (!word && !quote) {
            popup = null;
            return;
        }
        if (open) {
            refreshPopup(popupExplicit || quote);
        } else if (ConfigEditorMod.autoComplete.get()) {
            refreshPopup(quote);
        }
    }

    /** The quote just typed starts a string (and is not the one closing it). */
    private static boolean openedQuote(TextBuffer b, char q) {
        String line = b.line(b.caret().line());
        int col = b.caret().col();
        if (col < 1 || line.charAt(col - 1) != q) {
            return false;
        }
        int count = 0;
        for (int i = 0; i < col - 1; i++) {
            if (line.charAt(i) == '\\') {
                i++;
            } else if (line.charAt(i) == q) {
                count++;
            }
        }
        return count % 2 == 0;
    }

    private void refreshPopup(boolean explicit) {
        Tab tab = activeTab();
        popup = null;
        if (tab == null || focus != Focus.EDITOR || tab.doc.buffer().hasSelection()) {
            return;
        }
        Document doc = tab.doc;
        TextBuffer b = doc.buffer();
        try {
            popup = Completer.complete(b.lines(), b.caret(), doc.language(), Schemas.forFile(doc.path()), GameIds.get(), explicit);
        } catch (RuntimeException e) {
            popup = null;
        }
        popupExplicit = explicit;
        popupTab = tab;
        popupRevision = b.revision();
        popupSel = 0;
        popupTop = 0;
    }

    private void acceptPopup(int index) {
        Completion c = popup;
        Tab tab = activeTab();
        popup = null;
        if (c == null || tab == null || index < 0 || index >= c.items().size()) {
            return;
        }
        Suggestion s = c.items().get(index);
        TextBuffer b = tab.doc.buffer();
        String line = b.line(c.line());
        int start = Math.min(c.start(), line.length());
        int end = Math.min(c.end(), line.length());
        Pos from = new Pos(c.line(), start);
        Pos replaceFrom = from;
        String lead = "";
        if (c.commaAt() != null) {
            lead = "," + b.textBetween(c.commaAt(), from);
            replaceFrom = c.commaAt();
        }
        b.replace(replaceFrom, new Pos(c.line(), end), lead + s.insert() + (c.commaAfter() ? "," : ""), TextBuffer.Kind.OTHER);
        int shift = c.commaAt() != null && c.commaAt().line() == c.line() ? 1 : 0;
        int col = start + shift + s.insert().length() - s.caretBack();
        Pos caret = new Pos(c.line(), col);
        if (s.select() > 0) {
            b.select(new Pos(c.line(), col - s.select()), caret);
        } else {
            b.setCaret(caret, false);
        }
        revealCaret();
        if (s.reopen()) {
            refreshPopup(true);
        }
    }

    private boolean overPopup(double mx, double my) {
        return popup != null && mx >= popX && mx < popX + popW && my >= popY && my < popY + popH;
    }

    private List<JsonScan.Member> membersOf(Document doc) {
        if (doc != membersDoc || doc.buffer().revision() != membersRevision) {
            try {
                members = JsonScan.members(doc.buffer().lines());
            } catch (RuntimeException e) {
                members = List.of();
            }
            membersDoc = doc;
            membersRevision = doc.buffer().revision();
        }
        return members;
    }

    /** The help for the setting whose name is under the mouse, in a mod's own config file. */
    private String settingTip(Document doc, int line, int col) {
        if (doc.language() != Language.JSON && doc.language() != Language.JSON5) {
            return null;
        }
        Schema schema = Schemas.forFile(doc.path());
        if (schema == null) {
            return null;
        }
        for (JsonScan.Member m : membersOf(doc)) {
            if (m.line() == line && !m.item() && col >= m.keyStart() && col < m.keyEnd() && m.path().size() <= 1) {
                my.celium.org.configeditor.core.complete.Field f = schema.find(m.path().isEmpty() ? "" : m.path().get(0), m.key());
                return f == null ? null : schema.name() + ": " + f.path() + "\n" + Completer.doc(f);
            }
        }
        return null;
    }

    private static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = (int) (((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = (int) ((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return r << 16 | g << 8 | bl;
    }

    private void drawPopup(GuiGraphicsExtractor gfx, Theme th, double mx, double my) {
        Tab tab = activeTab();
        if (popup == null) {
            return;
        }
        if (tab == null || tab != popupTab || tab.doc.buffer().revision() != popupRevision || focus != Focus.EDITOR
                || dialog != null || menu != Menu.NONE) {
            popup = null;
            return;
        }
        Completion c = popup;
        List<Suggestion> items = c.items();
        int n = items.size();
        popRows = Math.min(POP_ROWS, n);
        popupSel = Math.max(0, Math.min(popupSel, n - 1));
        if (popupSel < popupTop) {
            popupTop = popupSel;
        } else if (popupSel >= popupTop + popRows) {
            popupTop = popupSel - popRows + 1;
        }
        popupTop = Math.max(0, Math.min(popupTop, n - popRows));
        int w = 150;
        for (int i = 0; i < Math.min(n, 60); i++) {
            Suggestion s = items.get(i);
            w = Math.max(w, 17 + font.width(s.label()) + 14 + font.width(s.detail()) + 8);
        }
        w = Math.min(w, Math.max(150, Math.min(340, vw - edX - 8)));
        int footer = 11;
        int h = popRows * POP_ROW + 4 + footer;
        String text = tab.doc.buffer().line(Math.min(c.line(), tab.doc.buffer().lineCount() - 1));
        int lh = lh();
        int lineTop = textTop + c.line() * lh - (int) tab.scrollY;
        int x = textX - (int) tab.scrollX + metrics.x(text, Math.min(c.start(), text.length())) - 17;
        int y = lineTop + lh + 1;
        if (y + h > vh - STATUS && lineTop - h - 1 >= TOP) {
            y = lineTop - h - 1;
        }
        x = Math.max(edX + 2, Math.min(x, vw - w - 2));
        popX = x;
        popY = y;
        popW = w;
        popH = h;
        box(gfx, th, x, y, w, h);
        int hitColor = th.dark() ? mix(th.accent(), 0xFFFFFF, 0.35f) : th.accent();
        for (int r = 0; r < popRows; r++) {
            int i = popupTop + r;
            Suggestion s = items.get(i);
            int ry = y + 2 + r * POP_ROW;
            boolean hover = mx >= x && mx < x + w && my >= ry && my < ry + POP_ROW;
            if (i == popupSel) {
                gfx.fill(x + 1, ry, x + w - 1, ry + POP_ROW, argb(th.selection()));
            } else if (hover) {
                gfx.fill(x + 1, ry, x + w - 1, ry + POP_ROW, argb(th.hover()));
            }
            drawBadge(gfx, th, s, x + 4, ry + 1);
            int lx = x + 17;
            int room = w - 17 - 8 - (n > popRows ? 4 : 0);
            String label = s.label();
            if (font.width(label) > room) {
                label = font.plainSubstrByWidth(label, room - font.width("...")) + "...";
                gfx.text(font, label, lx, ry + 2, argb(th.foreground()), false);
            } else {
                boolean[] hit = new boolean[label.length()];
                for (int k : s.hits()) {
                    if (k >= 0 && k < hit.length) {
                        hit[k] = true;
                    }
                }
                int cx = lx;
                int a = 0;
                while (a < label.length()) {
                    int z = a;
                    while (z < label.length() && hit[z] == hit[a]) {
                        z++;
                    }
                    String part = label.substring(a, z);
                    gfx.text(font, part, cx, ry + 2, argb(hit[a] ? hitColor : th.foreground()), false);
                    cx += font.width(part);
                    a = z;
                }
            }
            String detail = s.detail();
            int dw = font.width(detail);
            int dx = x + w - 6 - dw - (n > popRows ? 4 : 0);
            if (!detail.isEmpty() && dx > lx + font.width(label) + 10) {
                gfx.text(font, detail, dx, ry + 2, argb(th.faint()), false);
            }
        }
        if (n > popRows) {
            int trackH = popRows * POP_ROW;
            int barH = Math.max(6, trackH * popRows / n);
            int barY = y + 2 + (trackH - barH) * popupTop / Math.max(1, n - popRows);
            gfx.fill(x + w - 4, barY, x + w - 2, barY + barH, argb(th.faint()));
        }
        gfx.fill(x + 1, y + h - footer - 1, x + w - 1, y + h - footer, argb(th.border()));
        String hint = "Enter or Tab to insert, Esc to close";
        if (font.width(hint) > w - 8) {
            hint = "Enter: insert, Esc: close";
        }
        gfx.text(font, hint, x + 4, y + h - footer + 1, argb(th.faint()), false);
        Suggestion sel = items.get(popupSel);
        if (!sel.doc().isEmpty()) {
            drawDoc(gfx, th, sel.doc(), x, y, w, h);
        }
    }

    private void drawBadge(GuiGraphicsExtractor gfx, Theme th, Suggestion s, int x, int y) {
        if (s.icon() instanceof Item item) {
            gfx.pose().pushMatrix();
            gfx.pose().translate(x - 1, y - 1);
            gfx.pose().scale(0.75f, 0.75f);
            gfx.item(new ItemStack(item), 0, 0);
            gfx.pose().popMatrix();
            return;
        }
        int color;
        String letter;
        switch (s.kind()) {
            case SETTING -> {
                color = th.color(TokenType.KEY);
                letter = "s";
            }
            case CATEGORY -> {
                color = th.color(TokenType.SECTION);
                letter = "g";
            }
            case VALUE -> {
                color = th.color(TokenType.KEYWORD);
                letter = "v";
            }
            case ID -> {
                color = th.color(TokenType.STRING);
                letter = "#";
            }
            case KEY -> {
                color = th.color(TokenType.KEY);
                letter = "k";
            }
            default -> {
                color = th.faint();
                letter = "w";
            }
        }
        gfx.fill(x, y, x + 10, y + 10, argb(color));
        gfx.centeredText(font, letter, x + 5, y + 1, argb(th.background()));
    }

    /** The help next to the popup: beside it if there is room, else below it. */
    private void drawDoc(GuiGraphicsExtractor gfx, Theme th, String doc, int x, int y, int w, int h) {
        int dw = 190;
        int dx = x + w + 2;
        int dy = y;
        if (dx + dw > vw - 2) {
            dx = x - dw - 2;
            if (dx < edX) {
                dx = x;
                dy = y + h + 2;
            }
        }
        List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
        List<Boolean> first = new ArrayList<>();
        boolean intro = true;
        for (String part : doc.split("\n", -1)) {
            if (part.isEmpty()) {
                intro = false;
                lines.add(net.minecraft.util.FormattedCharSequence.EMPTY);
                first.add(false);
                continue;
            }
            for (var l : font.split(Component.literal(part), dw - 8)) {
                lines.add(l);
                first.add(intro);
            }
        }
        int dh = lines.size() * 10 + 6;
        box(gfx, th, dx, dy, dw, dh);
        for (int i = 0; i < lines.size(); i++) {
            gfx.text(font, lines.get(i), dx + 4, dy + 4 + i * 10, argb(first.get(i) ? th.foreground() : th.panelText()), false);
        }
    }

    private void typeInEditor(String s) {
        Tab tab = activeTab();
        if (tab == null) {
            return;
        }
        TextBuffer b = tab.doc.buffer();
        lastClick = System.currentTimeMillis();
        char c = s.charAt(0);
        String line = b.line(b.caret().line());
        int col = b.caret().col();
        char next = col < line.length() ? line.charAt(col) : 0;
        char prev = col > 0 ? line.charAt(col - 1) : 0;
        if (s.length() == 1 && ConfigEditorMod.autoClose.get()) {
            if (my.celium.org.configeditor.core.Pairs.isCloser(c) && next == c && !b.hasSelection()) {
                // Typing the closing half that is already there just steps over it.
                b.moveRight(false, false);
                revealCaret();
                return;
            }
            char closer = my.celium.org.configeditor.core.Pairs.closer(c);
            if (closer != 0) {
                if (b.hasSelection() && b.selectionStart().line() == b.selectionEnd().line()) {
                    Pos from = b.selectionStart();
                    String inner = b.selectedText();
                    b.type(c + inner + closer);
                    b.select(new Pos(from.line(), from.col() + 1), new Pos(from.line(), from.col() + 1 + inner.length()));
                    return;
                }
                boolean quote = c == '"' || c == '\'';
                boolean roomAfter = next == 0 || Character.isWhitespace(next) || ",:;)]}".indexOf(next) >= 0;
                boolean wordBefore = Character.isLetterOrDigit(prev);
                Token token = col > 0 ? tab.doc.highlighting().tokenAt(b.caret().line(), col - 1) : null;
                boolean inString = token != null && (token.type() == TokenType.STRING || token.type() == TokenType.COMMENT)
                        && col < token.end();
                if (roomAfter && !(quote && (wordBefore || inString)) && !inString) {
                    b.type(c + "" + closer);
                    b.moveLeft(false, false);
                    revealCaret();
                    return;
                }
            }
        }
        b.type(s);
        revealCaret();
    }

    @Override
    public void removed() {
        preview = null;
        my.celium.org.configeditor.compat.TextInput.stop(this);
    }

    /** Lets {@code font} be used by helpers; it is a protected field. */
    Font font() {
        return font;
    }
}
