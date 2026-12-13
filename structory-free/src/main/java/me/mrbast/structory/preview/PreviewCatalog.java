package me.mrbast.structory.preview;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Curated, edition-specific 26.3 release notes. Never an activation switch. */
public final class PreviewCatalog {
    private PreviewCatalog() { }
    public static final String VERSION = "26.3";
    public static final String EDITION = "Free";

    public enum Category {
        NEW("New feature"), IMPROVED("Improvement"), FIXED("Bug fix"),
        COMPATIBILITY("Compatibility"), REMOVED("Removed");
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
                change(Category.NEW, "release-notes", "In-game release notes", "Browse new features, improvements, compatibility changes and fixes in one menu."),
                change(Category.NEW, "addon-api", "Addon lifecycle API", "Register addon listeners and extensions with explicit lifecycle cleanup."),
                change(Category.COMPATIBILITY, "minecraft-26", "Minecraft 26.1 - 26.3", "Updated version adapters for the new Minecraft numbering and public Bukkit APIs."),
                change(Category.COMPATIBILITY, "server-platforms", "Paper, Folia & Spigot", "Real server tests cover 26.3 on all three platforms and Paper 1.19.4."),
                change(Category.COMPATIBILITY, "java-runtime", "Modern Java support", "Modern Paper 26.3 API builds use Java 25; legacy runtime checks remain."),
                change(Category.IMPROVED, "spatial-index", "Indexed structure lookup", "Find structures by world, position, template and chunk without global scans."),
                change(Category.IMPROVED, "visual-culling", "Distance-based decoration visibility", "Skip distant ambient particles using indexed viewer positions."),
                change(Category.IMPROVED, "event-dispatch", "Cached event dispatch", "Reuse compiled listener order and reverse protection membership."),
                change(Category.IMPROVED, "versioned-resources", "Versioned resources", "DadaConfig selects applicable resources and preserves existing custom files."),
                change(Category.IMPROVED, "server-tests", "Real Minecraft regression tests", "Two clients verify crafting, permissions, GUI behavior, reload and restart."),
                change(Category.IMPROVED, "dependency-builds", "Reproducible builds", "Pinned dependencies and compatibility checks reduce build regressions."),
                change(Category.FIXED, "pdc-copy", "Custom block data copying", "Updated persistent-data container copy and primitive-type handling for newer APIs."),
                change(Category.FIXED, "pdc-boolean", "Boolean persistent data", "Boolean metadata uses compatible byte storage when the native API is absent."),
                change(Category.FIXED, "pdc-size", "Persistent data API", "Updated container operations for legacy and modern Bukkit APIs."),
                change(Category.FIXED, "head-textures", "Custom head textures", "Modern player profiles replace brittle reflective texture handling."),
                change(Category.FIXED, "firework-api", "Firework API compatibility", "Replaced obsolete Bukkit constants with compatible behavior."),
                change(Category.FIXED, "saved-items", "Saved item restoration", "Load actual saved item files and preserve metadata across reloads and restarts."),
                change(Category.FIXED, "saved-defaults", "Versioned saved items", "Select legacy or modern serialized default items for the running version."),
                change(Category.FIXED, "folia-build", "Folia structure restoration", "Restore structure blocks on their owning region instead of the global thread."),
                change(Category.FIXED, "folia-protection", "Folia protection index", "Index protected coordinates without unsafe global world reads."),
                change(Category.FIXED, "folia-slots", "Folia recipe slots", "Restore recipe-slot metadata on the owning region during startup."),
                change(Category.FIXED, "builder-order", "Layout builder order", "Preserve configured action order, including actions with equal priority."),
                change(Category.FIXED, "builder-completion", "Region builder completion", "Wait for region-aware builders to finish before starting dependent actions."),
                change(Category.FIXED, "instance-load", "Instance restoration", "Load canonical instance files and ignore backup files during startup."),
                change(Category.FIXED, "physical-craft", "Physical crafting safeguards", "Guard active crafting and concurrent interaction against repeated rewards.")
        );
    }

    private static List<Feature> editionChanges() {
        return List.of(
                change(Category.FIXED, "command-routing", "Nested command routing", "Correct subcommand dispatch and argument handling."),
                change(Category.FIXED, "recipe-discovery", "Recipe discovery checks", "Validate eligible discovered recipes once before selecting a match."),
                change(Category.FIXED, "recipe-index", "Recipe index fallback", "Try eligible recipes beyond the deterministic index when needed.")
        );
    }

    private static final List<Feature> CHANGES = Stream.concat(sharedChanges().stream(), editionChanges().stream())
            .sorted(Comparator.comparing(Feature::category)).toList();

    public static List<Feature> upcoming() { return CHANGES; }
}
