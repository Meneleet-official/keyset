package dev.keyset.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModpackPresetTest {
    @TempDir Path directory;

    private static final String VALID = """
            {"schemaVersion":1,"packId":"my-pack","presetVersion":3,
             "profile":{"name":"My Pack","bindings":{
               "key.jump":{"key":"key.keyboard.space"},
               "key.sprint":{"key":"key.keyboard.r","ctrl":true}}}}
            """;

    private Path write(String content) throws IOException {
        Path file = directory.resolve(ModpackPreset.FILE_NAME);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    void readsBindings() throws IOException {
        ModpackPreset preset = ModpackPreset.read(write(VALID));
        assertEquals("my-pack", preset.packId());
        assertEquals(3, preset.presetVersion());
        assertEquals("My Pack", preset.profileName());
        assertEquals("key.keyboard.space", preset.bindings().get("key.jump").key());
        assertTrue(preset.bindings().get("key.sprint").ctrl());
    }

    @Test
    void profileIdIsStablePerPack() throws IOException {
        ModpackPreset preset = ModpackPreset.read(write(VALID));
        assertEquals(preset.profileId(), ModpackPreset.read(write(VALID.replace("\"presetVersion\":3", "\"presetVersion\":4"))).profileId());
        assertEquals(36, preset.profileId().length());
    }

    @Test
    void rejectsBrokenOrUnsupportedFilesWithoutChangingThem() throws IOException {
        Path broken = write("{ broken");
        assertThrows(IOException.class, () -> ModpackPreset.read(broken));
        assertEquals("{ broken", Files.readString(broken));
        assertThrows(IOException.class, () -> ModpackPreset.read(write(VALID.replace("\"schemaVersion\":1", "\"schemaVersion\":2"))));
        assertThrows(IOException.class, () -> ModpackPreset.read(write(VALID.replace("\"presetVersion\":3", "\"presetVersion\":0"))));
    }

    @Test
    void appliedVersionIsTrackedPerPack() throws IOException {
        Path applied = directory.resolve(ModpackPreset.APPLIED_FILE_NAME);
        assertEquals(0, ModpackPreset.appliedVersion(applied, "my-pack"));
        ModpackPreset.markApplied(applied, "my-pack", 3);
        assertEquals(3, ModpackPreset.appliedVersion(applied, "my-pack"));
        assertEquals(0, ModpackPreset.appliedVersion(applied, "other-pack"));
    }

    @Test
    void installReplacesThePackProfileAndKeepsPersonalOnes() throws IOException {
        ProfileStore store = new ProfileStore(directory.resolve("profiles.json"));
        store.load(Map.of("key.jump", new Binding("key.keyboard.j", false, false, false)));
        store.create("Mine", Map.of("key.jump", new Binding("key.keyboard.k", false, false, false)));
        ModpackPreset preset = ModpackPreset.read(write(VALID));

        store.installPackProfile(preset.profileId(), preset.profileName(), preset.bindings());
        assertEquals(3, store.profiles().size());
        assertEquals(preset.profileId(), store.active().id());

        store.installPackProfile(preset.profileId(), "My Pack", Map.of("key.jump", new Binding("key.keyboard.x", false, false, false)));
        assertEquals(3, store.profiles().size());
        assertEquals("key.keyboard.x", store.active().bindings().get("key.jump").key());
        assertTrue(store.profiles().stream().anyMatch(p -> p.name().equals("Mine")));
    }

    @Test
    void writtenFileReadsBack() throws IOException {
        ModpackPreset original = new ModpackPreset("pack", 7, "My Pack",
                Map.of("key.jump", new Binding("key.keyboard.space", false, true, false)),
                true);
        Path file = directory.resolve("exported.json");
        original.write(file);
        ModpackPreset read = ModpackPreset.read(file, false);
        assertEquals(original, read);
        assertTrue(read.priority());
    }

    @Test
    void anOlderFileWithAnInterfaceBlockStillReadsAsKeysOnly() throws IOException {
        String older = "{\"schemaVersion\":1,\"profile\":{\"name\":\"Old\",\"bindings\":{}},\"interface\":{\"hiddenMods\":[\"jei\"]}}";
        assertEquals("Old", ModpackPreset.read(write(older)).profileName());
    }

    @Test
    void priorityDefaultsToTheCallerWhenTheFileDoesNotSayAndIdsAreOptional() throws IOException {
        String minimal = "{\"schemaVersion\":1,\"profile\":{\"name\":\"Plain\",\"bindings\":{}}}";
        assertTrue(ModpackPreset.read(write(minimal)).priority());
        ModpackPreset plain = ModpackPreset.read(write(minimal), false);
        assertEquals(false, plain.priority());
        assertEquals(1, plain.presetVersion());
        assertEquals("plain", plain.packId());
        assertTrue(ModpackPreset.isPreset(com.google.gson.JsonParser.parseString(minimal)));
        assertEquals(false, ModpackPreset.isPreset(com.google.gson.JsonParser.parseString("{\"profiles\":[]}")));
    }
}
