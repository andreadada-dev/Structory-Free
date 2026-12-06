package me.mrbast.structory.preview;

import java.util.List;

/** Read-only catalogue of experimental features, never an activation switch. */
public final class PreviewCatalog {
    private PreviewCatalog() { }

    public record Feature(String id, String title, String description, String optIn) { }

    public static List<Feature> upcoming() {
        return List.of();
    }
}
