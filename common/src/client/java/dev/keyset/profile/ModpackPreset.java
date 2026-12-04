package dev.keyset.profile;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

/**
 * One portable Keyset file: a key layout and nothing else (interface settings travel in their own file, see
 * {@link InterfacePreset}). It is what Export writes and what dropping a file on Keyset reads. A modpack ships the
 * same file as {@code config/keyset/modpack.json}.
 * The preset is applied once per {@code presetVersion}; the player stays free to change everything afterwards.
 * {@code priority} presets are made the active profile at once, others are only added to the player's profiles.
 */
public record ModpackPreset(
        String packId,
        int presetVersion,
        String profileName,
        Map<String, Binding> bindings,
        boolean priority) {
    public static final String FILE_NAME = "modpack.json";
    public static final String APPLIED_FILE_NAME = "modpack-applied.properties";
    private static final int SCHEMA_VERSION = 1;
    private static final int MAX_NAME_LENGTH = 48;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public ModpackPreset {
        bindings = Map.copyOf(bindings);
    }

    /** A stable id, so a newer preset version replaces the pack profile instead of adding another one. */
    public String profileId() {
        return UUID.nameUUIDFromBytes(("keyset-modpack:" + packId).getBytes(StandardCharsets.UTF_8)).toString();
    }

    /** Whether the parsed JSON is a Keyset file (as opposed to an older profile-store export). */
    public static boolean isPreset(JsonElement parsed) {
        return parsed != null && parsed.isJsonObject() && parsed.getAsJsonObject().has("profile")
                && parsed.getAsJsonObject().has("schemaVersion");
    }

    /** Reads a modpack.json: a file that does not say otherwise is a priority preset. */
    public static ModpackPreset read(Path file) throws IOException {
        return read(file, true);
    }

    /** Reads a preset. An unreadable or unsupported file is reported as an IOException and left untouched. */
    public static ModpackPreset read(Path file, boolean priorityDefault) throws IOException {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (parsed == null || !parsed.isJsonObject()) throw new IllegalArgumentException("The root value must be an object");
            JsonObject root = parsed.getAsJsonObject();
            int schema = integer(root, "schemaVersion");
            if (schema != SCHEMA_VERSION) throw new IllegalArgumentException("Unsupported modpack schema version: " + schema);
            JsonObject profile = object(root, "profile");
            String name = string(profile, "name").strip();
            String packId = root.has("packId") ? string(root, "packId").strip() : name.toLowerCase(java.util.Locale.ROOT);
            if (packId.isEmpty() || packId.length() > 64) throw new IllegalArgumentException("packId must be 1-64 characters");
            int version = root.has("presetVersion") ? integer(root, "presetVersion") : 1;
            if (version < 1) throw new IllegalArgumentException("presetVersion must be at least 1");
            if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
                throw new IllegalArgumentException("Profile name must be 1-" + MAX_NAME_LENGTH + " characters");
            }
            Map<String, Binding> bindings = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> entry : object(profile, "bindings").entrySet()) {
                if (!entry.getValue().isJsonObject()) throw new IllegalArgumentException("Each binding must be an object");
                JsonObject value = entry.getValue().getAsJsonObject();
                bindings.put(entry.getKey(), new Binding(string(value, "key"), flag(value, "ctrl"), flag(value, "shift"),
                        flag(value, "alt"), flag(value, "command"), list(value, "extraKeys")));
            }

            boolean priority = root.has("priority") ? flag(root, "priority") : priorityDefault;
            return new ModpackPreset(packId, version, name, bindings, priority);
        } catch (JsonParseException | IllegalStateException | IllegalArgumentException invalid) {
            throw new IOException("Invalid modpack preset: " + file, invalid);
        }
    }

    /** Writes this preset as a Keyset file, replacing an earlier file at the same path. */
    public void write(Path file) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Files.writeString(file, toJson(), StandardCharsets.UTF_8);
    }

    /** This preset as the text of a Keyset file. */
    public String toJson() throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", SCHEMA_VERSION);
        root.addProperty("packId", packId);
        root.addProperty("presetVersion", presetVersion);
        root.addProperty("priority", priority);
        JsonObject profile = new JsonObject();
        profile.addProperty("name", profileName);
        JsonObject bound = new JsonObject();
        for (Map.Entry<String, Binding> entry : new java.util.TreeMap<>(bindings).entrySet()) {
            Binding binding = entry.getValue();
            JsonObject value = new JsonObject();
            value.addProperty("key", binding.key());
            if (binding.ctrl()) value.addProperty("ctrl", true);
            if (binding.shift()) value.addProperty("shift", true);
            if (binding.alt()) value.addProperty("alt", true);
            if (binding.command()) value.addProperty("command", true);
            if (!binding.extraKeys().isEmpty()) {
                JsonArray extra = new JsonArray();
                binding.extraKeys().forEach(extra::add);
                value.add("extraKeys", extra);
            }
            bound.add(entry.getKey(), value);
        }
        profile.add("bindings", bound);
        root.add("profile", profile);
        return GSON.toJson(root) + System.lineSeparator();
    }

    /** The preset version already applied for this pack, or 0 if none (also for a missing or unreadable record). */
    public static int appliedVersion(Path appliedFile, String packId) {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(appliedFile, StandardCharsets.UTF_8)) {
            properties.load(reader);
            if (!packId.equals(properties.getProperty("packId"))) return 0;
            return Math.max(0, Integer.parseInt(properties.getProperty("presetVersion", "0").strip()));
        } catch (IOException | RuntimeException absent) {
            return 0;
        }
    }

    public static void markApplied(Path appliedFile, String packId, int version) throws IOException {
        Properties properties = new Properties();
        properties.setProperty("packId", packId);
        properties.setProperty("presetVersion", Integer.toString(version));
        Files.createDirectories(appliedFile.toAbsolutePath().getParent());
        try (var writer = Files.newBufferedWriter(appliedFile, StandardCharsets.UTF_8)) {
            properties.store(writer, "Written by Keyset. Delete this file to apply modpack.json again.");
        }
    }

    private static JsonObject object(JsonObject parent, String name) {
        JsonElement value = parent.get(name);
        if (value == null || !value.isJsonObject()) throw new IllegalArgumentException(name + " must be an object");
        return value.getAsJsonObject();
    }

    private static String string(JsonObject parent, String name) {
        JsonElement value = parent.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException(name + " must be a string");
        }
        return value.getAsString();
    }

    private static int integer(JsonObject parent, String name) {
        JsonElement value = parent.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(name + " must be a number");
        }
        return value.getAsInt();
    }

    private static boolean flag(JsonObject parent, String name) {
        JsonElement value = parent.get(name);
        if (value == null) return false;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            throw new IllegalArgumentException(name + " must be true or false");
        }
        return value.getAsBoolean();
    }

    private static List<String> list(JsonObject parent, String name) {
        JsonElement value = parent.get(name);
        if (value == null) return List.of();
        if (!value.isJsonArray()) throw new IllegalArgumentException(name + " must be an array");
        JsonArray array = value.getAsJsonArray();
        List<String> result = new ArrayList<>();
        for (JsonElement item : array) {
            if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) {
                throw new IllegalArgumentException(name + " must contain strings");
            }
            result.add(item.getAsString());
        }
        return result;
    }
}
