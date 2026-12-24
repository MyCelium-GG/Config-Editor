# Changelog

All notable changes to Config Editor are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
Config Editor is versioned semantically (`MAJOR.MINOR.PATCH`).
It runs on Minecraft 26.4, 26.3, 26.2 and 26.1 (Fabric + Forge + NeoForge, Java 25) and requires
[Mycel](https://github.com/MyCelium-GG/MyCel-Lib) (`my.celium.org`).

## [1.0.0] - 2026-12-24

### Added
- First version: an in-game editor for every text config of the game, opened with F10 or the mod list's settings button.
- File list of the game folder (only text files and folders that hold some), with a search that finds files anywhere (Ctrl+P).
- Tabs, line numbers, current-line highlight, indent guides, matching brackets, marks on other uses of the selected word.
- Colors and a live syntax check for TOML, JSON, JSON5, YAML, .properties (and options.txt), INI, old Forge .cfg, HOCON and SNBT. Mistakes get a red wave under them, a mark next to the line number and on the scrollbar, and a plain-language message ("Text values need quotes: "Hello world"").
- Themes: IntelliJ Dark, IntelliJ Light, IntelliJ Darcula (classic), VS Code Dark+, VS Code Light+, One Dark, Monokai, Dracula, GitHub Dark, Solarized Light. Hovering a theme in the menu previews it.
- Editing like a code editor: undo/redo, word moves, Home to first character, auto indent, auto-closed brackets and quotes, Tab/Shift+Tab on selections, Ctrl+/ or Ctrl+# comments, Ctrl+D duplicates, Alt+Up/Down moves lines, Ctrl+C/X on the whole line, find and replace, go to line.
- Quick value changes: Ctrl+click flips true/false, Ctrl+scroll changes a number.
- Suggestions while typing (Ctrl+Space any time): in a Mycel mod's config, every setting of that mod with its description, default and allowed values (true/false, the list of choices, the number range); game names like minecraft:diamond (with item icons) where a value wants one; keys and values the file already uses, in every format. Accepting adds a missing comma before or after, so the JSON stays valid.
- A Mycel mod's config is also checked against the mod's settings, with the same rules the mod reads it by: a name that is not a setting ("did you mean ...?"), a value that is not allowed, a number out of range. Hovering a setting's name shows its description.
- Safe saving: asks before saving a file with errors or a file something else changed, writes atomically, keeps line breaks, encoding and BOM as they were, and keeps the last 10 versions of each file in configeditor/backups.
- Saving options.txt loads it into the game at once; saving a Mycel mod's config applies it at once.
- options.txt: a missing or broken version line counts as an error, since the game cannot read the file without it.
- Open files and their scroll positions stay when the editor is closed and opened again.
- Shortcuts follow the keyboard layout on 26.3 and newer, so Ctrl+Z is undo on QWERTZ and AZERTY keyboards too.
- Settings: monospace font (Unifont), show spaces and tabs, auto-close, backups, tab size, editor size.
