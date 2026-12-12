package me.mrbast.structory.config;

import me.mrbast.dadaconfig.logic.VersionableConfig;
import me.mrbast.dadaconfig.logic.RuntimeConfig;
import java.io.File;
import java.util.Locale;
import java.util.logging.Level;
import me.mrbast.structory.Structory;
import me.mrbast.structory.manager.SavedItemManager;
import me.mrbast.structory.saveditem.SavedItemProvider;

import java.util.Optional;

public class DirectorySavedItemConfig extends VersionableConfig {

    public static final DirectorySavedItemConfig INSTANCE = new DirectorySavedItemConfig();
    public static DirectorySavedItemConfig getInstance(){return INSTANCE;}

    @Override
    public void load() {
        // Extract missing defaults without replacing existing user files.
        initDirectory("customitem");
        // Use the physical file path and current version groups, not the name
        // of a YAML root. Ignore backup and temporary files before parsing.
        for (File file : getApplicableFiles("customitem")) {
            if (!file.getName().toLowerCase(Locale.ROOT).endsWith(".yml")) continue;
            try {
                new RuntimeConfig(file, config -> {
                    Optional<SavedItemProvider> instance = config.read(SavedItemProvider.class);
                    instance.ifPresent(savedItemProvider -> SavedItemManager.getInstance().register(savedItemProvider));
                }).load();
            } catch (Exception e) {
                Structory.getPlugin(Structory.class).getLogger().log(Level.WARNING,
                        "Could not load saved item file " + file, e);
            }
        }
    }
}
