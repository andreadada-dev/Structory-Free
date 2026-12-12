package me.mrbast.structory.version;

import me.mrbast.structory.Structory;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Skull;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

public class VersionLatest extends Version {


    @Override
    public <Z, T> boolean hasFilteredData(ItemStack item, NamespacedKey key, PersistentDataType<Z, T> type, Predicate<T> predicate) {
        ItemMeta meta = item.getItemMeta();
        if(meta == null) return false;

        PersistentDataContainer container = meta.getPersistentDataContainer();
        T value = container.get(key, type);

        return predicate.test(value);
    }

    @Override
    public <Z, T> boolean hasData(ItemStack item, NamespacedKey key, PersistentDataType<Z, T> type) {
        ItemMeta meta = item.getItemMeta();
        if(meta == null) return false;

        PersistentDataContainer container = meta.getPersistentDataContainer();

        return container.has(key, type);
    }

    @Override
    public void setSkullBlock(Block block, String texture) {
        block.setType(Material.PLAYER_HEAD);
        Skull skull = (Skull) block.getState();
        ModernSkullTextures.createProfile(texture).ifPresent(skull::setOwnerProfile);
        skull.update(true);
    }

    @Override
    public boolean isMainHand(PlayerInteractEvent event) {
        return event.getHand() == EquipmentSlot.HAND;
    }

    @Override
    public ItemStack getSkinnedSkull(String texture) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta meta = (SkullMeta) head.getItemMeta();
        if (meta != null) {
            ModernSkullTextures.createProfile(texture).ifPresent(meta::setOwnerProfile);
            head.setItemMeta(meta);
        }
        return head;
    }

    @Override
    public void playSound(Player player, Sound sound, float volume, float pitch) {
        player.playSound(player, sound, volume, pitch);
    }

    @Override
    public void playSound(Location location, Sound sound, float volume, float pitch) {
        location.getWorld().playSound(location, sound, volume, pitch);
    }

    @Override
    public ItemStack getItemInMainHand(Player player) {
        return player.getInventory().getItemInMainHand();
    }

    @Override
    public List<String> getComments(ConfigurationSection configSection, @NotNull String path) {
        return configSection.getComments(path);
    }

    @Override
    public List<String> getInlineComments(ConfigurationSection configSection, @NotNull String path) {
        return configSection.getInlineComments(path);
    }

    @Override
    public void setComments(ConfigurationSection configSection, @NotNull String path, List<String> list) {
        configSection.setComments(path, list);
    }

    @Override
    public void setInlineComments(ConfigurationSection configSection, @NotNull String path, @Nullable List<String> comments) {
        configSection.setInlineComments(path, comments);
    }

    @Override
    public boolean isClimbing(Player player) {
        return player.isClimbing();
    }

    @Override
    public PersistentDataType<Byte, Boolean> persistentDataTypeBoolean() {
        try {
            return PersistentDataType.BOOLEAN;
        } catch (NoSuchFieldError unavailable) {
            // Some 1.19.4 implementations lack Bukkit's native Boolean type.
            // Reuse the legacy byte-backed codec (same on-disk primitive).
            return new Version1718().persistentDataTypeBoolean();
        }
    }

    @Override
    public boolean isZero(Vector vector) {
        return vector.isZero();
    }

    @Override
    public <Z,T> void setData(ItemStack itemStack, String key, PersistentDataType<Z, T> type, T i) {
        ItemMeta meta = itemStack.getItemMeta();
        meta.getPersistentDataContainer().set(new NamespacedKey(Structory.getPlugin(Structory.class), key), type, i);
        itemStack.setItemMeta(meta);
    }
}