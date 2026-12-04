package dev.keyset.editor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ActionNamesTest {
    @Test
    void makesAnUntranslatedIdReadable() {
        assertEquals("Xaero display all sets", ActionNames.humanize("gui.xaero_display_all_sets"));
        assertEquals("Examplemod open menu", ActionNames.humanize("key.examplemod.open_menu"));
        assertEquals("Key", ActionNames.humanize("key."));
        assertEquals("", ActionNames.humanize(""));
    }
}
