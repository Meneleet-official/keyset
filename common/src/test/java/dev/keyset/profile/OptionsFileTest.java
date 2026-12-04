package dev.keyset.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OptionsFileTest {
    @TempDir Path directory;

    private Path options(String content) throws IOException {
        Path file = directory.resolve("options.txt");
        Files.writeString(file, content);
        return file;
    }

    @Test
    void readsOnlyKeyLinesAndModifiers() throws IOException {
        Map<String, Binding> bindings = OptionsFile.read(options("""
                version:4000
                fov:0.5
                key_key.jump:key.keyboard.space
                key_key.sprint:key.keyboard.r:CONTROL+SHIFT
                key_key.attack:key.mouse.left
                key_mod.action:key.keyboard.k:NONSENSE
                soundCategory_master:1.0
                """));
        assertEquals(4, bindings.size());
        assertEquals("key.keyboard.space", bindings.get("key.jump").key());
        assertTrue(bindings.get("key.sprint").ctrl());
        assertTrue(bindings.get("key.sprint").shift());
        assertFalse(bindings.get("key.sprint").alt());
        assertEquals("key.mouse.left", bindings.get("key.attack").key());
        assertFalse(bindings.get("mod.action").ctrl());
    }

    @Test
    void aFileWithoutKeysIsRejected() throws IOException {
        Path file = options("fov:0.5\nlang:ru_ru\n");
        assertThrows(IOException.class, () -> OptionsFile.read(file));
    }

    @Test
    void storeImportsOptionsAndProfileFilesTogether() throws IOException {
        ProfileStore store = new ProfileStore(directory.resolve("profiles.json"));
        store.load(Map.of("key.jump", new Binding("key.keyboard.j", false, false, false)));
        Path first = options("key_key.jump:key.keyboard.space\n");
        Path exported = directory.resolve("keyset-profiles.json");
        store.exportProfile(store.active().id(), exported);

        ProfileStore other = new ProfileStore(directory.resolve("other.json"));
        other.load(Map.of("key.jump", new Binding("key.keyboard.x", false, false, false)));
        assertEquals(2, other.importFiles(List.of(first, exported), file -> "Options"));
        assertEquals(3, other.profiles().size());
        assertTrue(other.profiles().stream().anyMatch(p -> p.name().equals("Options")));
        assertEquals(0, other.importFiles(List.of(first), file -> "Options"));
    }
}
