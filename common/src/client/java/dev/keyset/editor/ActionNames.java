package dev.keyset.editor;

/** Readable text for an action id that has no translation. */
public final class ActionNames {
    private ActionNames() {}

    /** Drops a leading key./gui., turns dots and underscores into spaces: "gui.xaero_new_waypoint" is "Xaero new waypoint". */
    public static String humanize(String id) {
        String text = id;
        for (String prefix : new String[] {"key.", "gui."}) {
            if (text.startsWith(prefix) && text.length() > prefix.length()) text = text.substring(prefix.length());
        }
        text = text.replace('.', ' ').replace('_', ' ').strip().replaceAll(" {2,}", " ");
        return text.isEmpty() ? id : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }
}
