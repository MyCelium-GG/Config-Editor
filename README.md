# Config Editor

![Config Editor icon](icon.png)

Config Editor lets you open, change and save the config files of your mods and of Minecraft itself without leaving the game. Press F10 and a real code editor opens: the files of your game folder on the left, the file in tabs on the right, with line numbers, colors and a live check that points at mistakes before they break your config. It works for TOML, JSON, YAML, properties files and more, and you can pick the colors of IntelliJ IDEA, VS Code and other well-known editors.

## What it does

- **Browse every config.** The list on the left shows the config folder and every other folder of the game that holds text files, and nothing else. Type in the search box (or press Ctrl+P) to find a file anywhere, even in a world's serverconfig folder.
- **Edit like in a code editor.** Undo and redo, find and replace, go to line, auto indent, closing brackets and quotes added for you, Ctrl+/ (Ctrl+# on German keyboards) to comment a line, Alt+Up and Alt+Down to move lines, and the other shortcuts you know.
- **See mistakes as you type.** A missing comma in JSON, text without quotes in TOML, a tab in YAML: the editor puts a red wave under it, a mark next to the line number and on the scrollbar, and tells you in plain words what is wrong and how to fix it, like "Text values need quotes: "Hello world"".
- **Change values with one click.** Hold Ctrl and click on true or false to flip it, or hold Ctrl and scroll over a number to change it.
- **Pick your colors.** IntelliJ Darcula, IntelliJ Light, VS Code Dark+, VS Code Light+, One Dark, Monokai, Dracula, GitHub Dark and Solarized Light. Hover over a theme to see it before you pick it.

## Saving safely

The editor never leaves a half-written config behind. Before it saves a file that still has mistakes, it asks. If a mod or another program changed the file while you edited it, it asks too. Every save keeps the line breaks, encoding and layout of the file as they were, and the last 10 versions of each file go into the configeditor/backups folder of your game, so nothing is ever lost.

When you save options.txt, the game loads it right away. Configs of mods built on Mycel apply right away too. Many other mods read their config only when the game starts, so restart the game after changing those.

## Formats

TOML (Forge and NeoForge configs), JSON, JSON5, YAML, .properties and options.txt, INI, old Forge .cfg files, HOCON (.conf) and SNBT. Text files like .txt and .md open as plain text.

## Keyboard shortcuts

- Ctrl+S save, Ctrl+Shift+S save all, Ctrl+W close the tab
- Ctrl+P search files, Ctrl+F find, Ctrl+R replace, Ctrl+G go to line
- Ctrl+Z undo, Ctrl+Y redo, Ctrl+D duplicate, Ctrl+Shift+K delete the line
- F2 or F8 jumps to the next mistake

## Good to know

- **Client only.** Install it on your own game. It edits files on your computer, never on a server.
- **Loaders:** Fabric, NeoForge and Forge.
- **Minecraft:** 26.1, 26.2, 26.3 and 26.4.
- **Requires [Mycel](https://www.curseforge.com/minecraft/mc-mods/mycel).** Without Mycel the game still starts, the editor stays off, and a chat message tells you Mycel is missing, with a download link.
- The key is F10 by default; change it in Options, Controls, Key Binds, Miscellaneous. You can also open the editor with the settings button of Config Editor in the mod list.

## Building

```
./gradlew build              # Minecraft 26.3 (default line)
./gradlew build -Pmc=26.4    # another line, see mc/*.properties
```

The editing logic (`common/src/main/java/my/celium/org/configeditor/core`) is plain Java with unit tests: `./gradlew :common:test`.

MIT License.
