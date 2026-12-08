# Keyset

**A visual keybinding manager for Minecraft.** Bind keys and mouse buttons on a live keyboard and mouse diagram, keep separate control profiles, and find conflicts before they matter.

![Keyset](images/branding/keysetfon.png)

Client-side only. Fabric and NeoForge.

## Supported versions

| Minecraft | Java | Loaders | Latest release |
|-----------|------|---------|----------------|
| 26.4 | 25 | Fabric, NeoForge | 1.6.0 |
| 26.3 | 25 | Fabric, NeoForge | 1.6.0 |
| 26.2 | 25 | Fabric, NeoForge | 1.4.0 |
| 1.21.11 | 21 | Fabric, NeoForge | 1.4.0 |
| 1.21.1 | 21 | Fabric, NeoForge | 1.4.0 |
| 1.20.1 | 17 | Fabric, NeoForge (legacy Forge fork) | 1.2.1 |

Each Minecraft version has its own JAR. Download the one that matches your exact game version and loader. Ports are built from the same sources with small per-version patches; see [`ports/README.md`](ports/README.md).

## Download and install

Download the JAR for your version from [Releases](https://github.com/Meneleet-official/keyset/releases/latest). Install the matching Fabric Loader or NeoForge version, then place the JAR in the `mods` folder.

Keyset runs on the client. Server installation is not required.

## Usage

Open **Options -> Keyset**. In-game, open the editor with the key below Esc (usually called Grave). You can change this key in the controls settings.

On Fabric, you can also open Keyset with its configuration button in Mod Menu, when installed.

- Select an action, then press a key, key combination, or mouse button. Press **Esc** to unbind it. Changes are saved immediately.
- Use the visual keyboard and mouse diagrams to inspect bindings. Filter by category, mod, conflicts, or **Unbound** assignments. Find a mod or category in the searchable sidebar list; counts and the selected item are shown separately.
- Search with `#category` or `@mod`, using names or IDs. Quote names with spaces, for example `#"Builder Tools" @axiom`. Add ordinary words to find a specific action. `$key`, `(category)`, `{modifier}`, and `[key]` searches are also supported.
- Use **Sections** to hide any mod or category. Its header stays collapsed and dimmed in the full action list; **+** restores it. All keyboard and mouse buttons stay visible; inputs used only by hidden actions look neutral. Hidden actions stay bound and active; actual conflict checks still include them. The **×** in a category header unbinds the entire category after confirmation and can be undone.
- Open **Options** in the top bar to change panel position, keyboard/mouse size, action row height, colors, and opacity. Drag the divider to adjust panel widths. These settings are shared across your game instances.
- In **Options -> Colors**, click a color sample to open the color picker. The live keyboard and mouse preview shows your current assignments. Choose a full-size, TKL, 75%, or 60% diagram in **Layout**; physical bindings remain intact.
- Switch between **Keyboard** and **Mouse** in the color preview. Smaller windows provide a dedicated **Live preview** page; drag the horizontal bar to view the rest of a full keyboard without shrinking its labels.
- Open **Options -> Colors -> Themes** to apply a preset or save your current palette under a name. Export creates a portable JSON file in the shared `config/keyset/theme-transfer/` folder and copies its JSON to the clipboard. Import accepts clipboard theme JSON or files in that folder. Saved themes are kept in `themes.json` alongside the shared preferences.
- Create, select, rename, and delete profiles. Assign **Next Key Profile** or **Previous Key Profile** to cycle through them with shortcuts.
- Set a profile to **Auto** for a world or server. Keyset activates it the next time you join.
- The interface picks its own size from the window, so it stays readable and uncramped at any Minecraft GUI scale. Change it under **Options -> Interface size**, or choose **Game** to follow Minecraft's GUI scale. Key labels use the Minecraft language, and you can select a keyboard layout manually.
- Keyset can manage Litematica and MaLiLib hotkeys when those mods are installed.

The menu supports Minecraft's available languages. English and Russian have been reviewed; other translations may contain errors. Some new interface labels currently use English fallback in other locales; these keys are listed in the localization manifest.

## Resource-pack themes

Place a standard exported theme JSON at `assets/keyset/themes/your_theme.json` in a resource pack. Enable the pack in Minecraft, then select the theme marked **[Pack]** under **Options -> Colors -> Themes**. The selected theme follows resource reloads (F3+T); different resource paths provide separate themes, and the highest-priority pack wins for an identical path.

Pack themes are read-only; **Copy** saves an independent copy. Applying a saved theme or preset, or manually changing a color or opacity, stops following the pack. Disabling a pack retains its last applied palette. Device geometry and bindings remain user settings. See [`resourcepacks/Keyset-Theme-Example`](resourcepacks/Keyset-Theme-Example) for a complete example.

## Profiles and transfer

Profiles are stored separately from the mod JAR in `config/keyset/profiles.json` in the shared Minecraft directory. By default, game instances on the same computer use the same file. Set a custom shared directory with the `KEYSET_CONFIG_DIR` environment variable or the `-Dkeyset.configDir=...` JVM option.

To use independent profiles, open the profile menu and switch **Profiles: shared across instances** to **Profiles: this instance only**. The first switch creates a separate copy; later switches restore that instance's saved profiles. Reconnecting to shared profiles keeps both sets without merging them. Local profiles are stored in the instance's `config/keyset/profiles-local.json`; its choice is saved in `profile-storage.properties`. Appearance settings remain shared.

To share a profile, click the export icon in its row of the profile list. Keyset writes one file to `config/keyset/transfer/` and opens the folder: the profile's keys only. Interface settings (hidden categories and mods, theme, colors) go in a separate file: **Export interface** in the personalization window. To import either file, drop it on the profile list or the editor. A Minecraft `options.txt` dropped there is converted into a new profile. Themes work the same way: **Export** in the theme list writes a file, and a theme file dropped on the theme screen is added.

For a full backup, use **Options -> Layout -> Backup -> Save everything to zip**: one `keyset-backup.zip` with every profile, every saved theme and the interface settings. Dropping the zip on the profile list or the editor adds whatever is missing; nothing is deleted or replaced, and the active profile does not change.

The priority profile is chosen in **Options -> Layout -> Priority profile** (it cycles through your profiles). Its export is a priority file: when it is imported, or when it ships as `modpack.json`, it becomes the active profile at once. Everything stays changeable.

## For modpack authors

Put one file in the modpack: `config/keyset/modpack.json`. The easiest way to make it: set the keys in game, make the profile the priority one in the style settings and export it from the profile list, then rename the exported file to `modpack.json`. On the first launch Keyset adds the layout as a profile and makes it active. The player's own profiles are not touched, and the player can change everything afterwards. Nothing is locked.

```json
{
  "schemaVersion": 1,
  "packId": "my-pack",
  "presetVersion": 1,
  "priority": true,
  "profile": {
    "name": "My Pack",
    "bindings": {
      "key.jump": { "key": "key.keyboard.space" },
      "key.sprint": { "key": "key.keyboard.r", "ctrl": true }
    }
  }
}
```

The interface is a second, optional file, `config/keyset/modpack-interface.json` (make it with **Export interface** and rename it):

```json
{
  "keysetInterface": 1,
  "version": 1,
  "hiddenCategories": ["key.categories.misc"],
  "hiddenMods": ["jei"],
  "theme": "my-resource-pack-theme"
}
```

- `packId` names the pack, `presetVersion` is a whole number from 1. The preset is applied once per version: raise it in a new release to replace the pack profile (found by `packId`) Other profiles stay as they are.
- A binding is `key` (for example `key.keyboard.k`; `key.keyboard.unknown` unbinds) plus optional `ctrl`, `shift`, `alt`, `command` and `extraKeys`. Actions you leave out keep the player's current keys. The key ids are the ones in the profile files Keyset exports, so the easiest way to build the file is to set the keys in game, use Export in the profile menu and copy the `bindings` from the exported file.
- `priority` is optional and true when left out: the pack profile becomes active on the first launch. With `false` it is only added to the player's profiles.
- `modpack-interface.json` is optional and independent of `modpack.json`: hidden categories and mods, a resource-pack theme id, and `appearance` (the theme colors an export carries). It is applied once per its own `version` (kept in `modpack-interface-applied.properties`) and only hides more, never un-hides.
- The pack profile is marked "modpack" in the profile list. Clicking it while it is active restores the pack's keys.
- The applied version is kept in `config/keyset/modpack-applied.properties`. Delete that file to apply the preset again. A broken `modpack.json` is logged and skipped, and the file is never changed.
- The pack profile stays in this installation only: when the preset is first applied, Keyset switches the installation to "this instance only" profiles (the player's shared profiles are copied in, and the shared list is not changed). The player can switch back in the profile menu. The interface settings are saved with the shared preferences.

An example file is in `docs/modpack-example/modpack.json`.

## Build from source

Build one version from the repository root with the Gradle Wrapper:

```powershell
.\gradlew.bat -p ports/1.21.1 collectMods
```

Or build all ports and collect the JARs under `build/mods/<minecraft-version>/`:

```powershell
.\scripts\build-ports.ps1 -MinecraftVersions 1.21.1,1.20.1
```

On Linux or CI use `scripts/build-ports.sh [version ...]`. Both scripts finish with `scripts/verify-port-jars.py`, which checks JAR metadata and bytecode levels. Builds do not launch Minecraft; test the JAR in the matching game version.

## License and credits

Keyset is distributed under the **ISC License**. The original ISC copyright and permission notice is retained in `LICENSE`. Keyboard layout data is distributed under a separate Unicode license; see `LICENSE-KEYBOARD-DATA.txt`.
