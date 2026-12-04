package dev.keyset.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InterfacePresetTest {
    @TempDir Path directory;

    @Test
    void writtenFileReadsBackIncludingTheTheme() throws IOException {
        SavedTheme theme = SavedTheme.capture("Mine", UiAppearance.defaults());
        InterfacePreset original = new InterfacePreset(5, List.of("key.categories.misc"), List.of("jei"), "black", theme);
        Path file = directory.resolve(InterfacePreset.FILE_NAME);
        original.write(file);
        assertEquals(original, InterfacePreset.read(file));
    }

    @Test
    void optionalPartsMayBeMissing() throws IOException {
        Path file = directory.resolve("min.json");
        Files.writeString(file, "{\"keysetInterface\":1}");
        InterfacePreset read = InterfacePreset.read(file);
        assertEquals(1, read.version());
        assertTrue(read.hiddenMods().isEmpty());
        assertEquals(null, read.resourceTheme());
        assertEquals(null, read.appearance());
    }

    @Test
    void isDistinctFromAKeyFile() {
        assertTrue(InterfacePreset.isInterface(JsonParser.parseString("{\"keysetInterface\":1}")));
        assertFalse(InterfacePreset.isInterface(JsonParser.parseString("{\"schemaVersion\":1,\"profile\":{}}")));
        assertFalse(ModpackPreset.isPreset(JsonParser.parseString("{\"keysetInterface\":1}")));
    }

    @Test
    void rejectsBrokenFilesWithoutChangingThem() throws IOException {
        Path file = directory.resolve("bad.json");
        Files.writeString(file, "{\"keysetInterface\":2}");
        assertThrows(IOException.class, () -> InterfacePreset.read(file));
        Files.writeString(file, "{\"keysetInterface\":1,\"hiddenMods\":\"jei\"}");
        assertThrows(IOException.class, () -> InterfacePreset.read(file));
        assertEquals("{\"keysetInterface\":1,\"hiddenMods\":\"jei\"}", Files.readString(file));
    }
}
