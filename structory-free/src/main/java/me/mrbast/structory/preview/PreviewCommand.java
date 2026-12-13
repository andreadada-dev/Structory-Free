package me.mrbast.structory.preview;

import me.mrbast.dadagui.api.GuiScope;
import me.mrbast.dadagui.api.GuiSlot;
import me.mrbast.dadagui.api.MaterialKey;
import me.mrbast.dadagui.api.PageMode;
import me.mrbast.dadagui.api.builder.DadaGui;
import me.mrbast.dadagui.api.entry.GuiEntry;
import me.mrbast.dadagui.api.entry.PagedEntryGui;
import me.mrbast.dadagui.api.layout.PageAttributes;
import me.mrbast.dadagui.bukkit.BukkitGuiManager;
import me.mrbast.dadagui.bukkit.ingredient.BukkitIngredients;
import me.mrbast.structory.util.SchedulerUtil;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/** Information only. No configuration edits, crafting or inventory transfer. */
public final class PreviewCommand implements CommandExecutor {
    public static final String PERMISSION = "structory.cmd.preview";
    private final Supplier<BukkitGuiManager> managerSupplier;
    private PagedEntryGui<Player, ItemStack> gui;
    private BukkitIngredients ingredients;

    public PreviewCommand(Supplier<BukkitGuiManager> managerSupplier) {
        this.managerSupplier = Objects.requireNonNull(managerSupplier);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            sender.sendMessage("You do not have permission to view Structory previews.");
            return true;
        }
        if (args != null && args.length != 0) {
            sender.sendMessage("Usage: /structory preview (read-only)");
            return true;
        }
        if (sender instanceof Player) {
            Player player = (Player) sender;
            SchedulerUtil.entity(player, () -> {
                if (player.isOnline() && player.hasPermission(PERMISSION)) open(player);
            });
        } else {
            sender.sendMessage("Structory Preview - " + PreviewCatalog.VERSION + " " + PreviewCatalog.EDITION + " (read-only changelog)");
            var features = PreviewCatalog.upcoming();
            if (features.isEmpty()) sender.sendMessage("No release notes in this build.");
            for (PreviewCatalog.Feature feature : features) {
                sender.sendMessage("[" + feature.category().label() + "] " + feature.title() + " - " + feature.description());
                if (feature.experimental()) sender.sendMessage("  Experimental / opt-in");
                if (!feature.optIn().isBlank()) sender.sendMessage("  Configuration: " + feature.optIn());
            }
        }
        return true;
    }

    private synchronized PagedEntryGui<Player, ItemStack> menu(BukkitGuiManager manager) {
        if (gui != null) return gui;
        ingredients = new BukkitIngredients(manager.versionAdapter());
        gui = DadaGui.<Player, ItemStack>pagedEntries('x')
                .title(ChatColor.DARK_GRAY + "Structory " + ChatColor.GRAY + " | " + ChatColor.YELLOW + "What\'s new " + PreviewCatalog.VERSION)
                .layout(
                        "# # # # I # # # #",
                        "# x x x x x x x #",
                        "# x x x x x x x #",
                        "# x x x x x x x #",
                        "# # # < P > # # C")
                .ingredient('#', ingredients.filler(MaterialKey.BLACK_STAINED_GLASS_PANE))
                .ingredient('I', ingredients.display(MaterialKey.BOOK,
                        ChatColor.YELLOW + "Structory " + PreviewCatalog.VERSION + " - " + PreviewCatalog.EDITION,
                        ChatColor.GRAY.toString() + PreviewCatalog.upcoming().size() + " release notes",
                        ChatColor.GREEN + "New" + ChatColor.GRAY + " / " + ChatColor.AQUA + "Improvements",
                        ChatColor.GOLD + "Bug fixes" + ChatColor.GRAY + " / " + ChatColor.LIGHT_PURPLE + "Compatibility",
                        ChatColor.GRAY + "Hover to read. Nothing is activated here."))
                .ingredient('<', ingredients.dynamicSlot(context -> {
                    boolean enabled = context.session().getAttribute(PageAttributes.HAS_PREVIOUS, Boolean.class).orElse(false);
                    return GuiSlot.<Player, ItemStack>builder(ingredients.stack(
                            enabled ? MaterialKey.ARROW : MaterialKey.GRAY_STAINED_GLASS_PANE,
                            1, ChatColor.YELLOW + "Previous page")).button().build();
                }))
                .ingredient('>', ingredients.dynamicSlot(context -> {
                    boolean enabled = context.session().getAttribute(PageAttributes.HAS_NEXT, Boolean.class).orElse(false);
                    return GuiSlot.<Player, ItemStack>builder(ingredients.stack(
                            enabled ? MaterialKey.ARROW : MaterialKey.GRAY_STAINED_GLASS_PANE,
                            1, ChatColor.YELLOW + "Next page")).button().build();
                }))
                .ingredient('P', ingredients.display(MaterialKey.PAPER, ChatColor.GRAY + "Use arrows to browse pages"))
                .ingredient('C', ingredients.clickable(MaterialKey.BARRIER,
                        ChatColor.RED + "Close", click -> click.close(), ChatColor.GRAY + "Close preview."))
                .emptyIngredient(ingredients.display(MaterialKey.GRAY_STAINED_GLASS_PANE, " "))
                .scope(GuiScope.PER_PLAYER)
                .pageMode(PageMode.PER_PLAYER)
                .entriesAttributeKey("preview.features")
                .pageAttributeKey("preview.page")
                .build();
        return gui;
    }

    private void open(Player player) {
        BukkitGuiManager manager = managerSupplier.get();
        menu(manager).open(player)
                .entries(PreviewCatalog.upcoming(), (feature, index) -> entry(feature))
                .show(manager);
    }

    private GuiEntry<Player, ItemStack> entry(PreviewCatalog.Feature feature) {
        ChatColor color = switch (feature.category()) {
            case NEW -> ChatColor.GREEN;
            case IMPROVED -> ChatColor.AQUA;
            case FIXED -> ChatColor.GOLD;
            case COMPATIBILITY -> ChatColor.LIGHT_PURPLE;
            case REMOVED -> ChatColor.RED;
        };
        MaterialKey icon = switch (feature.category()) {
            case NEW, COMPATIBILITY -> MaterialKey.BOOK;
            case IMPROVED -> MaterialKey.ARROW;
            case FIXED -> MaterialKey.PAPER;
            case REMOVED -> MaterialKey.BARRIER;
        };
        List<String> lore = new ArrayList<>();
        lore.add(color + feature.category().label());
        lore.add("");
        appendWrapped(lore, feature.description(), ChatColor.GRAY);
        if (feature.experimental()) lore.add(ChatColor.GOLD + "Experimental / opt-in");
        if (!feature.optIn().isBlank()) {
            lore.add("");
            lore.add(ChatColor.YELLOW + "Configuration:");
            appendWrapped(lore, feature.optIn(), ChatColor.GRAY);
        }
        return (context, slot) -> GuiSlot.<Player, ItemStack>builder(
                ingredients.stack(icon, 1, color + feature.title(), lore.toArray(String[]::new)))
                .display().build();
    }

    private static void appendWrapped(List<String> lore, String value, ChatColor color) {
        StringBuilder line = new StringBuilder();
        for (String word : value.split(" ")) {
            if (line.length() > 0 && line.length() + 1 + word.length() > 42) {
                lore.add(color + line.toString());
                line.setLength(0);
            }
            if (line.length() > 0) line.append(' ');
            line.append(word);
        }
        if (line.length() > 0) lore.add(color + line.toString());
    }
}
