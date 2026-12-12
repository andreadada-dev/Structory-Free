package me.mrbast.structory.config;

import me.mrbast.dadaconfig.logic.Config;
import me.mrbast.dadaconfig.logic.RuntimeConfig;
import me.mrbast.structory.Structory;
import org.bukkit.configuration.InvalidConfigurationException;
import java.io.File;
import java.io.IOException;
import me.mrbast.structory.event.LoadStructureInstance;
import me.mrbast.structory.manager.ListenerManager;
import me.mrbast.structory.manager.StructureInstanceManager;
import me.mrbast.structory.structure.StructureInstance;

import java.util.Optional;

public class DirectoryStructureInstanceConfig extends Config {

    public static final DirectoryStructureInstanceConfig INSTANCE = new DirectoryStructureInstanceConfig();
    public static DirectoryStructureInstanceConfig getInstance(){return INSTANCE;}

    @Override
    public void load() {
        File directory = new File(Structory.getPlugin(Structory.class).getDataFolder(), "instances");
        // Filter physical filenames BEFORE loading YAML. RuntimeConfig.getName()
        // is the YAML root name, not the filename; it rejected every instance.
        for (File file : getAllSubFiles(directory)) {
            if (!file.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".yml")) continue;
            try {
                new RuntimeConfig(file, config -> {
                    Optional<StructureInstance> instance = config.read(StructureInstance.class);
                    instance.ifPresent(structureInstance -> {
                        StructureInstanceManager.getInstance().register(structureInstance);
                        structureInstance.init();
                        ListenerManager.getInstance().call(new LoadStructureInstance(structureInstance));
                    });
                }).load();
            } catch (IOException | InvalidConfigurationException ex) {
                throw new IllegalStateException("Could not load structure instance " + file, ex);
            }
        }
    }
}
