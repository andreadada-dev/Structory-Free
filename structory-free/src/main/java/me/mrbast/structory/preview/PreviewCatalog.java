package me.mrbast.structory.preview;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Player-facing release highlights. Full technical history belongs in the changelog. */
public final class PreviewCatalog {
    private PreviewCatalog() { }
    public static final String VERSION = "26.3";
    public static final String EDITION = "Free";

    public enum Category {
        NEW("New feature"), IMPROVED("Improvement"), FIXED("Bug fix"),
        COMPATIBILITY("Compatibility");
        private final String label;
        Category(String label) { this.label = label; }
        public String label() { return label; }
    }

    public record Feature(String id, Category category, String title, String description,
                          String optIn, boolean experimental) { }

    private static Feature change(Category category, String id, String title, String description) {
        return new Feature(id, category, title, description, "", false);
    }

    private static List<Feature> sharedChanges() {
        return List.of(
                change(Category.COMPATIBILITY, "minecraft-26", "Minecraft 26.1 - 26.3", "Updated for the new Minecraft versions."),
                change(Category.COMPATIBILITY, "server-platforms", "Paper, Folia & Spigot", "Support for all three server platforms on 26.3."),
                change(Category.IMPROVED, "spatial-index", "Structure lookup", "Less work when players interact with blocks or structures."),
                change(Category.IMPROVED, "visual-culling", "Particles", "Distant particles are skipped to reduce server load."),
                change(Category.IMPROVED, "versioned-resources", "Custom files", "Updates keep your existing configuration and models."),
                change(Category.FIXED, "saved-items", "Saved items", "Item data is preserved after reloads and restarts."),
                change(Category.FIXED, "head-textures", "Custom heads", "Fixed head textures on newer Minecraft versions."),
                change(Category.FIXED, "firework-api", "Fireworks", "Fixed fireworks on newer server versions."),
                change(Category.FIXED, "folia-build", "Structures on Folia", "Fixed block, protection and recipe slot restoration."),
                change(Category.FIXED, "builder-order", "Layout builder", "Build actions run in the configured order."),
                change(Category.FIXED, "instance-load", "Structure loading", "Backup files are no longer loaded as active structures."),
                change(Category.FIXED, "physical-craft", "Physical crafting", "Repeated clicks no longer award the same craft twice.")
        );
    }

    private static List<Feature> editionChanges() {
        return List.of(
                change(Category.FIXED, "command-routing", "Commands", "Fixed nested subcommands and their arguments."),
                change(Category.FIXED, "recipe-discovery", "Recipe matching", "Finds eligible recipes when the quick match misses.")
        );
    }

    private static final List<Feature> CHANGES = Stream.concat(sharedChanges().stream(), editionChanges().stream())
            .sorted(Comparator.comparing(Feature::category)).toList();

    public static List<Feature> upcoming() { return CHANGES; }
}
