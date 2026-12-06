package me.mrbast.structory.version;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class ModernSkullTexturesTest {
    private static String encoded(String json) {
        return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    @Test void decodesBundledMojangTexturePayloadWithoutServer() {
        String texture = encoded("{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/abc123\"}}}");
        assertEquals("textures.minecraft.net",
                ModernSkullTextures.decodeSkinUrl(texture).orElseThrow().getHost());
    }

    @Test void malformedOrNonMojangTextureUrlsCannotBeApplied() {
        assertTrue(ModernSkullTextures.decodeSkinUrl(null).isEmpty());
        assertTrue(ModernSkullTextures.decodeSkinUrl("not-base64").isEmpty());
        assertTrue(ModernSkullTextures.decodeSkinUrl(encoded("{}")).isEmpty());
        assertTrue(ModernSkullTextures.decodeSkinUrl(encoded(
                "{\"textures\":{\"SKIN\":{\"url\":\"https://evil.example/texture/a\"}}}")).isEmpty());
        assertTrue(ModernSkullTextures.decodeSkinUrl(encoded(
                "{\"textures\":{\"SKIN\":{\"url\":\"https://textures.minecraft.net.evil.example/texture/a\"}}}")).isEmpty());
        assertTrue(ModernSkullTextures.decodeSkinUrl(encoded(
                "{\"textures\":{\"SKIN\":{\"url\":\"file:///tmp/texture/a\"}}}")).isEmpty());
    }

    @Test void modernAdapterDoesNotReflectOnCraftBukkitProfileFields() throws Exception {
        String source = java.nio.file.Files.readString(java.nio.file.Path.of(
                "structory-free/src/main/java/me/mrbast/structory/version/VersionLatest.java"));
        assertTrue(source.contains("ModernSkullTextures.createProfile(texture)"));
        assertFalse(source.contains("getDeclaredField(\"profile\")"));
    }
}
