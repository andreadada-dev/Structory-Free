package me.mrbast.structory.preview;

import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.contains;

class PreviewCommandTest {
    @Test void catalogContainsOnlyExplicitExperimentsAndIsImmutable() {
        var features = PreviewCatalog.upcoming();
        assertTrue(features.isEmpty(), "Free has no gated experimental feature in this build");
        assertThrows(UnsupportedOperationException.class, () -> features.add(null));
    }

    @Test void consoleCanInspectPreviewWithoutOpeningGuiOrTouchingPlugin() {
        CommandSender sender = mock(CommandSender.class);
        when(sender.hasPermission(PreviewCommand.PERMISSION)).thenReturn(true);
        PreviewCommand command = new PreviewCommand(() -> { throw new AssertionError("GUI opened from console"); });
        assertTrue(command.onCommand(sender, null, "structory", new String[0]));
        verify(sender).sendMessage("Structory Preview - experimental features (read-only)");
        verify(sender).sendMessage("No experimental features in this build.");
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
