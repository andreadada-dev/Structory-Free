package me.mrbast.structory.version;

import me.mrbast.structory.Structory;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

public abstract class Version {

    private static Version instance;
    private static final List<VersionInstancer> versions = new ArrayList<>();
    private static volatile String detectedBukkitVersion = "unknown";
    private static volatile String selectedAdapter = "uninitialized";
    private static volatile boolean explicitlySupported;

    static {
        // Bukkit has used calendar versions such as "26.1.2" and "26.3"
        // since 2026. Treat only the verified version families as supported;
        // future releases must first be tested, not silently certified.
        versions.add(new VersionInstancer(Pattern.compile(
                "^(?:1[.](?:19|20|21)(?:[.][0-9]+)*|26[.](?:1|2|3)(?:[.][0-9]+)*)(?:[-.].*)?$"),
                VersionLatest.class));
        versions.add(new VersionInstancer(Pattern.compile(
                "^1[.](?:17|18)(?:[.][0-9]+)*(?:[-.].*)?$"),
                Version1718.class));
    }

    public static Version getInstance(){
        return instance;
    }

    public static String getDetectedBukkitVersion() {
        return detectedBukkitVersion;
    }

    public static String getSelectedAdapter() {
        return selectedAdapter;
    }

    public static boolean isExplicitlySupported() {
        return explicitlySupported;
    }

    private static class VersionInstancer {
        private final Pattern version;
        private final Class<? extends Version> classPath;

        public VersionInstancer(Pattern version, Class<? extends Version> classPath){
            this.version = version;
            this.classPath = classPath;
        }
    }

    static Optional<Class<? extends Version>> resolveAdapterClass(String bukkitVersion) {
        if (bukkitVersion == null) return Optional.empty();
        for (VersionInstancer entry : versions) {
            if (entry.version.matcher(bukkitVersion).matches()) {
                return Optional.of(entry.classPath);
            }
        }
        return Optional.empty();
    }

    public static void prepare(Structory plugin) throws RuntimeException {
        Logger logger = plugin.getLogger();
        detectedBukkitVersion = Bukkit.getServer().getBukkitVersion();
        Optional<Class<? extends Version>> adapter = resolveAdapterClass(detectedBukkitVersion);

        explicitlySupported = adapter.isPresent();
        if (adapter.isPresent()) {
            try {
                instance = adapter.get().getDeclaredConstructor().newInstance();
                selectedAdapter = adapter.get().getSimpleName();
                logger.info("Version adapter: " + selectedAdapter + " for " + detectedBukkitVersion);
                return;
            } catch (ReflectiveOperationException | LinkageError error) {
                explicitlySupported = false;
                logger.log(Level.WARNING, "Unable to initialize Structory version adapter", error);
            }
        }

        instance = new VersionDefault();
        selectedAdapter = VersionDefault.class.getSimpleName();
        logger.warning("Minecraft/Bukkit version '" + detectedBukkitVersion
                + "' is outside Structory's tested 1.17-1.21/26.1-26.3 adapter matrix; using best-effort "
                + selectedAdapter + " (not certified support)");
    }

    public abstract List<String> getComments(ConfigurationSection configSection, @NotNull String path);
    public abstract List<String> getInlineComments(ConfigurationSection configSection, @NotNull String path);
    public abstract void setComments(ConfigurationSection configSection, @NotNull String path, List<String> list);
    public abstract void setInlineComments(ConfigurationSection configSection, @NotNull String path, @Nullable List<String> comments);

    public abstract boolean isClimbing(Player player);
    public abstract boolean isZero(Vector vector);
    public abstract PersistentDataType<Byte, Boolean> persistentDataTypeBoolean();
    public abstract <Z, T> boolean hasFilteredData(ItemStack item, NamespacedKey key, PersistentDataType<Z,T> type, Predicate<T> predicate);
    public abstract <Z,T> void setData(ItemStack itemStack, String test, PersistentDataType<Z, T> type, T i);
    public abstract <Z, T> boolean hasData(ItemStack item, NamespacedKey data, PersistentDataType<Z,T> type);
    public abstract void setSkullBlock(Block block, String texture);
    public abstract boolean isMainHand(PlayerInteractEvent event);
    public abstract ItemStack getSkinnedSkull(String skin);
    public abstract void playSound(Player player, Sound sound, float volume, float pitch);
    public abstract void playSound(Location location, Sound sound, float volume, float pitch);
    public abstract ItemStack getItemInMainHand(Player player);
}
