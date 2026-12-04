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
import java.util.List;

/**
 * The interface settings of an installation as a portable file, separate from any key layout: hidden categories and
 * mods, the resource-pack theme and the theme colors. A modpack ships it as {@code config/keyset/modpack-interface.json}.
 * Applying it only adds to what the player has hidden; it never un-hides anything.
 */
public record InterfacePreset(
        int version,
        List<String> hiddenCategories,
        List<String> hiddenMods,
        String resourceTheme,
        SavedTheme appearance) {
    public static final String FILE_NAME = "modpack-interface.json";
    public static final String APPLIED_FILE_NAME = "modpack-interface-applied.properties";
    private static final String MARKER = "keysetInterface";
    private static final int SCHEMA_VERSION = 1;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public InterfacePreset {
        hiddenCategories = List.copyOf(hiddenCategories);
        hiddenMods = List.copyOf(hiddenMods);
    }

    /** Whether the parsed JSON is a Keyset interface file. */
    public static boolean isInterface(JsonElement parsed) {
        return parsed != null && parsed.isJsonObject() && parsed.getAsJsonObject().has(MARKER);
    }

    public static InterfacePreset read(Path file) throws IOException {
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!isInterface(parsed)) throw new IllegalArgumentException("Not a Keyset interface file");
            JsonObject root = parsed.getAsJsonObject();
            if (number(root, MARKER) != SCHEMA_VERSION) throw new IllegalArgumentException("Unsupported interface schema");
            int version = root.has("version") ? number(root, "version") : 1;
            if (version < 1) throw new IllegalArgumentException("version must be at least 1");
            String theme = null;
            if (root.has("theme")) {
                JsonElement value = root.get("theme");
                if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("theme must be a string");
                theme = value.getAsString();
            }
            SavedTheme appearance = null;
            if (root.has("appearance")) {
                JsonElement value = root.get("appearance");
                if (!value.isJsonObject()) throw new IllegalArgumentException("appearance must be an object");
                appearance = ThemeStore.decodeTheme(GSON.toJson(value));
            }
            return new InterfacePreset(version, list(root, "hiddenCategories"), list(root, "hiddenMods"), theme, appearance);
        } catch (JsonParseException | IllegalStateException | IllegalArgumentException invalid) {
            throw new IOException("Invalid interface file: " + file, invalid);
        }
    }

    public void write(Path file) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        Files.writeString(file, toJson(), StandardCharsets.UTF_8);
    }

    /** This preset as the text of a Keyset interface file. */
    public String toJson() throws IOException {
        JsonObject root = new JsonObject();
        root.addProperty(MARKER, SCHEMA_VERSION);
        root.addProperty("version", version);
        root.add("hiddenCategories", strings(hiddenCategories));
        root.add("hiddenMods", strings(hiddenMods));
        if (resourceTheme != null) root.addProperty("theme", resourceTheme);
        if (appearance != null) root.add("appearance", JsonParser.parseString(ThemeStore.encodeTheme(appearance)));
        return GSON.toJson(root) + System.lineSeparator();
    }

    private static int number(JsonObject parent, String name) {
        JsonElement value = parent.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new IllegalArgumentException(name + " must be a number");
        }
        return value.getAsInt();
    }

    private static JsonArray strings(List<String> values) {
        JsonArray array = new JsonArray();
        values.forEach(array::add);
        return array;
    }

    private static List<String> list(JsonObject parent, String name) {
        JsonElement value = parent.get(name);
        if (value == null) return List.of();
        if (!value.isJsonArray()) throw new IllegalArgumentException(name + " must be an array");
        List<String> result = new ArrayList<>();
        for (JsonElement item : value.getAsJsonArray()) {
            if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) {
                throw new IllegalArgumentException(name + " must contain strings");
            }
            result.add(item.getAsString());
        }
        return result;
    }
}
