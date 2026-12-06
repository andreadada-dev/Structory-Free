package me.mrbast.structory.version;

import org.bukkit.Bukkit;
import org.bukkit.profile.PlayerProfile;
import org.bukkit.profile.PlayerTextures;
import org.json.JSONObject;

import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * Modern Minecraft player-head textures through the public Bukkit profile API.
 * The old reflective CraftMetaSkull/GameProfile field is not stable on 1.21+/26.x.
 */
public final class ModernSkullTextures {
    private ModernSkullTextures() { }

    /** Extracts a standard Mojang texture URL, rejecting malformed/untrusted URLs. */
    public static Optional<URL> decodeSkinUrl(String base64Texture) {
        if (base64Texture == null || base64Texture.isBlank()) return Optional.empty();
        try {
            byte[] decoded = Base64.getDecoder().decode(base64Texture);
            JSONObject root = new JSONObject(new String(decoded, StandardCharsets.UTF_8));
            String raw = root.getJSONObject("textures").getJSONObject("SKIN").getString("url");
            URI uri = URI.create(raw);
            String scheme = uri.getScheme();
            if ((!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme))
                    || !"textures.minecraft.net".equalsIgnoreCase(uri.getHost())
                    || uri.getRawUserInfo() != null
                    || uri.getPath() == null
                    || !uri.getPath().matches("/texture/[a-zA-Z0-9]+")
                    || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                return Optional.empty();
            }
            return Optional.of(uri.toURL());
        } catch (IllegalArgumentException | org.json.JSONException | java.net.MalformedURLException error) {
            return Optional.empty();
        }
    }

    /**
     * Must be called on the owning Bukkit entity/region thread.
     * Creating the profile and setting its pre-supplied textures requires
     * no external player lookup and no CraftBukkit implementation reflection.
     */
    public static Optional<PlayerProfile> createProfile(String base64Texture) {
        Optional<URL> skinUrl = decodeSkinUrl(base64Texture);
        if (skinUrl.isEmpty()) return Optional.empty();
        PlayerProfile profile = Bukkit.createPlayerProfile(UUID.randomUUID(), null);
        PlayerTextures textures = profile.getTextures();
        textures.setSkin(skinUrl.get());
        profile.setTextures(textures);
        return Optional.of(profile);
    }
}
