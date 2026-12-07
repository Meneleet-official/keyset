package dev.keyset;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import dev.keyset.client.KeysetScreen;
import dev.keyset.client.ResourcePackThemes;
import dev.keyset.compat.ExternalHotkeys;
import dev.keyset.compat.ModOrigins;
import dev.keyset.editor.BindingIndex;
import dev.keyset.editor.KeyboardLayouts;
import dev.keyset.mixin.KeyMappingAccessor;
import dev.keyset.mixin.MinecraftServerAccessor;
import dev.keyset.profile.Binding;
import dev.keyset.profile.ClientPreferences;
import dev.keyset.profile.InterfacePreset;
import dev.keyset.profile.LibraryBackup;
import dev.keyset.profile.ModpackPreset;
import dev.keyset.profile.OptionsFile;
import dev.keyset.profile.ProfileBackups;
import dev.keyset.profile.ProfileCycle;
import dev.keyset.profile.ProfileTransfer;
import dev.keyset.profile.SharedSettingsWatcher;
import dev.keyset.profile.UiAppearance;
import dev.keyset.profile.Profile;
import dev.keyset.profile.ProfileStore;
import dev.keyset.profile.ProfilePaths;
import dev.keyset.profile.ProfileStorageMode;
import dev.keyset.profile.SharedSettingsConflictException;
import dev.keyset.profile.ThemeStore;
import dev.keyset.profile.SavedTheme;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Shared client implementation; no loader API or world/server state is required. */
public final class KeysetClient {
    private static final Logger LOG = LoggerFactory.getLogger("Keyset");
    private static final Map<String, Binding> chords = new HashMap<>();
    private static final SharedSettingsWatcher watcher = new SharedSettingsWatcher();
    private static ProfileStore store;
    private static ClientPreferences preferences;
    private static ProfileStorageMode profileStorageMode;
    private static Path settingsFile;
    private static Boolean sharedUsable;
    private static boolean loaded;
    private static String error = "";
    private static String modpackProfileId;
    private static Boolean hintsShown;
    private static String priorityProfileId;
    private static boolean priorityLoaded;
    private static KeyMapping open;
    private static BindingPlatform platform = new BindingPlatform() {};
    private static boolean assigning;
    private static UndoState undoState;
    private static UndoState redoState;
    private static String lastGameContext;
    private static KeyMapping nextProfile;
    private static KeyMapping previousProfile;
    private static KeyMapping.Category generalCategory;
    private static Map<String, Binding> liveBaseline = Map.of();
    private static boolean saving, refreshing;
    private static long revision;
    private static Map<String, Component> cachedActionNames = Map.of();
    private static long cachedActionRevision = Long.MIN_VALUE;
    private static String cachedActionLanguage = "";
    private static UndoState pendingUndo;
    private static boolean pendingUndoInvalidated;

    private KeysetClient() {}

    public static void setBindingPlatform(BindingPlatform value) { platform = value; }

    public static KeyMapping openMapping() {
        if (open == null) {
            open = new KeyMapping("keyset.open", InputConstants.KEY_GRAVE, generalCategory());
        }
        return open;
    }

    public static KeyMapping nextProfileMapping() {
        if (nextProfile == null) {
            nextProfile = new KeyMapping("keyset.next_profile", InputConstants.UNKNOWN.getValue(), generalCategory());
        }
        return nextProfile;
    }

    public static KeyMapping previousProfileMapping() {
        if (previousProfile == null) {
            previousProfile = new KeyMapping("keyset.previous_profile", InputConstants.UNKNOWN.getValue(), generalCategory());
        }
        return previousProfile;
    }

    private static KeyMapping.Category generalCategory() {
        if (generalCategory == null) {
            generalCategory = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("keyset", "general"));
        }
        return generalCategory;
    }

    public static List<KeyMapping> mappings() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options == null) return List.of();
        List<KeyMapping> mappings = new ArrayList<>(Arrays.asList(mc.options.keyMappings));
        mappings.addAll(ExternalHotkeys.mappings());
        return mappings.stream().sorted(Comparator
                .comparing((KeyMapping k) -> categoryLabel(k.getCategory()).getString())
                .thenComparing(k -> name(k).getString())).toList();
    }

    public static Component name(KeyMapping mapping) {
        var external = ExternalHotkeys.get(mapping);
        return external == null ? readableName(mapping.getName()) : external.name();
    }

    /**
     * The translated action name, or, for a mod that ships no translation, the id made readable
     * ("gui.xaero_display_all_sets" becomes "Xaero display all sets") instead of the raw key.
     */
    static Component readableName(String id) {
        if (net.minecraft.locale.Language.getInstance().has(id)) return Component.translatable(id);
        return Component.literal(dev.keyset.editor.ActionNames.humanize(id));
    }


    public static Component categoryLabel(KeyMapping.Category category) { return ExternalHotkeys.categoryLabel(category); }
    public static boolean multiKeyCapture(KeyMapping mapping) { return ExternalHotkeys.get(mapping) != null; }
    public static ModOrigins.Owner owner(KeyMapping mapping) {
        var external = ExternalHotkeys.get(mapping);
        return external == null ? ModOrigins.owner(mapping) : new ModOrigins.Owner(external.modId(), external.modName());
    }

    public static void ensureLoaded() {
        if (loaded || Minecraft.getInstance().options == null) return;
        ExternalHotkeys.initialize();
        loaded = true;
        profileStorageMode = new ProfileStorageMode(ProfilePaths.instanceStorageModeFile(
                Minecraft.getInstance().gameDirectory.toPath()));
        try { profileStorageMode.load(); }
        catch (IOException modeFailure) {
            LOG.warn("Cannot load this installation's Keyset profile storage mode; using shared profiles", modeFailure);
        }
        Path file = profileFile();
        Path legacyLocalFile = localProfileFile();
        store = new ProfileStore(file);
        Path preferencesFile = sharedSettingsDirectory().resolve("preferences.properties");
        preferences = new ClientPreferences(preferencesFile);
        try { preferences.load(); }
        catch (IOException | IllegalArgumentException preferenceFailure) {
            LOG.warn("Cannot load shared Keyset preferences", preferenceFailure);
            preferences = new ClientPreferences(preferencesFile);
            try {
                if (Files.isRegularFile(preferencesFile)) {
                    Files.copy(preferencesFile, preferencesFile.resolveSibling(
                            "preferences.broken-" + System.currentTimeMillis() + ".properties"));
                }
            } catch (IOException backupFailure) {
                preferenceFailure.addSuppressed(backupFailure);
            }
        }
        Map<String, Binding> initial = snapshot();
        try {
            store.load(initial, profilesShared() ? legacyLocalFile : null);
            migrateLegacyProfiles(file, profilesShared() ? legacyLocalFile : file);
            apply(store.active());
        } catch (IOException | RuntimeException ex) {
            LOG.error("Cannot load key profiles", ex);
            restoreLive(initial, ex);
            // Preserve the exact unreadable file; never overwrite it with defaults.
            try {
                if (Files.exists(file)) {
                    Path backup = file.resolveSibling("profiles.broken-" + System.currentTimeMillis() + ".json");
                    Files.copy(file, backup);
                }
            } catch (IOException recoveryFailure) {
                ex.addSuppressed(recoveryFailure);
            }
            // A valid file may have changed concurrently or a native provider may have failed.
            // Keep the original intact in all cases instead of treating every I/O error as corruption.
            Path recoveryFile = file.resolveSibling("profiles-recovery.json");
            store = new ProfileStore(recoveryFile);
            settingsFile = recoveryFile;
            try { store.load(snapshot()); apply(store.active()); }
            catch (IOException | RuntimeException fatal) {
                LOG.error("Profile recovery unavailable", fatal);
                restoreLive(initial, fatal);
                store.initializeTransient(initial);
            }
            error = "keyset.error.storage";
        }
        liveBaseline = snapshot();
        if (error.isEmpty()) applyModpackPreset();
        liveBaseline = snapshot();
        revision++;
        watchSharedFiles();
    }

    private static Path modpackDirectory() {
        return ProfilePaths.instanceDirectory(Minecraft.getInstance().gameDirectory.toPath());
    }

    /**
     * Applies the layout and interface settings a modpack ships in {@code config/keyset/modpack.json}, once per
     * {@code presetVersion}. A broken file is logged and skipped; nothing of the player's is deleted.
     */
    private static void applyModpackPreset() {
        applyModpackInterface();
        Path directory = modpackDirectory();
        Path file = directory.resolve(ModpackPreset.FILE_NAME);
        if (!Files.isRegularFile(file)) return;
        try {
            ModpackPreset preset = ModpackPreset.read(file);
            modpackProfileId = preset.profileId();
            Path appliedFile = directory.resolve(ModpackPreset.APPLIED_FILE_NAME);
            if (ModpackPreset.appliedVersion(appliedFile, preset.packId()) >= preset.presetVersion()) return;
            installModpackPreset(preset);
            ModpackPreset.markApplied(appliedFile, preset.packId(), preset.presetVersion());
            LOG.info("Applied modpack preset {} version {}", preset.packId(), preset.presetVersion());
        } catch (IOException | RuntimeException failure) {
            LOG.warn("Cannot apply the modpack preset {}", file, failure);
        }
    }

    /** Applies {@code modpack-interface.json} (hidden categories and mods, theme) once per its {@code version}. */
    private static void applyModpackInterface() {
        Path directory = modpackDirectory();
        Path file = directory.resolve(InterfacePreset.FILE_NAME);
        if (!Files.isRegularFile(file)) return;
        try {
            InterfacePreset preset = InterfacePreset.read(file);
            Path appliedFile = directory.resolve(InterfacePreset.APPLIED_FILE_NAME);
            if (ModpackPreset.appliedVersion(appliedFile, "interface") >= preset.version()) return;
            applyInterface(preset);
            preferences.save();
            ModpackPreset.markApplied(appliedFile, "interface", preset.version());
            LOG.info("Applied modpack interface version {}", preset.version());
        } catch (IOException | RuntimeException failure) {
            LOG.warn("Cannot apply the modpack interface {}", file, failure);
        }
    }

    private static void installModpackPreset(ModpackPreset preset) throws IOException {
        // The pack's profile belongs to this installation only: keep profiles in the instance folder, not the shared one.
        if (profilesShared()) setProfilesShared(false);
        store.installPackProfile(preset.profileId(), preset.profileName(), preset.bindings(), preset.priority());
        apply(store.active());
        store.save();
    }

    /** Applies an interface file. Returns whether anything changed. */
    private static boolean applyInterface(InterfacePreset preset) {
        boolean changed = false;
        for (String id : preset.hiddenCategories()) {
            if (preferences.isCategoryHidden(id)) continue;
            preferences.setCategoryHidden(id, true);
            changed = true;
        }
        for (String id : preset.hiddenMods()) {
            if (preferences.isModHidden(id)) continue;
            preferences.setModHidden(id, true);
            changed = true;
        }
        if (preset.appearance() != null) {
            UiAppearance next = preset.appearance().applyTo(preferences.appearance());
            if (!ResourcePackThemes.samePalette(preferences.appearance(), next)) {
                preferences.setAppearance(next);
                preferences.setResourceTheme(null);
                changed = true;
            }
        }
        if (preset.resourceTheme() != null && !preset.resourceTheme().equals(preferences.resourceTheme())) {
            try {
                preferences.setResourceTheme(preset.resourceTheme());
                changed = true;
            } catch (RuntimeException unknownTheme) {
                LOG.warn("Ignoring the theme {}", preset.resourceTheme(), unknownTheme);
            }
        }
        return changed;
    }

    /** Id of the profile the modpack ships, or null when this installation has no modpack preset. */
    public static String modpackProfileId() { ensureLoaded(); return modpackProfileId; }

    /** Puts the modpack's own layout back, without touching the player's other profiles. */
    public static void resetToModpackProfile() throws IOException {
        ensureLoaded();
        Path file = modpackDirectory().resolve(ModpackPreset.FILE_NAME);
        ModpackPreset preset = ModpackPreset.read(file);
        save();
        store.installPackProfile(preset.profileId(), preset.profileName(), preset.bindings());
        apply(store.active());
        persistProfiles();
        liveBaseline = snapshot();
        revision++;
    }

    /** Shared files live in the shared folder and, for per-instance profiles, in the instance folder. */
    private static void watchSharedFiles() {
        watcher.watch(List.of(sharedSettingsDirectory(), profileFile().getParent()));
    }

    public static ProfileStore profiles() { ensureLoaded(); return store; }

    /** Whether profiles are shared between Minecraft installations. */
    public static boolean profilesShared() {
        ensureLoaded();
        return sharedFolderUsable() && (profileStorageMode == null || profileStorageMode.isShared());
    }

    /**
     * Whether the folder shared between installations can be written. A sandboxed launcher (Modrinth's) may block the
     * real %APPDATA%; then Keyset keeps everything in this installation's own config folder instead of failing.
     */
    private static boolean sharedFolderUsable() {
        if (sharedUsable == null) {
            Path shared = ProfilePaths.sharedDirectory(System.getenv(), sharedProperties());
            sharedUsable = ProfilePaths.isUsableDirectory(shared);
            if (!sharedUsable) {
                LOG.warn("Shared Keyset folder {} is not writable{}; using this installation's own config folder", shared,
                        ProfilePaths.insideModrinthSandbox(System.getenv()) ? " (inside the Modrinth sandbox)" : "");
            }
        }
        return sharedUsable;
    }

    /** Switches profile storage for this installation without copying edits back on reattach. */
    public static void setProfilesShared(boolean shared) throws IOException {
        ensureLoaded();
        if (profilesShared() == shared) return;

        // Persist the active profile's latest live bindings before switching files.
        save();
        Path destination = shared ? sharedProfileFile() : instanceProfileFile();
        ProfileStore nextStore = new ProfileStore(destination);
        if (shared) {
            // No legacy import here: switching modes must not merge or overwrite either profile set.
            if (!Files.isRegularFile(destination)) {
                throw new IOException("The shared Keyset profiles file is missing: " + destination);
            }
            nextStore.load(Map.of());
        } else {
            if (!Files.exists(destination)) store.copyTo(destination);
            nextStore.load(snapshot());
        }

        Map<String, Binding> previousLive = snapshot();
        boolean wasSaving = saving;
        saving = true;
        try {
            apply(nextStore.active());
            ExternalHotkeys.saveDirty();
            Minecraft.getInstance().options.save();
            Map<String, Binding> switchedLive = snapshot();
            profileStorageMode.setShared(shared);
            store = nextStore;
            settingsFile = destination;
            watchSharedFiles();
            invalidateUndo();
            pendingUndo = null;
            pendingUndoInvalidated = false;
            lastGameContext = null;
            liveBaseline = switchedLive;
            revision++;
            error = "";
        } catch (IOException | RuntimeException failure) {
            restoreLive(previousLive, failure);
            liveBaseline = snapshot();
            try { Minecraft.getInstance().options.save(); }
            catch (RuntimeException restoreFailure) { failure.addSuppressed(restoreFailure); }
            if (failure instanceof IOException io) throw io;
            throw new IOException("Cannot switch Keyset profile storage", failure);
        } finally {
            saving = wasSaving;
        }
    }

    private static String profileRouteScope() {
        return profilesShared() ? null : profileStorageMode.file().getParent().toString();
    }

    private static void migrateLegacyProfiles(Path file, Path localFile) {
        ProfileStore.State checkpoint = store.checkpoint();
        ClientPreferences.State preferenceCheckpoint = preferences.checkpoint();
        boolean preferencesWritten = false;
        pendingUndo = new UndoState(checkpoint, snapshot(), preferenceCheckpoint);
        pendingUndoInvalidated = false;
        try {
            // Repair only persisted profiles, so route targets exist before either file is rewritten.
            Map<String, String> replacements = store.removeRedundantImportedCopies();
            boolean changed = !file.equals(localFile) && Files.isRegularFile(localFile)
                    && store.importLegacyFile(localFile);
            if (changed || !checkpoint.legacyDuplicateRepairComplete()) {
                createBackup("migration");
                if (!replacements.isEmpty()) {
                    preferences.remapProfileRoutes(replacements, profileRouteScope());
                    // Retained profile IDs exist in both the old and repaired store if saving is interrupted.
                    persistPreferences();
                    preferencesWritten = true;
                }
                store.save();
            }
        } catch (IOException | RuntimeException migrationFailure) {
            store.restore(checkpoint);
            preferences.restore(pendingUndo == null ? preferenceCheckpoint : pendingUndo.preferences());
            if (preferencesWritten) {
                try { persistPreferences(); }
                catch (IOException rollbackFailure) { migrationFailure.addSuppressed(rollbackFailure); }
            }
            LOG.warn("Cannot migrate or repair legacy key profiles", migrationFailure);
        } finally {
            pendingUndo = null;
            pendingUndoInvalidated = false;
        }
    }
    public static String error() { return error; }
    public static long revision() { return revision; }
    public static double sidebarRatio() { ensureLoaded(); return preferences.sidebarRatio(); }

    public static UiAppearance appearance() { ensureLoaded(); return preferences.appearance(); }

    public static ThemeStore themeStore() {
        ensureLoaded();
        return new ThemeStore(sharedSettingsDirectory().resolve("themes.json"));
    }

    public static Path themeTransferDirectory() {
        ensureLoaded();
        return sharedSettingsDirectory().resolve("theme-transfer");
    }

    public static void setAppearance(UiAppearance appearance) throws IOException {
        editDisplayPreferences(() -> {
            if (!ResourcePackThemes.samePalette(preferences.appearance(), appearance)) preferences.setResourceTheme(null);
            preferences.setAppearance(appearance);
        });
    }

    public static String resourceThemeId() { ensureLoaded(); return preferences.resourceTheme(); }

    public static void applyResourceTheme(String resourceId, SavedTheme theme) throws IOException {
        editDisplayPreferences(() -> {
            preferences.setAppearance(theme.applyTo(preferences.appearance()));
            preferences.setResourceTheme(resourceId);
        });
    }

    public static void applySavedTheme(SavedTheme theme) throws IOException {
        editDisplayPreferences(() -> {
            preferences.setAppearance(theme.applyTo(preferences.appearance()));
            preferences.setResourceTheme(null);
        });
    }

    public static void resetAppearance() throws IOException {
        editDisplayPreferences(() -> {
            preferences.setAppearance(UiAppearance.defaults());
            preferences.setResourceTheme(null);
            preferences.setSidebarRatio(0.52);
        });
    }

    public static boolean isCategoryHidden(String categoryId) { ensureLoaded(); return preferences.isCategoryHidden(categoryId); }
    public static boolean isModHidden(String modId) { ensureLoaded(); return preferences.isModHidden(modId); }
    public static void setModHidden(String modId, boolean hidden) throws IOException {
        editDisplayPreferences(() -> preferences.setModHidden(modId, hidden));
    }

    /** Display preferences never apply a profile or mutate live hotkeys. */
    private static void editDisplayPreferences(Runnable edit) throws IOException {
        ensureLoaded();
        pendingUndo = null;
        pendingUndoInvalidated = false;
        ClientPreferences.State before = preferences.checkpoint();
        try {
            edit.run();
            persistPreferences();
            revision++;
        } catch (IOException | RuntimeException failure) {
            preferences.restore(before);
            throw failure;
        }
    }

    public static void setSidebarRatio(double ratio) throws IOException {
        ensureLoaded();
        pendingUndo = null;
        pendingUndoInvalidated = false;
        ClientPreferences.State before = preferences.checkpoint();
        try {
            preferences.setSidebarRatio(ratio);
            persistPreferences();
            revision++;
        } catch (IOException | RuntimeException failure) {
            preferences.restore(before);
            throw failure;
        }
    }

    public static Component operationError(Exception exception) {
        if (exception instanceof SharedSettingsConflictException) return Component.translatable("keyset.error.shared_conflict");
        return Component.translatable("keyset.error", Objects.toString(exception.getMessage(), ""));
    }

    public static Component actionName(String actionId) {
        String language = Minecraft.getInstance().getLanguageManager().getSelected();
        if (cachedActionRevision != revision || !Objects.equals(cachedActionLanguage, language)) {
            Map<String, Component> names = new HashMap<>();
            for (KeyMapping mapping : mappings()) names.put(mapping.getName(), name(mapping));
            cachedActionNames = Map.copyOf(names);
            cachedActionRevision = revision;
            cachedActionLanguage = language;
        }
        return cachedActionNames.getOrDefault(actionId, readableName(actionId));
    }

    public static Component displayBinding(Binding value) {
        if (value == null || value.keys().isEmpty()) return Component.translatable("keyset.compare_unbound");
        KeyboardLayouts.Layout layout = KeyboardLayouts.forLanguage(Minecraft.getInstance().getLanguageManager().getSelected());
        String prefix = modifierPrefix(value);
        Component result = Component.literal(prefix);
        for (String key : value.keys()) {
            if (!key.equals(value.key())) result = result.copy().append(" + ");
            String physical = key.startsWith("key.keyboard.") ? key.substring("key.keyboard.".length()) : "";
            String override = dev.keyset.editor.KeyboardKeyNames.translationKey(key, appearance().keyboardPresentation().platform());
            if (override != null) {
                result = result.copy().append(Component.translatable(override));
                continue;
            }
            String fallback = InputConstants.getKey(key).getDisplayName().getString();
            result = result.copy().append(layout.label(physical, fallback));
        }
        return result;
    }

    private static Map<String, Binding> liveChanges(Map<String, Binding> current) {
        Map<String, Binding> changed = new LinkedHashMap<>();
        current.forEach((id, value) -> {
            if (!Objects.equals(value, liveBaseline.get(id))) changed.put(id, value);
        });
        return changed;
    }

    public static boolean refreshFromSharedSettings() throws IOException {
        ensureLoaded();
        if (saving || refreshing || !liveChanges(snapshot()).isEmpty()) return false;
        refreshing = true;
        Map<String, Binding> previousLive = snapshot();
        var profileCheckpoint = store.reloadCheckpoint();
        var preferenceCheckpoint = preferences.reloadCheckpoint();
        CurrentContext context = currentContext();
        String routeScope = profileRouteScope();
        String previousRoute = context == null ? null : preferences.profileFor(context.id(), routeScope);
        try {
            boolean profilesChanged = store.reloadIfChanged();
            boolean preferencesChanged = preferences.reloadIfChanged();
            if (profilesChanged) {
                apply(store.active());
                ExternalHotkeys.saveDirty();
                Minecraft.getInstance().options.save();
            }
            if (profilesChanged || preferencesChanged) {
                liveBaseline = snapshot();
                invalidateUndo();
                revision++;
                error = "";
                if (context != null && !Objects.equals(previousRoute, preferences.profileFor(context.id(), routeScope))) lastGameContext = null;
            }
            return profilesChanged || preferencesChanged;
        } catch (IOException | RuntimeException failure) {
            store.restoreReloadCheckpoint(profileCheckpoint);
            preferences.restoreReloadCheckpoint(preferenceCheckpoint);
            restoreLive(previousLive, failure);
            throw failure;
        } finally {
            refreshing = false;
        }
    }
    public static boolean canUndo() { return undoState != null; }
    public static boolean canRedo() { return redoState != null; }

    private static void invalidateUndo() {
        undoState = null;
        redoState = null;
    }
    public static CurrentContext currentContext() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        if (mc.hasSingleplayerServer() && mc.getSingleplayerServer() != null) {
            try {
                String levelId = ((MinecraftServerAccessor) mc.getSingleplayerServer()).keyset$getStorageSource().getLevelId();
                if (levelId != null && !levelId.isBlank()) return new CurrentContext("single:" + levelId, levelId);
            } catch (RuntimeException exception) {
                LOG.debug("Cannot read the current single-player world id", exception);
            }
        }
        var server = mc.getCurrentServer();
        if (server == null || server.ip == null || server.ip.isBlank()) return null;
        String address = server.ip.trim().toLowerCase(Locale.ROOT);
        return new CurrentContext("server:" + address, server.name == null || server.name.isBlank() ? address : server.name);
    }

    public static String routedProfile(String context) {
        ensureLoaded();
        return preferences == null ? null : preferences.profileFor(context, profileRouteScope());
    }

    public static RouteResult toggleAutoProfile(String profileId) throws IOException {
        try {
            ensureLoaded();
            CurrentContext context = currentContext();
            if (context == null) throw new IOException("Join a world or server to set an automatic profile");
            Profile target = store.profiles().stream().filter(profile -> profile.id().equals(profileId)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Unknown profile"));
            UndoState before = captureUndo();
            boolean enabled = preferences.toggleRoute(context.id(), profileId, profileRouteScope());
            try {
                persistPreferences();
                boolean switched = enabled && !store.active().id().equals(profileId);
                if (switched) switchProfileInternal(profileId);
                rememberUndo(before);
                return new RouteResult(enabled, switched, target.name(), context.label());
            } catch (IOException | RuntimeException failure) {
                rollbackOperation(before, failure);
                throw failure;
            }
        } finally {
            clearPendingOperation();
        }
    }

    public static Binding binding(KeyMapping mapping) {
        var external = ExternalHotkeys.get(mapping);
        if (external != null) return external.read();
        Binding chord = chords.get(mapping.getName());
        return chord != null ? chord : platform.read(mapping);
    }

    public static Binding chord(KeyMapping mapping) { return chords.get(mapping.getName()); }
    private static Binding defaults(KeyMapping mapping) {
        var external = ExternalHotkeys.get(mapping);
        return external == null ? platform.defaults(mapping) : external.defaults();
    }
    public static boolean isDefault(KeyMapping mapping) { return binding(mapping).equals(defaults(mapping)); }
    /** Same check against an already read assignment, so callers holding a snapshot skip the live read. */
    public static boolean isDefault(KeyMapping mapping, Binding current) { return current.equals(defaults(mapping)); }

    public static Component bindingLabel(Binding binding) {
        return displayBinding(binding);
    }

    public static String modifierPrefix(Binding binding) {
        boolean mac = appearance().keyboardPresentation().platform().resolved() == dev.keyset.profile.KeyboardPlatform.MAC;
        return (binding.ctrl() ? "Ctrl + " : "") + (binding.shift() ? "Shift + " : "")
            + (binding.alt() ? (mac ? "Option + " : "Alt + ") : "") + (binding.command() ? "Cmd + " : "");
    }

    public static boolean conflicts(KeyMapping mapping) {
        Binding value = binding(mapping);
        if (value.key().equals(InputConstants.UNKNOWN.getName())) return false;
        return mappings().stream().anyMatch(other -> other != mapping && same(mapping, other));
    }

    public static List<KeyMapping> conflictsFor(KeyMapping mapping, Binding value) {
        if (value == null || value.keys().isEmpty()) return List.of();
        return mappings().stream().filter(other -> other != mapping && bindingContextsConflict(mapping, other)
                && BindingIndex.sameInputs(value, binding(other))).toList();
    }

    public static void copyProfileBindings(String sourceProfileId, Set<String> actionIds) throws IOException {
        copyProfileBindings(sourceProfileId, actionIds, revision);
    }

    public static void copyProfileBindings(String sourceProfileId, Set<String> actionIds, long expectedRevision) throws IOException {
        transaction(tx -> {
            if (revision != expectedRevision) throw new SharedSettingsConflictException("Profiles changed while reviewing differences");
            Profile source = store.profiles().stream().filter(profile -> profile.id().equals(sourceProfileId)).findFirst()
                    .orElseThrow(() -> new IOException("Source profile is no longer available"));
            if (source.id().equals(store.active().id())) throw new IOException("Choose another source profile");
            Map<String, Binding> selected = new LinkedHashMap<>();
            for (String id : actionIds) {
                Binding value = source.bindings().get(id);
                if (value != null) selected.put(id, value);
            }
            if (selected.isEmpty()) return;
            tx.commit(() -> {
                createBackup("copy-bindings");
                store.updateActive(selected);
                apply(store.active());
                save();
            });
        });
    }

    public static boolean same(KeyMapping first, KeyMapping second) {
        return BindingIndex.sameInputs(binding(first), binding(second)) && bindingContextsConflict(first, second);
    }

    public static boolean bindingContextsConflict(KeyMapping first, KeyMapping second) {
        if (ExternalHotkeys.get(first) != null || ExternalHotkeys.get(second) != null) return true;
        return platform.conflicts(first, second);
    }

    private static Map<String, Binding> snapshot() {
        Map<String, Binding> result = new LinkedHashMap<>();
        for (KeyMapping mapping : mappings()) result.put(mapping.getName(), binding(mapping));
        return result;
    }

    private static boolean modified(Binding binding) { return binding.ctrl() || binding.shift() || binding.alt() || binding.command(); }

    private static void assign(KeyMapping mapping, Binding binding) throws IOException {
        if (ExternalHotkeys.get(mapping) != null) {
            ExternalHotkeys.assign(mapping, binding);
            return;
        }
        if (!binding.extraKeys().isEmpty()) throw new IOException("Multiple primary keys require a native hotkey provider");
        InputConstants.Key key = InputConstants.getKey(binding.key());
        assigning = true;
        try {
            if (modified(binding) && !key.equals(InputConstants.UNKNOWN)) {
                chords.put(mapping.getName(), binding);
                platform.assign(mapping, InputConstants.UNKNOWN);
            } else {
                chords.remove(mapping.getName());
                platform.assign(mapping, key);
            }
        } finally {
            assigning = false;
        }
        mapping.setDown(false);
        ((KeyMappingAccessor) mapping).keyset$setClickCount(0);
    }

    private static void apply(Profile profile) throws IOException {
        // Validate every key before touching live mappings.
        try { profile.bindings().values().forEach(b -> b.keys().forEach(InputConstants::getKey)); }
        catch (RuntimeException invalidKey) { throw new IOException("Invalid key in profile", invalidKey); }
        KeyMapping.releaseAll();
        for (KeyMapping mapping : mappings()) {
            // A newly installed integration has no entry in older profiles. Preserve its own config.
            Binding value = profile.bindings().getOrDefault(mapping.getName(), binding(mapping));
            assign(mapping, value);
        }
        KeyMapping.resetMapping();
    }

    public static void save() throws IOException {
        ensureLoaded();
        if (saving || refreshing) return;
        boolean ownOperation = pendingUndo == null;
        UndoState ownCheckpoint = ownOperation
                ? new UndoState(store.checkpoint(), Map.copyOf(liveBaseline), preferences.checkpoint()) : null;
        if (ownOperation) {
            pendingUndo = ownCheckpoint;
            pendingUndoInvalidated = false;
        }
        saving = true;
        var before = store.checkpoint();
        try {
            Map<String, Binding> currentBindings = snapshot();
            Map<String, Binding> changes = liveChanges(currentBindings);
            currentBindings.forEach((id, value) -> {
                if (!store.active().bindings().containsKey(id)) changes.put(id, value);
            });
            store.updateActive(changes);
            if (ownOperation && !changes.isEmpty()) { invalidateUndo(); }
            ExternalHotkeys.saveDirty();
            persistProfiles();
            if (!before.equals(store.checkpoint())) revision++;
        } catch (IOException | RuntimeException failure) {
            if (ownOperation) rollbackOperation(ownCheckpoint, failure);
            throw failure;
        } finally {
            saving = false;
            if (ownOperation) { pendingUndo = null; pendingUndoInvalidated = false; }
        }
    }

    private static void persistProfiles() throws IOException {
        ProfileStore.State attempted = store.checkpoint();
        store.save();
        if (!attempted.equals(store.checkpoint())) { invalidateUndo(); }
        if (pendingUndo != null) {
            try {
                ProfileStore.State rebased = store.rebaseCheckpoint(pendingUndo.profiles(), attempted);
                Profile active = rebased.profiles().stream().filter(p -> p.id().equals(rebased.activeProfileId())).findFirst().orElseThrow();
                Map<String, Binding> previousLive = new LinkedHashMap<>(pendingUndo.liveBindings());
                previousLive.replaceAll((id, value) -> active.bindings().getOrDefault(id, value));
                pendingUndo = new UndoState(rebased, Map.copyOf(previousLive), pendingUndo.preferences());
            } catch (IOException conflict) {
                pendingUndo = null;
                pendingUndoInvalidated = true;
            }
        }
        Map<String, Binding> current = snapshot();
        if (current.entrySet().stream().anyMatch(entry -> store.active().bindings().containsKey(entry.getKey())
                && !Objects.equals(entry.getValue(), store.active().bindings().get(entry.getKey())))) {
            apply(store.active());
            ExternalHotkeys.saveDirty();
        }
        liveBaseline = snapshot();
        boolean wasSaving = saving;
        saving = true;
        try { Minecraft.getInstance().options.save(); }
        finally { saving = wasSaving; }
        error = "";
    }

    private static void persistPreferences() throws IOException {
        ClientPreferences.State attempted = preferences.checkpoint();
        CurrentContext context = currentContext();
        String routeScope = profileRouteScope();
        String previousRoute = context == null ? null : preferences.profileFor(context.id(), routeScope);
        preferences.save();
        if (!attempted.equals(preferences.checkpoint())) { invalidateUndo(); }
        if (context != null && !Objects.equals(previousRoute, preferences.profileFor(context.id(), routeScope))) lastGameContext = null;
        if (pendingUndo != null) {
            try {
                pendingUndo = new UndoState(pendingUndo.profiles(), pendingUndo.liveBindings(),
                        preferences.rebaseCheckpoint(pendingUndo.preferences(), attempted));
            } catch (IOException conflict) {
                pendingUndo = null;
                pendingUndoInvalidated = true;
            }
        }
        error = "";
    }

    private static void rememberUndo(UndoState fallback) {
        undoState = pendingUndoInvalidated ? null : pendingUndo == null ? fallback : pendingUndo;
        redoState = null;
        pendingUndo = null;
        pendingUndoInvalidated = false;
    }

    private static void clearPendingOperation() {
        pendingUndo = null;
        pendingUndoInvalidated = false;
    }

    private static void rollbackOperation(UndoState fallback, Exception failure) {
        UndoState rollback = pendingUndoInvalidated ? null : pendingUndo == null ? fallback : pendingUndo;
        pendingUndo = null;
        pendingUndoInvalidated = false;
        invalidateUndo();
        if (rollback != null) {
            store.restore(rollback.profiles());
            preferences.restore(rollback.preferences());
            restoreLive(rollback.liveBindings(), failure);
            liveBaseline = snapshot();
            try { persistPreferences(); }
            catch (IOException | RuntimeException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
            try { persistProfiles(); }
            catch (IOException | RuntimeException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
        }
        try { refreshFromSharedSettings(); }
        catch (IOException | RuntimeException refreshFailure) { failure.addSuppressed(refreshFailure); }
        revision++;
    }

    /** Folder for portable profile files that can be copied to another game installation. */
    public static Path transferDirectory() {
        return profileFile().getParent().resolve("transfer");
    }

    private static Path profileFile() {
        if (settingsFile != null) return settingsFile;
        try {
            settingsFile = profilesShared() ? sharedProfileFile() : instanceProfileFile();
        } catch (RuntimeException exception) {
            LOG.warn("Cannot resolve shared Keyset settings; using the current Minecraft folder", exception);
            settingsFile = instanceProfileFile();
        }
        return settingsFile;
    }

    private static Map<String, String> sharedProperties() {
        return Map.of(
                "keyset.configDir", System.getProperty("keyset.configDir", ""),
                "user.home", System.getProperty("user.home", "."),
                "os.name", System.getProperty("os.name", ""));
    }

    private static Path sharedSettingsDirectory() {
        if (!sharedFolderUsable()) return modpackDirectory();
        return ProfilePaths.sharedDirectory(System.getenv(), sharedProperties());
    }

    private static Path sharedProfileFile() { return sharedSettingsDirectory().resolve("profiles.json"); }

    private static Path instanceProfileFile() {
        return ProfilePaths.instanceProfilesFile(Minecraft.getInstance().gameDirectory.toPath());
    }

    private static Path localProfileFile() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config/keyset/profiles.json")
                .toAbsolutePath().normalize();
    }

    /**
     * Writes one profile's keys into a Keyset file in the transfer folder and returns its path. A profile marked
     * as priority is exported as priority. Interface settings are not part of it, see {@link #exportInterface()}.
     */
    public static Path exportProfile(String id) throws IOException {
        ensureLoaded();
        save();
        Profile profile = store.profiles().stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown profile"));
        ModpackPreset preset = new ModpackPreset(id, exportVersion(), profile.name(), profile.bindings(),
                id.equals(priorityProfileId()));
        String safe = profile.name().replaceAll("[^\\p{L}\\p{N}._-]+", "_");
        Path destination = transferDirectory().resolve("keyset-" + (safe.isBlank() ? "profile" : safe) + ".json");
        preset.write(destination);
        return destination;
    }

    /**
     * Writes this installation's interface settings (hidden categories and mods, theme, colors) into their own file in
     * the transfer folder and returns its path.
     */
    public static Path exportInterface() throws IOException {
        ensureLoaded();
        Path destination = transferDirectory().resolve("keyset-interface.json");
        currentInterface().write(destination);
        return destination;
    }

    private static InterfacePreset currentInterface() {
        UiAppearance appearance = preferences.appearance();
        boolean customColors = !ResourcePackThemes.samePalette(appearance, UiAppearance.defaults());
        return new InterfacePreset(exportVersion(),
                List.copyOf(preferences.hiddenCategories()), List.copyOf(preferences.hiddenMods()),
                preferences.resourceTheme(), customColors ? SavedTheme.capture("Interface", appearance) : null);
    }

    /**
     * Writes every profile, every saved theme and the interface settings into one zip in the transfer folder and
     * returns its path. Dropping the zip on Keyset adds whatever is missing.
     */
    public static Path exportBackup() throws IOException {
        ensureLoaded();
        save();
        List<ModpackPreset> profiles = new ArrayList<>();
        for (Profile profile : store.profiles()) {
            profiles.add(new ModpackPreset(profile.id(), exportVersion(), profile.name(), profile.bindings(), false));
        }
        Path destination = transferDirectory().resolve("keyset-backup.zip");
        LibraryBackup.write(destination, profiles, themeStore().themes(), currentInterface());
        return destination;
    }

    /** Minutes since 2026-01-01, so a newer export of a pack always has the higher preset version. */
    private static int exportVersion() {
        return (int) Math.max(1, (System.currentTimeMillis() - 1_767_225_600_000L) / 60_000L);
    }

    /** The profile this installation marks as priority, or null. Exported files carry the mark. */
    public static String priorityProfileId() {
        ensureLoaded();
        if (!priorityLoaded) {
            priorityLoaded = true;
            try { priorityProfileId = Files.readString(modpackDirectory().resolve("priority-profile.txt")).strip(); }
            catch (IOException absent) { priorityProfileId = null; }
            if (priorityProfileId != null && priorityProfileId.isEmpty()) priorityProfileId = null;
        }
        return priorityProfileId;
    }

    /**
     * Whether the short how-to lines (what to press, what is saved) are shown. Off by default; the choice is kept in
     * {@code config/keyset/hints.txt} of this installation.
     */
    public static boolean hintsShown() {
        if (hintsShown == null) {
            try { hintsShown = Files.exists(modpackDirectory().resolve("hints.txt")); }
            catch (RuntimeException unavailable) { return false; }
        }
        return hintsShown;
    }

    public static void setHintsShown(boolean shown) throws IOException {
        Path file = modpackDirectory().resolve("hints.txt");
        if (shown) {
            Files.createDirectories(file.getParent());
            Files.writeString(file, "on" + System.lineSeparator());
        } else {
            Files.deleteIfExists(file);
        }
        hintsShown = shown;
    }

    /** Makes the profile the priority one, or with null clears the mark. */
    public static void setPriorityProfile(String id) throws IOException {
        ensureLoaded();
        if (id != null && !id.equals(priorityProfileId())) togglePriority(id);
        else if (id == null && priorityProfileId() != null) togglePriority(priorityProfileId());
    }

    /** Marks the profile as priority, or clears the mark when it already has it. Returns the new state. */
    public static boolean togglePriority(String id) throws IOException {
        ensureLoaded();
        boolean on = !id.equals(priorityProfileId());
        Path file = modpackDirectory().resolve("priority-profile.txt");
        if (on) {
            Files.createDirectories(file.getParent());
            Files.writeString(file, id + "\n");
        } else {
            Files.deleteIfExists(file);
        }
        priorityProfileId = on ? id : null;
        return on;
    }

    /**
     * Imports what was dropped on Keyset: Keyset key files, interface files, older profile
     * exports and Minecraft options.txt files. Other kinds are ignored. Returns how many imports changed something.
     */
    public static int importFiles(List<Path> files) throws IOException {
        ensureLoaded();
        List<Path> importable = files.stream().filter(ProfileTransfer::isImportable).toList();
        if (importable.isEmpty()) return 0;
        List<ModpackPreset> presets = new ArrayList<>();
        List<InterfacePreset> interfaces = new ArrayList<>();
        List<Path> others = new ArrayList<>();
        int restoredThemes = 0;
        Path unpacked = null;
        for (Path path : List.copyOf(importable)) {
            if (LibraryBackup.isBackup(path)) {
                if (unpacked == null) unpacked = Files.createTempDirectory("keyset-backup");
                LibraryBackup.Contents contents = LibraryBackup.extract(path, unpacked.resolve(Integer.toString(importable.indexOf(path))));
                for (Path file : contents.profiles()) presets.add(ModpackPreset.read(file, false));
                for (Path file : contents.themes()) {
                    int before = themeStore().themes().size();
                    themeStore().importFile(file);
                    if (themeStore().themes().size() > before) restoredThemes++;
                }
                if (contents.interfaceFile() != null) interfaces.add(InterfacePreset.read(contents.interfaceFile()));
                continue;
            }
            if (OptionsFile.isOptionsFile(path)) { others.add(path); continue; }
            JsonElement parsed;
            try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { parsed = JsonParser.parseReader(reader); }
            catch (RuntimeException unreadable) { throw new IOException("Not a Keyset file: " + path, unreadable); }
            if (ModpackPreset.isPreset(parsed)) presets.add(ModpackPreset.read(path, false));
            else if (InterfacePreset.isInterface(parsed)) interfaces.add(InterfacePreset.read(path));
            else others.add(path);
        }
        int[] imported = {0};
        if (!presets.isEmpty() || !others.isEmpty()) transaction(tx -> {
            createBackup("import");
            tx.commitIfChanged(() -> {
                imported[0] = others.isEmpty() ? 0 : store.importFiles(others, KeysetClient::optionsProfileName);
                for (ModpackPreset preset : presets) {
                    boolean added = preset.priority()
                            ? store.installPackProfile(preset.profileId(), preset.profileName(), preset.bindings(), true) != null
                            : store.addImported(preset.profileName(), preset.bindings());
                    if (added) {
                        imported[0]++;
                        if (preset.priority()) apply(store.active());
                    }
                }
                if (imported[0] == 0) return false;
                persistProfiles();
                revision++;
                return true;
            });
        });
        for (InterfacePreset preset : interfaces) {
            boolean[] changed = {false};
            editDisplayPreferences(() -> changed[0] = applyInterface(preset));
            if (changed[0] && imported[0] == 0) imported[0] = 1;
        }
        if (unpacked != null) deleteQuietly(unpacked);
        return imported[0] + restoredThemes;
    }

    private static void deleteQuietly(Path directory) {
        try (var walk = Files.walk(directory)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        } catch (IOException | RuntimeException ignored) {
            // A leftover temporary folder is harmless.
        }
    }

    /** "Options" plus the folder the file sits in, which is usually the instance or modpack name. */
    private static String optionsProfileName(Path file) {
        Path folder = file.toAbsolutePath().getParent();
        String name = folder == null || folder.getFileName() == null ? "" : folder.getFileName().toString();
        if (name.isBlank() || name.equals(".minecraft") || name.equals("minecraft")) return "Options";
        String label = "Options: " + name;
        return label.length() > 48 ? label.substring(0, 48).stripTrailing() : label;
    }

    public static void bind(KeyMapping mapping, Binding value) throws IOException {
        ensureLoaded();
        transaction(tx -> {
            tx.commit(() -> {
                assign(mapping, value);
                KeyMapping.resetMapping();
                save();
            });
        });
    }

    private static void restoreLive(Map<String, Binding> previous, Exception failure) {
        for (KeyMapping mapping : mappings()) {
            Binding binding = previous.get(mapping.getName());
            if (binding != null) {
                try { assign(mapping, binding); }
                catch (IOException | RuntimeException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
            }
        }
        try { KeyMapping.resetMapping(); }
        catch (RuntimeException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
        try { ExternalHotkeys.saveDirty(); }
        catch (IOException | RuntimeException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
    }

    public static void reset(KeyMapping mapping) throws IOException {
        bind(mapping, defaults(mapping));
    }

    public static void resetAll() throws IOException {
        ensureLoaded();
        transaction(tx -> {
            createBackup("reset-all");
            tx.commit(() -> {
                for (KeyMapping mapping : mappings()) assign(mapping, defaults(mapping));
                KeyMapping.resetMapping();
                save();
            });
        });
    }

    /** Clears the entire category as one saved operation, including actions outside the current filter. */
    public static void unbindCategory(String categoryId, long expectedRevision) throws IOException {
        ensureLoaded();
        transaction(tx -> {
            if (revision != expectedRevision) throw new SharedSettingsConflictException("Bindings changed while confirming category removal");
            var targets = mappings().stream().filter(mapping -> mapping.getCategory().id().toString().equals(categoryId)).toList();
            if (targets.isEmpty()) return;
            tx.commit(() -> {
                createBackup("unbind-category");
                for (KeyMapping mapping : targets) assign(mapping, new Binding(InputConstants.UNKNOWN.getName(), false, false, false));
                KeyMapping.resetMapping();
                save();
            });
        });
    }

    public static void setSectionHidden(KeyMapping.Category category, boolean hidden) throws IOException {
        editDisplayPreferences(() -> {
            preferences.setCategoryHidden(category.id().toString(), hidden);
            if (!hidden) for (KeyMapping mapping : mappings()) {
                if (mapping.getCategory().equals(category)) preferences.setModHidden(owner(mapping).id(), false);
            }
        });
    }

    public static void createProfile(String name) throws IOException {
        transaction(tx -> tx.commit(() -> {
            store.create(name, store.active().bindings());
            persistProfiles();
            revision++;
        }));
    }

    public static void switchProfile(String id) throws IOException {
        transaction(tx -> tx.commit(() -> switchProfileInternal(id)));
    }

    private static void switchProfileInternal(String id) throws IOException {
        save();
        var checkpoint = store.checkpoint();
        Profile previous = store.active();
        Profile next = store.profiles().stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown profile"));
        try {
            apply(next);
            store.select(id);
            ExternalHotkeys.saveDirty();
            persistProfiles();
            Minecraft.getInstance().options.save();
            liveBaseline = snapshot();
            revision++;
        } catch (IOException ex) {
            throw ex;
        }
    }

    public static void renameProfile(String id, String name) throws IOException {
        ensureLoaded();
        transaction(tx -> tx.commit(() -> {
            store.rename(id, name);
            persistProfiles();
            revision++;
        }));
    }

    public static void deleteProfile(String id) throws IOException {
        transaction(tx -> {
            createBackup("delete");
            tx.commit(() -> {
                try {
                    store.delete(id);
                    String routeScope = profileRouteScope();
                    if (routeScope == null) preferences.removeProfileRoutes(id);
                    else preferences.removeProfileRoutes(id, routeScope);
                    apply(store.active());
                    persistPreferences();
                    ExternalHotkeys.saveDirty();
                    persistProfiles();
                    Minecraft.getInstance().options.save();
                    liveBaseline = snapshot();
                    revision++;
                } catch (RuntimeException failure) {
                    throw new IOException("Cannot delete profile", failure);
                }
            });
        });
    }

    public static void undo() throws IOException { travel(false); }

    public static void redo() throws IOException { travel(true); }

    /** Restores the undo target, or the redo target when {@code forward}; the state left behind becomes the other one. */
    private static void travel(boolean forward) throws IOException {
        try {
            ensureLoaded();
            refreshFromSharedSettings();
            UndoState target = forward ? redoState : undoState;
            if (target == null) return;
            createBackup(forward ? "redo" : "undo");
            ProfileStore.State priorStore = store.checkpoint();
            ClientPreferences.State priorPreferences = preferences.checkpoint();
            Map<String, Binding> priorBindings = snapshot();
            UndoState before = new UndoState(priorStore, priorBindings, priorPreferences);
            pendingUndo = before;
            pendingUndoInvalidated = false;
            try {
                store.restore(target.profiles());
                preferences.restore(target.preferences().withDisplayFrom(priorPreferences));
                restoreLiveOrThrow(target.liveBindings());
                ExternalHotkeys.saveDirty();
                persistPreferences();
                persistProfiles();
                Minecraft.getInstance().options.save();
                UndoState left = pendingUndoInvalidated ? null : pendingUndo == null ? before : pendingUndo;
                invalidateUndo();
                if (forward) undoState = left;
                else redoState = left;
                pendingUndo = null;
                pendingUndoInvalidated = false;
                liveBaseline = snapshot();
                revision++;
            } catch (IOException | RuntimeException failure) {
                IOException exception = failure instanceof IOException io ? io : new IOException("Cannot " + (forward ? "redo" : "undo") + " change", failure);
                rollbackOperation(before, exception);
                if (failure instanceof RuntimeException runtime) throw runtime;
                throw exception;
            }
        } finally {
            clearPendingOperation();
        }
    }

    @FunctionalInterface private interface Step { void run() throws IOException; }
    @FunctionalInterface private interface Change { boolean run() throws IOException; }
    @FunctionalInterface private interface Body { void run(Transaction tx) throws IOException; }

    /**
     * One undoable edit. The checkpoint is taken before {@code body} starts. Checks that must fail
     * without touching anything run in {@code body}; the mutation itself goes through {@link Transaction#commit}.
     */
    private static void transaction(Body body) throws IOException {
        try { body.run(new Transaction(captureUndo())); }
        finally { clearPendingOperation(); }
    }

    private static final class Transaction {
        private final UndoState before;

        private Transaction(UndoState before) { this.before = before; }

        /** Runs the mutation; on success it becomes the undo target, on any failure everything is rolled back. */
        void commit(Step change) throws IOException {
            commitIfChanged(() -> { change.run(); return true; });
        }

        /** Like {@link #commit}, but keeps the previous undo target when the change reports no effect. */
        void commitIfChanged(Change change) throws IOException {
            try {
                if (change.run()) rememberUndo(before);
            } catch (IOException | RuntimeException failure) {
                rollbackOperation(before, failure);
                throw failure;
            }
        }
    }

    private static UndoState captureUndo() throws IOException {
        pendingUndo = null;
        pendingUndoInvalidated = false;
        refreshFromSharedSettings();
        save();
        pendingUndo = new UndoState(store.checkpoint(), snapshot(), preferences.checkpoint());
        return pendingUndo;
    }

    private static void restoreLiveOrThrow(Map<String, Binding> bindings) throws IOException {
        KeyMapping.releaseAll();
        for (KeyMapping mapping : mappings()) {
            Binding value = bindings.get(mapping.getName());
            if (value != null) assign(mapping, value);
        }
        KeyMapping.resetMapping();
    }

    private static void createBackup(String reason) throws IOException {
        ProfileBackups.create(profileFile(), reason);
    }

    public static void tick() {
        ensureLoaded();
        if (!loaded) return;
        dev.keyset.client.KeysetSelfTest.tick();
        long now = System.nanoTime();
        if (watcher.due(now) && !(Minecraft.getInstance().gui.screen() instanceof KeysetScreen screen && screen.isCapturingBindings())) {
            watcher.acknowledge(now);
            try { refreshFromSharedSettings(); }
            catch (IOException | RuntimeException failure) {
                error = failure instanceof SharedSettingsConflictException ? "keyset.error.shared_conflict" : "keyset.error.shared_sync";
                LOG.debug("Cannot synchronize shared key profiles", failure);
            }
        }
        // Releasing a modifier before the primary key must not leave a chord held.
        ResourcePackThemes.tick();
        for (var entry : chords.entrySet()) {
            KeyMapping mapping = KeyMapping.get(entry.getKey());
            if (mapping == null) continue;
            Binding chord = entry.getValue();
            if (chord != null && (Minecraft.getInstance().gui.screen() != null || !modifiersMatch(chord) || !platform.active(mapping))) {
                mapping.setDown(false);
            }
        }
        while (openMapping().consumeClick()) {
            if (Minecraft.getInstance().gui.screen() == null) Minecraft.getInstance().setScreenAndShow(new KeysetScreen(null));
        }
        while (nextProfileMapping().consumeClick()) {
            if (Minecraft.getInstance().gui.screen() == null) cycleProfile(false);
        }
        while (previousProfileMapping().consumeClick()) {
            if (Minecraft.getInstance().gui.screen() == null) cycleProfile(true);
        }
        updateContextRoute();
    }

    private static void cycleProfile(boolean previous) {
        Profile next = ProfileCycle.neighbor(store.profiles(), store.active().id(), previous);
        if (next == null) return;
        try {
            switchProfile(next.id());
            if (Minecraft.getInstance().player != null) {
                Minecraft.getInstance().player.sendOverlayMessage(
                        Component.translatable("keyset.profile_switched", next.name()));
            }
        } catch (IOException | RuntimeException exception) {
            LOG.warn("Cannot switch to the next profile", exception);
        }
    }

    private static void updateContextRoute() {
        CurrentContext context = currentContext();
        String contextId = context == null ? null : context.id();
        if (Objects.equals(lastGameContext, contextId)) return;
        lastGameContext = contextId;
        if (context == null || preferences == null) return;
        String profileId = preferences.profileFor(context.id(), profileRouteScope());
        if (profileId == null || store.active().id().equals(profileId)) return;
        Profile profile = store.profiles().stream().filter(value -> value.id().equals(profileId)).findFirst().orElse(null);
        if (profile == null) return;
        try {
            switchProfile(profileId);
            if (Minecraft.getInstance().player != null) {
                Minecraft.getInstance().player.sendOverlayMessage(
                        Component.translatable("keyset.profile_auto_applied", profile.name()));
            }
        } catch (IOException | RuntimeException exception) {
            LOG.warn("Cannot apply the automatic profile for {}", context.label(), exception);
        }
    }

    private static boolean modifiersMatch(Binding b) {
        return modifiersMatch(b, currentModifiers());
    }

    private static int currentModifiers() {
        boolean ctrl = InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL);
        boolean shift = InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
        boolean alt = InputConstants.isKeyDown(InputConstants.KEY_LALT) || InputConstants.isKeyDown(InputConstants.KEY_RALT);
        boolean command = InputConstants.isKeyDown(InputConstants.KEY_LGUI) || InputConstants.isKeyDown(InputConstants.KEY_RGUI);
        return (ctrl ? InputConstants.MOD_CONTROL : 0) | (shift ? InputConstants.MOD_SHIFT : 0)
                | (alt ? InputConstants.MOD_ALT : 0) | (command ? InputConstants.MOD_SUPER : 0);
    }

    private static boolean modifiersMatch(Binding b, int modifiers) {
        return b.ctrl() == ((modifiers & InputConstants.MOD_CONTROL) != 0)
                && b.shift() == ((modifiers & InputConstants.MOD_SHIFT) != 0)
                && b.alt() == ((modifiers & InputConstants.MOD_ALT) != 0)
                && b.command() == ((modifiers & InputConstants.MOD_SUPER) != 0);
    }

    /** Instance matching is also used by inventory, hotbar and other GUI shortcuts. */
    public static Boolean matches(KeyMapping mapping, InputConstants.Key key, int modifiers) {
        if (!loaded) return null;
        Binding chord = chords.get(mapping.getName());
        if (chord != null) return chord.key().equals(key.getName()) && modifiersMatch(chord, modifiers) && platform.active(mapping);
        if (mapping.saveString().equals(key.getName()) && chords.entrySet().stream()
                .anyMatch(e -> e.getValue().key().equals(key.getName()) && modifiersMatch(e.getValue(), modifiers)
                        && KeyMapping.get(e.getKey()) != null && platform.active(KeyMapping.get(e.getKey())))) return false;
        return null;
    }

    public static Boolean matches(KeyMapping mapping, InputConstants.Key key) {
        return matches(mapping, key, currentModifiers());
    }

    /** Return true only when an active chord consumes this primary input. */
    public static boolean route(InputConstants.Key key, boolean down, boolean click) {
        if (!loaded || chords.isEmpty()) return false;
        List<KeyMapping> matches = new ArrayList<>();
        for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
            Binding chord = chords.get(mapping.getName());
            if (chord == null || !chord.key().equals(key.getName())) continue;
            if (!down && !click) mapping.setDown(false);
            if (modifiersMatch(chord) && platform.active(mapping)) matches.add(mapping);
        }
        // Always allow vanilla to release a plain binding, including when the
        // modifier was pressed after its primary key was already held.
        if (!down && !click) return false;
        if (matches.isEmpty() || Minecraft.getInstance().gui.screen() != null) return false;
        for (KeyMapping mapping : matches) {
            if (click) {
                var access = (KeyMappingAccessor) mapping;
                access.keyset$setClickCount(access.keyset$getClickCount() + 1);
            } else mapping.setDown(down);
        }
        // Suppress the plain primary binding when a modified binding is active.
        if (down && !click) for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
            if (!chords.containsKey(mapping.getName()) && mapping.saveString().equals(key.getName())) mapping.setDown(false);
        }
        return true;
    }

    public static void externalKeyChanged(KeyMapping mapping) {
        if (!assigning) chords.remove(mapping.getName());
    }

    public static void optionsSaved() {
        if (!loaded || assigning || saving || refreshing || store == null) return;
        try {
            Map<String, Binding> current = snapshot();
            if (store.active().bindings().entrySet().containsAll(current.entrySet())) return;
            save();
        } catch (IOException | RuntimeException failure) {
            error = failure instanceof SharedSettingsConflictException ? "keyset.error.shared_conflict" : "keyset.error.storage";
            revision++;
            LOG.error("Cannot save key profiles", failure);
        }
    }

    public record CurrentContext(String id, String label) {}
    public record RouteResult(boolean enabled, boolean switched, String profileName, String contextLabel) {}
    private record UndoState(ProfileStore.State profiles, Map<String, Binding> liveBindings,
                             ClientPreferences.State preferences) {}
}
