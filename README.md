![Config Editor GG](docs/img/page/title.png)

<p align="center">

</p>

<p align="center">
  <a href="https://wiki.mycelium-gg.org/configeditor/"><img src="docs/img/page/b-wiki.png" alt="Wiki" height="45"></a>
  <a href="https://www.curseforge.com/minecraft/mc-mods/mycel"><img src="docs/img/page/b-mycel.png" alt="Get Mycel" height="45"></a>
</p>

![What it does](docs/img/page/h-what-it-does.png)

Changing a mod's settings usually means closing the game, digging through the config folder and hoping you did not break the file. Config Editor GG puts a real code editor inside Minecraft. Press F10: your game's files on the left, the file in tabs on the right, with line numbers, colors and a live check that points at mistakes before they break anything.

![Suggestions for every setting](docs/img/page/h-suggestions-for-every-setting.png)

Start typing and a list suggests what fits, like in IntelliJ. In the config of a mod that uses Mycel, like all of ours, it knows every setting: what it does, its default and which values it takes, and picking one fills in its name and default. Values like minecraft:diamond come with item icons, and in every other file it suggests the keys and values the file already uses. Ctrl+Space opens the list any time.

![See mistakes as you type](docs/img/page/h-see-mistakes-as-you-type.png)

A missing comma in JSON, text without quotes in TOML, a tab in YAML: the editor puts a red wave under it, a mark next to the line number and on the scrollbar, and tells you in plain words what is wrong and how to fix it. In a Mycel mod's config it also warns about names that are not settings and values the mod would not take. It knows TOML, JSON, JSON5, YAML, .properties and options.txt, INI, old Forge .cfg files, HOCON and SNBT.

![Pick your colors](docs/img/page/h-pick-your-colors.png)

IntelliJ Dark, IntelliJ Light, IntelliJ Darcula (classic), VS Code Dark+, VS Code Light+, One Dark, Monokai, Dracula, GitHub Dark and Solarized Light. Hover over a theme to see it before you pick it.

![Quick changes](docs/img/page/h-quick-changes.png)

- Hold Ctrl and click on true or false to flip it
- Hold Ctrl and scroll over a number to change it
- Ctrl+P finds any file, Ctrl+F finds text, Ctrl+S saves

![Saving safely](docs/img/page/h-saving-safely.png)

Before it saves a file with mistakes, the editor asks. If something else changed the file meanwhile, it asks too. Line breaks and encoding stay as they were, and the last 10 versions of every file go into the configeditor/backups folder. Saving options.txt or a Mycel mod's config applies it right away.

![How to install](docs/img/page/h-how-to-install.png)

Put Config Editor GG and Mycel, the small library all our mods use, into your mods folder. On Fabric you also need Fabric API. It runs only in your own game, so it works on every server.

- **Minecraft**: 26.1 to 26.4
- **Loaders**: Fabric, Forge and NeoForge
- **Java**: 25
- **Languages**: English (the editor itself; the key name and the Mycel message come in 11 languages)

![Settings](docs/img/page/h-settings.png)

The settings are in `config/configeditor.json`. You can also change them in game: from the mod list, on Fabric with Mod Menu, or with `/mycel set configeditor`.

| Setting | Default | What it does |
| --- | --- | --- |
| `theme` | `intellij_dark` | The editor's colors: `intellij_dark`, `intellij_light`, `darcula`, `vscode_dark`, `vscode_light`, `one_dark`, `monokai`, `dracula`, `github_dark` or `solarized_light`. |
| `monospace` | `false` | Draw the text in the game's monospace font (Unifont), so columns line up like in a code editor. |
| `tab_size` | `4` | Spaces one Tab adds (1 to 8), when the file does not show its own indent. |
| `auto_close` | `true` | Typing an opening bracket or quote adds the closing one. |
| `auto_complete` | `true` | Show suggestions while typing. Ctrl + Space shows them any time, even when this is off. |
| `backups` | `true` | Keep the last 10 versions of every file you save, in the `configeditor/backups` folder of the game. |
| `show_whitespace` | `false` | Show spaces and tabs as faint dots and arrows. |
| `editor_scale` | `0` | Size of the editor: `0` picks one that fits a code editor (at most 3), `1` to `6` sets it like the GUI scale. |

Every detail is on the wiki.

<p align="center">
  <a href="https://wiki.mycelium-gg.org/configeditor/"><img src="docs/img/page/b-wiki.png" alt="Wiki" height="45"></a>
  <a href="https://www.curseforge.com/minecraft/mc-mods/mycel"><img src="docs/img/page/b-mycel.png" alt="Get Mycel" height="45"></a>
</p>

![More from MyCelium](docs/img/page/h-more-from-mycelium.png)

<p align="center">
  <a href="https://www.curseforge.com/minecraft/mc-mods/dark-mode"><img src="docs/img/page/b-dark-mode.png" alt="Dark Mode" height="45"></a>
  <a href="https://www.curseforge.com/minecraft/mc-mods/f3-keybinds"><img src="docs/img/page/b-f3-keybinds.png" alt="F3 Keybinds" height="45"></a>
  <a href="https://www.curseforge.com/minecraft/mc-mods/better-server-list"><img src="docs/img/page/b-better-server-list.png" alt="Better Server List" height="45"></a>
</p>
