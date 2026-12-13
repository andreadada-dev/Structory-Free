package me.mrbast.structory.preview;

import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.contains;

class PreviewCommandTest {
    @Test void catalogueIsEditionSpecificCompleteAndImmutable() {
        var features = PreviewCatalog.upcoming();
        assertFalse(features.isEmpty());
        assertTrue(features.size() <= 21, "Free highlights should fit on one page");
        assertEquals(features.size(), features.stream().map(PreviewCatalog.Feature::id).distinct().count());
        assertTrue(features.stream().allMatch(f -> !f.title().isBlank() && !f.description().isBlank()));
        assertTrue(features.stream().noneMatch(PreviewCatalog.Feature::experimental));
        assertTrue(features.stream().noneMatch(f -> List.of("distributed-sync","server-tests","dependency-builds","release-preflight").contains(f.id())));
        assertTrue(features.stream().noneMatch(f -> List.of("virtual-crafting","auto-crafting","sql-persistence","generator").contains(f.id())));
        assertTrue(features.stream().anyMatch(f -> f.category() == PreviewCatalog.Category.FIXED));
        assertTrue(features.stream().anyMatch(f -> f.category() == PreviewCatalog.Category.COMPATIBILITY));
        assertThrows(UnsupportedOperationException.class, () -> features.add(null));
    }

    @Test void consoleCanInspectPreviewWithoutOpeningGuiOrTouchingPlugin() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission(PreviewCommand.PERMISSION)).thenReturn(true);
        PreviewCommand command = new PreviewCommand(() -> { throw new AssertionError("GUI opened from console"); });
        assertTrue(command.onCommand(sender, null, "structory", new String[0]));
        verify(sender).sendMessage("Structory Preview - 26.3 Free (read-only changelog)");
        verify(sender).sendMessage(contains("[Bug fix] Layout builder"));
        verify(sender, never()).sendMessage(contains("Auto Crafting"));
    }

    @Test void deniedPermissionNeverOpensMenu() {
        CommandSender sender = mock(CommandSender.class);
        PreviewCommand command = new PreviewCommand(() -> { throw new AssertionError("GUI opened without permission"); });
        assertTrue(command.onCommand(sender, null, "structory", new String[0]));
        verify(sender).sendMessage("You do not have permission to view Structory previews.");
    }

    @Test void commandCannotEnableFeaturesOrChangeConfig() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission(PreviewCommand.PERMISSION)).thenReturn(true);
        PreviewCommand command = new PreviewCommand(() -> { throw new AssertionError("Unexpected GUI"); });
        command.onCommand(sender, null, "structory", new String[]{"enable", "auto-crafting"});
        verify(sender).sendMessage("Usage: /structory preview (read-only)");
    }
}
