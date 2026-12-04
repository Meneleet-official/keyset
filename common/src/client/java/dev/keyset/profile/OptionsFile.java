package dev.keyset.profile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Reads the key bindings out of a Minecraft {@code options.txt}, so they can become a Keyset profile. */
public final class OptionsFile {
    private static final String PREFIX = "key_";

    private OptionsFile() {}

    /** Whether a file looks like a Minecraft options file rather than a Keyset profile export. */
    public static boolean isOptionsFile(Path file) {
        return file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".txt");
    }

    /**
     * Every {@code key_<action>:<key>[:<modifiers>]} line becomes one binding. Lines for other settings are ignored,
     * a modifier list is read as {@code SHIFT+CTRL}, and an unknown modifier is skipped instead of failing the file.
     */
    public static Map<String, Binding> read(Path file) throws IOException {
        Map<String, Binding> bindings = new LinkedHashMap<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (!line.startsWith(PREFIX)) continue;
            String[] parts = line.substring(PREFIX.length()).split(":", 3);
            if (parts.length < 2 || parts[0].isBlank() || parts[1].isBlank()) continue;
            boolean ctrl = false, shift = false, alt = false, command = false;
            if (parts.length == 3) {
                for (String modifier : parts[2].toUpperCase(Locale.ROOT).split("[+,]")) {
                    switch (modifier.strip()) {
                        case "CONTROL", "CTRL" -> ctrl = true;
                        case "SHIFT" -> shift = true;
                        case "ALT" -> alt = true;
                        case "SUPER", "META", "COMMAND" -> command = true;
                        default -> { }
                    }
                }
            }
            bindings.put(parts[0].strip(), new Binding(parts[1].strip(), ctrl, shift, alt, command, List.of()));
        }
        if (bindings.isEmpty()) throw new IOException("No key bindings found in " + file.getFileName());
        return bindings;
    }
}
