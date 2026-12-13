package me.mrbast.structory.testing;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Test-only plugin. Uses real Bukkit players, worlds, events, inventories and
 * the installed Structory plugin (not a mock or a second copy of its classes).
 * Loaded only into the isolated loopback CI server.
 */
public final class MinecraftHarness extends JavaPlugin {
    private static final String ROOT = "me.mrbast.structory.";
    private Plugin structory;
    private boolean premium;
    private final Map<String, UUID> ids = new ConcurrentHashMap<>();
    private final Map<UUID, Object> oldSessions = new ConcurrentHashMap<>();
    private final Map<UUID, ItemStack[]> previewInventories = new ConcurrentHashMap<>();
    private final Map<UUID, ItemStack> previewItems = new ConcurrentHashMap<>();
    private Path state;
    private final java.util.List<Object> stressInstances = new java.util.ArrayList<>();
    private final java.util.List<Long> stressTickIntervals = new java.util.ArrayList<>();
    private Object stressProbe;
    private long stressLastTick;
    private long stressFailedBefore;
    private long licenseFuel;
    private int licenseOutput;
    private String licenseState;
    private int licenseRecipeCount;

    private long outlineListenerCount() {
        return org.bukkit.event.HandlerList.getRegisteredListeners(structory).stream()
                .filter(handler -> handler.getListener().getClass().getName().equals(ROOT + "premium.decoration.particle.OutlineRuntime"))
                .count();
    }

    @Override public void onEnable() {
        if (!Boolean.getBoolean("structory.e2e")) {
            getLogger().severe("Refusing to run outside an explicitly enabled E2E server");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }
        try {
            structory = Bukkit.getPluginManager().getPlugin("Structory");
            require(structory != null && structory.isEnabled(), "Structory did not enable");
            premium = "premium".equals(System.getProperty("structory.e2e.edition"));
            if (premium) installLicenseFixture();
            Files.createDirectories(getDataFolder().toPath());
            state = getDataFolder().toPath().resolve("instances.properties");
            if (Files.exists(state)) {
                Properties saved = new Properties();
                try (var in = Files.newInputStream(state)) { saved.load(in); }
                for (String key : saved.stringPropertyNames()) ids.put(key, UUID.fromString(saved.getProperty(key)));
            }
            getLogger().info("STRUCTORY_E2E READY");
        } catch (Throwable ex) {
            getLogger().log(java.util.logging.Level.SEVERE, "STRUCTORY_E2E FAIL boot", ex);
            Bukkit.getPluginManager().disablePlugin(this);
        }
    }

    private void installLicenseFixture() throws Exception {
        // Test-only injection into the actual production HTTPS client, before
        // any native clients join. No entitlement state or clock is mocked.
        java.net.URI endpoint = java.net.URI.create(System.getProperty("structory.e2e.license.url"));
        require("127.0.0.1".equals(endpoint.getHost()), "License fixture must be loopback");
        Class<?> service = type("license.LicenseService");
        Object client = type("license.DadaLicenseClient").getConstructor(java.net.URI.class).newInstance(endpoint);
        var field = service.getDeclaredField("client");
        field.setAccessible(true);
        synchronized (service) { field.set(null, client); }
    }

    private void setLicenseFixture(String mode) throws Exception {
        Files.writeString(Path.of(System.getProperty("structory.e2e.license.state")),mode);
    }

    @Override public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p) || !Boolean.getBoolean("structory.e2e")
                || !p.getName().matches("E2E(Alice|Bob)") || args.length != 1) return false;
        String stage = args[0];
        try {
            // Route even console-generated player commands through the actual shared scheduler.
            call(type("util.SchedulerUtil"), "entity", p, (Runnable) () -> {
                try {
                    if (stage.startsWith("go-")) {
                        go(p, stage, stage.substring(3));
                    } else if (stage.equals("license-twenty")) {
                        awaitLicenseTwenty(p,stage,0);
                    } else if (stage.equals("copper")) {
                        copperWhenIdle(p,stage,0);
                    } else {
                        run(p, stage);
                        reply(p, stage, true, "");
                    }
                } catch (Throwable ex) { fail(p, stage, ex); }
            });
        } catch (Throwable ex) { fail(p, stage, ex); }
        return true;
    }

    private void run(Player p, String stage) throws Exception {
        switch (stage) {
            case "boot" -> {
                require(structory.isEnabled(), "plugin disabled");
                require(Bukkit.getPluginCommand("structory") != null, "command missing");
                Object adapter = call(type("version.Version"), "getInstance");
                require(adapter != null && adapter.getClass().getSimpleName().equals("VersionLatest"),
                        "unexpected adapter " + adapter);
                require(structure("elder_altar") != null, "bundled Elder Altar missing");
                Object saved = singleton("manager.SavedItemManager");
                Object god = unwrap(call(saved, "get", "godapple"));
                Object strange = unwrap(call(saved, "get", "strangeapple"));
                require(god != null && ((ItemStack) call(god, "build")).getType() == Material.ENCHANTED_GOLDEN_APPLE,
                        "bundled godapple missing or invalid");
                require(strange != null && ((ItemStack) call(strange, "build")).getType() == Material.APPLE,
                        "bundled strangeapple missing or invalid");
                require(recipe("e2e_recipe") != null, "test recipe was not parsed");
                require(structure("e2e_physical") != null, "physical fixture not parsed");
                if (premium) {
                    require(structure("copper_generator") != null, "Copper Generator missing");
                    require(unwrap(call(singleton("displayblock.manager.CustomBlockManager"), "get", "generator_1")) != null,
                            "versioned generator model missing");
                    Object virtual = singleton("premium.virtual.VirtualOption");
                    require(!bool(call(virtual, "isVirtual", structure("e2e_physical"))), "physical fixture became virtual");
                    require(!bool(call(virtual, "isVirtual", structure("e2e_disabled"))), "missing enabled flag activated virtual mode");
                }
            }
            case "preview-readonly" -> {
                // In 26.3 the headless client cannot encode click_event lore hashes.
                // Exercise the real Bukkit inventory listener with the real open view,
                // using a server-injected click on the populated catalogue slot.
                Object view = p.getOpenInventory();
                org.bukkit.inventory.Inventory top = (org.bukkit.inventory.Inventory) call(view, "getTopInventory");
                require(top.getSize() == 45, "preview not open");
                ItemStack original = top.getItem(10);
                require(original != null && !original.getType().isAir(), "catalogue slot missing");
                ItemStack snapshot = original.clone();
                ItemStack[] before = java.util.Arrays.stream(p.getInventory().getStorageContents())
                        .map(i -> i == null ? null : i.clone()).toArray(ItemStack[]::new);
                var click = (org.bukkit.event.inventory.InventoryClickEvent) make(
                        org.bukkit.event.inventory.InventoryClickEvent.class, view,
                        org.bukkit.event.inventory.InventoryType.SlotType.CONTAINER, 10,
                        org.bukkit.event.inventory.ClickType.LEFT,
                        org.bukkit.event.inventory.InventoryAction.PICKUP_ALL);
                Bukkit.getPluginManager().callEvent(click);
                require(click.isCancelled(), "read-only catalogue click not cancelled");
                require(snapshot.equals(top.getItem(10)), "catalogue item mutated");
                require(java.util.Arrays.equals(before, p.getInventory().getStorageContents()), "catalogue modified player inventory");
                previewInventories.put(p.getUniqueId(), before);
                previewItems.put(p.getUniqueId(), snapshot);
            }
            case "preview-verify" -> {
                // Mineflayer can predict a cursor item before the cancellation
                // packet arrives. Use the authoritative server inventory.
                ItemStack[] before = previewInventories.remove(p.getUniqueId());
                ItemStack original = previewItems.remove(p.getUniqueId());
                require(before != null && original != null, "preview baseline missing");
                org.bukkit.inventory.Inventory top = (org.bukkit.inventory.Inventory) call(p.getOpenInventory(), "getTopInventory");
                require(top.getSize() == 45 && original.equals(top.getItem(10)), "native click changed the catalogue");
                require(p.getItemOnCursor().getType().isAir(), "native click transferred a GUI item");
                require(java.util.Arrays.equals(before, p.getInventory().getStorageContents()), "native click changed player inventory");
            }
            case "preview-next" -> {
                org.bukkit.inventory.Inventory top = (org.bukkit.inventory.Inventory) call(p.getOpenInventory(), "getTopInventory");
                var notes=(Collection<?>)call(type("preview.PreviewCatalog"),"upcoming");
                require(top.getSize() == 45, "preview not open");
                for(Object note:notes)
                    require(!"distributed-sync".equals(call(note,"id")), "removed replication leaked into preview");
                boolean multiple=notes.size()>21;
                require((top.getItem(41).getType()==Material.ARROW)==multiple,"incorrect next page indicator");
                previewItems.put(p.getUniqueId(),top.getItem(10).clone());
                guiClick(p,41,false);
            }
            case "preview-next-check" -> {
                org.bukkit.inventory.Inventory top = (org.bukkit.inventory.Inventory) call(p.getOpenInventory(), "getTopInventory");
                boolean multiple=((Collection<?>)call(type("preview.PreviewCatalog"),"upcoming")).size()>21;
                require(previewItems.get(p.getUniqueId()).equals(top.getItem(10))!=multiple,"incorrect next page contents");
                require((top.getItem(39).getType()==Material.ARROW)==multiple,"incorrect previous page indicator");
                guiClick(p,39,false);
            }
            case "preview-prev-check" -> {
                org.bukkit.inventory.Inventory top = (org.bukkit.inventory.Inventory) call(p.getOpenInventory(), "getTopInventory");
                require(previewItems.remove(p.getUniqueId()).equals(top.getItem(10)), "previous page did not restore entries");
            }
            case "permissions" -> {
                boolean expected = p.getName().equals("E2EAlice");
                require(p.hasPermission("structory.cmd.preview") == expected, "preview permission mismatch");
            }
            case "admin-open" -> {
                require(p.performCommand("structory admin structure copper_generator"), "admin structure command rejected");
            }
            case "admin-grid" -> { guiClick(p,20,false); }
            case "admin-grid-zero" -> {
                require(guiMaterial(p,22)==Material.COPPER_BLOCK,"level zero center is not copper");
                require(guiMaterial(p,21)==Material.LIGHT_GRAY_STAINED_GLASS_PANE,"empty cell not light gray");
                guiClick(p,50,false);
            }
            case "admin-grid-one" -> {
                require(guiMaterial(p,22)==Material.COBBLED_DEEPSLATE_SLAB,"level up did not show slab");
                guiClick(p,50,false);
            }
            case "admin-grid-two" -> {
                require(guiMaterial(p,22)==Material.GRAY_STAINED_GLASS_PANE,"adjacent level not dark gray");
                guiClick(p,21,false);
            }
            case "admin-grid-painted" -> {
                require(guiMaterial(p,21)==Material.STONE,"draft cell was not painted");
                guiClick(p,21,true);
            }
            case "admin-grid-erased" -> {
                require(guiMaterial(p,21)==Material.LIGHT_GRAY_STAINED_GLASS_PANE,"draft cell was not erased");
                guiClick(p,48,false);
            }
            case "admin-grid-down" -> {
                require(guiMaterial(p,22)==Material.COBBLED_DEEPSLATE_SLAB,"level down did not restore slab");
                require(p.performCommand("structory admin structure copper_generator"), "reopen fresh draft failed");
            }
            case "admin-options" -> {guiClick(p,12,false);}
            case "admin-generator" -> {guiClick(p,11,false);}
            case "admin-output-list" -> {guiClick(p,15,false);}
            case "admin-output-editor" -> {guiClick(p,10,false);}
            case "admin-output-check" -> {
                require(guiMaterial(p,12)==Material.STONE||guiMaterial(p,12)==Material.COPPER_INGOT,"output material field missing");
                require(guiMaterial(p,13)==Material.COMPARATOR,"output amount field missing");
                p.closeInventory();
            }
            case "setup" -> setup(p);
            case "saved-item-save" -> {
                p.getInventory().clear();
                ItemStack item = new ItemStack(Material.GOLD_INGOT, 3);
                var meta = item.getItemMeta();
                require(meta != null, "missing item metadata");
                meta.setDisplayName("Structory E2E");
                meta.getPersistentDataContainer().set(new org.bukkit.NamespacedKey(structory, "e2e"),
                        org.bukkit.persistence.PersistentDataType.STRING, "persistent-value");
                @SuppressWarnings("unchecked")
                var booleanType = (org.bukkit.persistence.PersistentDataType<Byte, Boolean>)
                        call(call(type("version.Version"), "getInstance"), "persistentDataTypeBoolean");
                var trueKey = new org.bukkit.NamespacedKey(structory, "e2e_true");
                var falseKey = new org.bukkit.NamespacedKey(structory, "e2e_false");
                meta.getPersistentDataContainer().set(trueKey, booleanType, true);
                meta.getPersistentDataContainer().set(falseKey, booleanType, false);
                require(Byte.valueOf((byte) 1).equals(meta.getPersistentDataContainer().get(trueKey, org.bukkit.persistence.PersistentDataType.BYTE)),
                        "Boolean true not encoded as byte 1");
                require(Byte.valueOf((byte) 0).equals(meta.getPersistentDataContainer().get(falseKey, org.bukkit.persistence.PersistentDataType.BYTE)),
                        "Boolean false not encoded as byte 0");
                item.setItemMeta(meta);
                p.getInventory().setItemInMainHand(item);
                require(p.performCommand("structory item save e2e_saved"), "saved item command rejected");
                require(bool(call(singleton("manager.SavedItemManager"), "has", "e2e_saved")), "saved item not registered");
                p.getInventory().clear();
            }
            case "saved-item-get" -> {
                p.getInventory().clear();
                require(p.performCommand("structory item get e2e_saved"), "get command rejected");
                ItemStack item = null;
                for (ItemStack stack : p.getInventory().getStorageContents()) if (stack != null && stack.getType() == Material.GOLD_INGOT) item = stack;
                require(item != null && item.getAmount() == 3 && item.hasItemMeta(), "saved item quantity or metadata lost");
                require("persistent-value".equals(item.getItemMeta().getPersistentDataContainer().get(
                        new org.bukkit.NamespacedKey(structory, "e2e"), org.bukkit.persistence.PersistentDataType.STRING)),
                        "saved custom data lost");
                @SuppressWarnings("unchecked")
                var booleanType = (org.bukkit.persistence.PersistentDataType<Byte, Boolean>)
                        call(call(type("version.Version"), "getInstance"), "persistentDataTypeBoolean");
                var data = item.getItemMeta().getPersistentDataContainer();
                require(Boolean.TRUE.equals(data.get(new org.bukkit.NamespacedKey(structory, "e2e_true"), booleanType)),
                        "persisted Boolean true lost");
                require(Boolean.FALSE.equals(data.get(new org.bukkit.NamespacedKey(structory, "e2e_false"), booleanType)),
                        "persisted Boolean false lost");
                require(item.getItemMeta().getDisplayName().contains("Structory E2E"), "saved item title lost");
                p.getInventory().clear();
            }
            case "browser-owner" -> {
                require(p.performCommand("structory recipes " + ids.get("private") + " e2e_recipe"), "recipe browser command failed");
            }
            case "browser-denied" -> {
                // Non-OP has browser permissions only, so denial must come from privacy.
                var attachment = p.addAttachment(this);
                attachment.setPermission("structory.cmd.use", true);
                attachment.setPermission("structory.cmd.recipes", true);
                require(p.performCommand("structory recipes " + ids.get("private") + " e2e_recipe"), "recipe browser command failed");
            }
            case "race-reset" -> {
                p.getInventory().clear();
                Location c = center("physical");
                for (Entity e : c.getWorld().getNearbyEntities(c.clone().add(0.5, 1, 0.5), 2, 2, 2)) {
                    if (e instanceof Item item && item.getItemStack().getType() == Material.DIAMOND) e.remove();
                }
            }
            case "race-trigger" -> click(p, center("physical").getBlock(), false);
            case "race-result" -> {
                Player other = Bukkit.getPlayerExact("E2EBob");
                require(other != null, "second player is missing");
                require(occupied(crafting("physical")) == 0, "concurrent craft left inputs");
                require(rewards(p, "physical") + count(other, Material.DIAMOND) == 1, "concurrent players duplicated/lost reward");
                require(!bool(call(crafting("physical"), "isBusy")), "concurrent craft left altar busy");
            }
            case "deposit-apple" -> deposit(p, "physical", 0, Material.APPLE);
            case "deposit-wrong" -> deposit(p, "physical", 1, Material.STONE);
            case "wrong-craft" -> {
                require(occupied(crafting("physical")) == 2, "wrong input did not occupy two slots");
                require(count(p, Material.APPLE) == 0 && count(p, Material.STONE) == 0, "physical deposit did not debit inventory");
                click(p, center("physical").getBlock(), false);
            }
            case "wrong-result" -> {
                require(occupied(crafting("physical")) == 2, "wrong recipe consumed slots");
                require(rewards(p, "physical") == 0, "wrong recipe granted output");
                require(!bool(call(crafting("physical"), "isBusy")), "wrong recipe left altar busy");
            }
            case "deposit-correct" -> deposit(p, "physical", 1, Material.NETHER_WART);
            case "physical-craft" -> {
                require(count(p, Material.STONE) == 1, "replaced ingredient was not refunded");
                require(count(p, Material.NETHER_WART) == 0, "replacement was not debited");
                click(p, center("physical").getBlock(), false);
                click(p, center("physical").getBlock(), false);
            }
            case "physical-result" -> {
                require(occupied(crafting("physical")) == 0, "crafting inputs remain");
                int playerReward = count(p, Material.DIAMOND);
                int droppedReward = worldRewards("physical");
                require(playerReward + droppedReward == 1, "expected exactly one diamond reward; player=" + playerReward + ", world=" + droppedReward);
                require(!bool(call(crafting("physical"), "isBusy")), "physical crafting remained busy");
            }
            case "physical-replay" -> {
                click(p, center("physical").getBlock(), false);
                require(rewards(p, "physical") == 1, "empty/replayed craft changed rewards");
            }
            case "outline-start" -> {
                require(premium,"outline test is Premium only");
                outlineBlockShapes(p);
                call(type("premium.decoration.particle.OutlineRuntime"),"frame",instance("physical"),24);
                call(type("premium.decoration.particle.OutlineRuntime"),"frame",instance("virtual"),24);
            }
            case "outline-shared" -> {
                Object first=outlineFrame("physical"),second=outlineFrame("virtual");
                require(call(call(first,"placement"),"mesh")==call(call(second,"placement"),"mesh"),
                        "same geometry in different templates did not share the mesh");
                require(call(first,"samples")==call(second,"samples"),"sample sets duplicated");
                Object samples=call(first,"samples");
                for(int i=0;i<1000;i++)
                    require(call(outlineFrame("physical"),"samples")==samples,"cached frames recreated their samples");
                // Exercise the real render path on the server as well.
                Class<?> shapeType=type("premium.decoration.particle.StructoryParticle$Shape");
                Object outline=make(type("premium.decoration.particle.StructoryParticle"),
                        shapeType.getField("STRUCTURE_OUTLINE").get(null));
                call(outline,"play",make(type("premium.data.GenericContext"),instance("physical")),center("physical"));
                Block block=center("physical").getBlock();
                block.setBlockData(Bukkit.createBlockData("minecraft:stone_slab[type=top]"),false);
                call(type("premium.decoration.particle.OutlineRuntime"),"invalidateAt",block.getLocation());
            }
            case "outline-refresh" -> {
                call(type("premium.decoration.particle.OutlineRuntime"),"frame",instance("physical"),24);
            }
            case "outline-changed" -> {
                Object first=outlineFrame("physical"),second=outlineFrame("virtual");
                require(call(call(first,"placement"),"mesh")!=call(call(second,"placement"),"mesh"),
                        "changed slab did not invalidate its outline");
                Block block=center("physical").getBlock();block.setType(Material.DIAMOND_BLOCK,false);
                call(type("premium.decoration.particle.OutlineRuntime"),"invalidateAt",block.getLocation());
            }
            case "outline-restored" -> {
                Object first=outlineFrame("physical"),second=outlineFrame("virtual");
                require(call(call(first,"placement"),"mesh")==call(call(second,"placement"),"mesh"),
                        "restored layout did not reuse the existing shared mesh");
                getLogger().info("STRUCTORY OUTLINE PASS: placed shapes, cross-template interning, 1000 cached frames, invalidation and restoration");
            }
            case "license-twenty" -> {
                Object snapshot=call(type("license.LicenseService"),"snapshot");
                require(((Number)call(snapshot,"players")).intValue()==20,"expected exactly 20 online players");
                require(bool(call(type("license.LicenseService"),"premiumAllowed")),"free allowance at 20 was blocked");
                require(!"VALID".equals(String.valueOf(call(snapshot,"verification"))),"E2E must not use a paid key");
            }
            case "license-paused" -> {
                Object snapshot=call(type("license.LicenseService"),"snapshot");
                require(((Number)call(snapshot,"players")).intValue()==21,"expected exactly 21 online players");
                require(!bool(call(type("license.LicenseService"),"premiumAllowed")),"21 players did not pause Premium");
                require("NO_KEY".equals(String.valueOf(call(snapshot,"verification"))),"healthy no-key response not observed");
                Object inst=instance("copper"), storage=unwrap(call(singleton("manager.StorageManager"),"getStorage",inst,"output"));
                require(!bool(call(type("persistence.transaction.CraftingTransactionService"),"storageBlocked",ids.get("copper"))),"admitted generator cycle did not settle");
                licenseFuel=((Number)call(singleton("premium.resource.ResourceOption"),"balance",inst,"fuel")).longValue();
                licenseOutput=((Number)call(storage,"getTotalAmount")).intValue();
                licenseState=String.valueOf(call(singleton("premium.state.StructureStateOption"),"getCurrentState",inst));
                require(licenseFuel>100&&licenseOutput<30,"test requires fuel and available storage");
                require(((Number)call(type("util.RegionTickEngine"),"jobs")).intValue()==0,"premium repeating region jobs were not suspended");
                Object listeners=singleton("license.LicensedListeners");
                require(((Number)call(listeners,"active")).longValue()==0,"optional Bukkit listeners remained active");
                require(outlineListenerCount()==0,"outline handlers remained in Bukkit HandlerList");
                Object recipes=singleton("manager.RecipeManager");
                Collection<?> catalogue=(Collection<?>)call(recipes,"getRecipesSnapshot");
                Collection<?> active=(Collection<?>)call(recipes,"getAvailableRecipesSnapshot");
                licenseRecipeCount=catalogue.size();
                int expectedBasic=0;
                for(Object recipe:catalogue)if(!bool(call(recipe,"requiresPremium")))expectedBasic++;
                require(active.size()==expectedBasic,"operational recipe view did not exclude suspended recipes");
                for(Object recipe:active)require(!bool(call(recipe,"requiresPremium")),"premium recipe exposed while suspended");
                p.getInventory().clear();
                p.getInventory().setItemInMainHand(new ItemStack(Material.COAL,1));
                click(p,center("copper").getBlock(),false);
                require(count(p,Material.COAL)==1,"paused resource deposit consumed fuel");
                p.getInventory().clear();
                click(p,center("copper").getBlock(),false);
                require(count(p,Material.COPPER_INGOT)==0,"paused collection granted output");
            }
            case "license-still-paused" -> {
                Object inst=instance("copper"),storage=unwrap(call(singleton("manager.StorageManager"),"getStorage",inst,"output"));
                require(!bool(call(type("license.LicenseService"),"premiumAllowed")),"unexpected unlock");
                require(((Number)call(singleton("premium.resource.ResourceOption"),"balance",inst,"fuel")).longValue()==licenseFuel,"paused generator spent fuel");
                require(((Number)call(storage,"getTotalAmount")).intValue()==licenseOutput,"paused generator changed output");
                require(licenseState.equals(String.valueOf(call(singleton("premium.state.StructureStateOption"),"getCurrentState",inst))),"paused state changed");
                require(center("copper").getBlock().getType()==Material.BARRIER,"paused structure changed its blocks");
                require(outlineListenerCount()==0,"outline listener reappeared during suspension");
            }
            case "license-resumed" -> {
                Object inst=instance("copper"),storage=unwrap(call(singleton("manager.StorageManager"),"getStorage",inst,"output"));
                require(bool(call(type("license.LicenseService"),"premiumAllowed")),"20-player free allowance did not resume");
                int produced=((Number)call(storage,"getTotalAmount")).intValue()-licenseOutput;
                long spent=licenseFuel-((Number)call(singleton("premium.resource.ResourceOption"),"balance",inst,"fuel")).longValue();
                require(produced>0&&produced<=2&&spent==100L*produced,"resume did not preserve generation conservation, or caught up missed cycles");
                require(((Number)call(singleton("license.LicensedListeners"),"active")).longValue()==1,"optional outline listener did not resume");
                require(outlineListenerCount()>0,"Bukkit outline handlers were not reattached");
                Object recipes=singleton("manager.RecipeManager");
                require(((Collection<?>)call(recipes,"getRecipesSnapshot")).size()==licenseRecipeCount,"recipe catalogue was lost");
                require(((Collection<?>)call(recipes,"getAvailableRecipesSnapshot")).size()==licenseRecipeCount,"full operational recipe view did not resume");
                getLogger().info("STRUCTORY LICENSE PASS: 20/21 real native clients, suspended tasks and Bukkit listeners, intact recipe catalogue/fuel/storage/state, automatic resume");
            }
            case "license-fixture-offline" -> setLicenseFixture("offline");
            case "license-fixture-online" -> setLicenseFixture("online");
            case "license-offline-active" -> {
                Object snapshot=call(type("license.LicenseService"),"snapshot");
                require(((Number)call(snapshot,"players")).intValue()==21,"outage test requires 21 players");
                require("UNAVAILABLE".equals(String.valueOf(call(snapshot,"verification"))),"HTTPS 503 was not detected");
                require(bool(call(type("license.LicenseService"),"premiumAllowed")),"outage disabled Premium");
                require(outlineListenerCount()>0,"offline mode did not keep optional listeners active");
                Object recipes=singleton("manager.RecipeManager");
                require(((Collection<?>)call(recipes,"getAvailableRecipesSnapshot")).size()==licenseRecipeCount,"offline recipes missing");
            }
            case "license-online-restricted" -> {
                Object snapshot=call(type("license.LicenseService"),"snapshot");
                require(((Number)call(snapshot,"players")).intValue()==21,"recovery test requires 21 players");
                require("NO_KEY".equals(String.valueOf(call(snapshot,"verification"))),"service recovery was not detected");
                require(!bool(call(type("license.LicenseService"),"premiumAllowed")),"healthy service did not restore limit");
                require(outlineListenerCount()==0,"outline handlers did not suspend after service recovery");
                getLogger().info("STRUCTORY LICENSE OUTAGE PASS: HTTPS 503 enabled all features at 21; healthy recovery suspended without player changes");
            }
            case "fuel-empty" -> {
                Object inst = instance("copper");
                Object storage = unwrap(call(singleton("manager.StorageManager"), "getStorage", inst, "output"));
                Object resources = singleton("premium.resource.ResourceOption");
                require(((Number) call(resources, "balance", inst, "fuel")).longValue() == 0, "generator has unearned fuel");
                require(((Number) call(storage, "getTotalAmount")).intValue() == 0, "generator produced without fuel");
                require("needs-fuel".equals(call(singleton("premium.state.StructureStateOption"), "getCurrentState", inst)), "missing needs-fuel state");
            }
            case "fuel-deposit" -> {
                Object inst = instance("copper");
                p.getInventory().clear();
                p.getInventory().setItemInMainHand(new ItemStack(Material.COAL, 4));
                for (int i = 0; i < 4; i++) click(p, center("copper").getBlock(), false);
                require(count(p, Material.COAL) == 0, "fuel was not consumed exactly once per click");
                require(((Number) call(singleton("premium.resource.ResourceOption"), "balance", inst, "fuel")).longValue() == 6400, "wrong fuel credit");
                require("fueled".equals(call(singleton("premium.state.StructureStateOption"), "getCurrentState", inst)), "fuel state transition missing");
            }
            case "copper-full" -> {
                Object inst = instance("copper");
                require("output-full".equals(call(singleton("premium.state.StructureStateOption"), "getCurrentState", inst)), "full state not emitted");
                require(((Number) call(singleton("premium.resource.ResourceOption"), "balance", inst, "fuel")).longValue() > 0, "fuel balance lost");
            }
            case "copper" -> {
                Object inst = instance("copper");
                Location generatorCenter = center("copper");
                require(generatorCenter.getBlock().getType() == Material.BARRIER, "generator center must be BARRIER after destroy-layout");
                require(generatorCenter.clone().add(0, 1, 0).getBlock().getType() == Material.AIR, "generator top must be AIR");
                Object storage = unwrap(call(singleton("manager.StorageManager"), "getStorage", inst, "output"));
                require(storage != null, "generator output storage missing");
                require(((Number) call(storage, "getMaxItems")).intValue() == 30, "storage limit not parsed");
                int beforeStorage = ((Number) call(storage, "getTotalAmount")).intValue();
                require(beforeStorage > 0 && beforeStorage <= 30, "scheduled generator did not produce bounded output");
                ItemStack input = new ItemStack(Material.COPPER_INGOT, 40);
                require(((Number) call(storage, "offer", input)).intValue() == 30 - beforeStorage, "storage exceeded cap");
                require(input.getAmount() == 40, "storage modified caller item");
                require(((Number) call(storage, "offer", new ItemStack(Material.COPPER_INGOT))).intValue() == 0, "storage exceeded cap");

                // Direct collection must preserve overflow and never open a GUI.
                p.getInventory().clear();
                for (int i = 0; i < p.getInventory().getStorageContents().length; i++)
                    p.getInventory().setItem(i, new ItemStack(Material.COBBLESTONE, 64));
                p.getInventory().setItem(0, new ItemStack(Material.COPPER_INGOT, 62));
                click(p, generatorCenter.getBlock(), false);
                require(count(p, Material.COPPER_INGOT) == 64, "direct withdrawal did not fill available space");
                require(((Number) call(storage, "getTotalAmount")).intValue() == 28, "direct withdrawal lost overflow");
                p.getInventory().clear();
                click(p, generatorCenter.getBlock(), false);
                require(count(p, Material.COPPER_INGOT) == 28, "right click did not collect remaining copper");
                require(((Number) call(storage, "getTotalAmount")).intValue() == 0, "storage not emptied");
                require(p.getOpenInventory().getTopInventory().getType() == org.bukkit.event.inventory.InventoryType.CRAFTING,
                        "direct collection unexpectedly opened a GUI");

                // Exercise the alternate polymorphic output on a real world.
                Object drop = make(type("premium.generator.output.DropOutput"));
                require(((Number) call(drop, "emit", inst, new ItemStack(Material.COPPER_INGOT, 3))).intValue() == 3,
                        "drop output rejected a valid stack");
                int dropped = generatorCenter.getWorld().getNearbyEntities(generatorCenter.clone().add(0.5, 1, 0.5), 2, 2, 2)
                        .stream().filter(e -> e instanceof org.bukkit.entity.Item)
                        .map(e -> (org.bukkit.entity.Item) e)
                        .filter(e -> e.getItemStack().getType() == Material.COPPER_INGOT)
                        .mapToInt(e -> e.getItemStack().getAmount()).sum();
                require(dropped == 3, "drop output did not spawn actual world items");
                generatorCenter.getWorld().getNearbyEntities(generatorCenter.clone().add(0.5, 1, 0.5), 2, 2, 2)
                        .stream().filter(e -> e instanceof org.bukkit.entity.Item
                                && ((org.bukkit.entity.Item) e).getItemStack().getType() == Material.COPPER_INGOT)
                        .forEach(Entity::remove);
                require(((Number) call(storage, "offer", new ItemStack(Material.COPPER_INGOT, 30))).intValue() == 30,
                        "could not refill output for restart test");
                Map<?, ?> models = (Map<?, ?>) call(singleton("premium.blockdisplay.option.BlockDisplayOption"), "getCustomBlockInstances");
                Object values = models.get(inst);
                require(values instanceof Collection<?> && ((Collection<?>) values).size() == 1, "expected one generator model root");
                Object model = ((Collection<?>) values).iterator().next();
                Entity entity = (Entity) call(model, "getEntity");
                require(entity != null && entity.isValid() && hasDisplay(entity), "generator has no live display entity");
                long roots = entity.getWorld().getNearbyEntities(entity.getLocation(), 1.5, 1.5, 1.5).stream()
                        .filter(e -> e instanceof Display && e.getVehicle() == null && e.isValid()).count();
                require(roots == 1, "expected exactly one actual display root, found " + roots);
            }
            case "storage-crash" -> {
                require(premium, "storage crash test is Premium only");
                Object inst = instance("copper");
                Object storage = unwrap(call(singleton("manager.StorageManager"), "getStorage", inst, "output"));
                require(((Number) call(storage, "getTotalAmount")).intValue() == 30, "storage must be funded before crash");
                p.getInventory().clear();
                p.saveData();
                // This observer is private in production. Only the test harness
                // in its isolated JVM installs a forced-termination checkpoint.
                var checkpoint = type("persistence.transaction.CraftingTransactionService").getDeclaredField("checkpointObserver");
                checkpoint.setAccessible(true);
                checkpoint.set(null, (java.util.function.Consumer<String>) stageName -> {
                    if ("storage-debited".equals(stageName)) {
                        System.out.println("STRUCTORY_E2E CRASH storage-debited");
                        System.out.flush();
                        Runtime.getRuntime().halt(75);
                    }
                });
                click(p, center("copper").getBlock(), false);
                throw new AssertionError("storage transaction did not reach forced crash checkpoint");
            }
            case "storage-recovery" -> {
                Object inst = instance("copper");
                Object storage = unwrap(call(singleton("manager.StorageManager"), "getStorage", inst, "output"));
                require(((Number) call(storage, "getTotalAmount")).intValue() == 0, "source debit was not persisted or generator replayed");
                require(count(p, Material.COPPER_INGOT) == 0, "unexpected reward after crash");
                require(bool(call(type("persistence.transaction.CraftingTransactionService"), "storageBlocked", ids.get("copper"))),
                        "interrupted transfer did not block the source");
                require(Files.isRegularFile(structory.getDataFolder().toPath().resolve("inventory-transactions")
                        .resolve(p.getUniqueId() + ".pending")), "interrupted transfer journal missing");
                click(p, center("copper").getBlock(), false);
                require(count(p, Material.COPPER_INGOT) == 0, "interrupted withdrawal replayed");
                require(((Number) call(storage, "getTotalAmount")).intValue() == 0, "blocked source changed");
            }
            case "privacy-owner", "privacy-denied" -> {
                Object inst = instance("private");
                Object privacy = call(singleton("premium.privacy.option.PrivacyOption"), "getPrivacy", inst);
                Object event = make(type("event.PlayerInteractStructureEvent"), inst, p);
                require(bool(call(privacy, "canAccess", event)) == stage.equals("privacy-owner"), "private altar authorization mismatch");
            }
            case "virtual-stage" -> {
                p.getInventory().clear();
                p.getInventory().setItem(0, new ItemStack(Material.APPLE));
                p.getInventory().setItem(1, new ItemStack(Material.NETHER_WART));
                p.getInventory().setHeldItemSlot(0);
                click(p, slot("virtual", 0), false);
            }
            case "virtual-stage-second" -> {
                require(count(p, Material.APPLE) == 1, "virtual preview consumed apple");
                p.getInventory().setHeldItemSlot(1);
                click(p, slot("virtual", 1), false);
            }
            case "virtual-isolation" -> {
                Object session = call(crafting("virtual"), "getVirtualSession", p);
                for (Object s : slots(session).values()) require(unwrap(call(s, "get")) == null, "another player's virtual slots leaked");
            }
            case "virtual-commit" -> {
                Object c = crafting("virtual");
                Object session = call(c, "getVirtualSession", p);
                require(count(p, Material.APPLE) == 1 && count(p, Material.NETHER_WART) == 1, "preview debited inputs");
                require(slots(session).values().stream().filter(s -> {
                    try { return unwrap(call(s, "get")) != null; } catch (Exception ex) { throw new RuntimeException(ex); }
                }).count() == 2, "personal session does not contain two snapshots");
                require(bool(call(c, "tryCraftVirtual", p, session, "interact")), "virtual commit refused funded recipe");
                require(count(p, Material.APPLE) == 0 && count(p, Material.NETHER_WART) == 0 && count(p, Material.DIAMOND) == 1,
                        "virtual commit did not atomically debit and reward");
                require(!bool(call(c, "tryCraftVirtual", p, session, "interact")), "stale session replay succeeded");
                require(worldRewards("virtual") == 0, "virtual crafting spawned world reward");
            }
            case "auto-commit" -> {
                Object c = crafting("virtual");
                p.getInventory().clear();
                p.getInventory().setItem(0, new ItemStack(Material.APPLE, 2));
                p.getInventory().setItem(1, new ItemStack(Material.NETHER_WART, 2));
                Object authorization = call(c, "issueAutoCraftAuthorization", p);
                require(authorization != null, "auto authorization missing");
                require(bool(call(c, "tryAutoCraft", p, recipe("e2e_recipe"), authorization)), "funded auto craft failed");
                require(count(p, Material.APPLE) == 1 && count(p, Material.NETHER_WART) == 1 && count(p, Material.DIAMOND) == 1,
                        "auto crafting consumed/rewarded wrong amounts");
                require(!bool(call(c, "tryAutoCraft", p, recipe("e2e_recipe"), authorization)), "auto authorization replay succeeded");
                require(worldRewards("virtual") == 0, "auto crafting spawned world reward");
            }
            case "auto-full" -> {
                Object c = crafting("virtual");
                p.getInventory().clear();
                for (int i = 0; i < p.getInventory().getStorageContents().length; i++)
                    p.getInventory().setItem(i, new ItemStack(Material.COBBLESTONE, 64));
                p.getInventory().setItem(0, new ItemStack(Material.APPLE, 64));
                p.getInventory().setItem(1, new ItemStack(Material.NETHER_WART, 64));
                Object token = call(c, "issueAutoCraftAuthorization", p);
                require(token != null, "auto authorization missing");
                require(!bool(call(c, "tryAutoCraft", p, recipe("e2e_recipe"), token)), "auto craft accepted full inventory");
                require(count(p, Material.APPLE) == 64 && count(p, Material.NETHER_WART) == 64 && count(p, Material.DIAMOND) == 0,
                        "failed transaction mutated inventory");
                p.getInventory().clear();
            }
            case "logout-stage" -> {
                Object c = crafting("virtual");
                Object session = call(c, "getVirtualSession", p);
                oldSessions.put(p.getUniqueId(), session);
                Object s = slots(session).values().iterator().next();
                call(s, "setItem", new ItemStack(Material.APPLE));
                call(s, "showTo", p);
            }
            case "logout-result" -> {
                Object old = oldSessions.remove(p.getUniqueId());
                require(old != null && bool(call(old, "isClosed")), "disconnect did not close the old session");
                Object fresh = call(crafting("virtual"), "getVirtualSession", p);
                require(fresh != old, "rejoined player reused stale session");
                for (Object s : slots(fresh).values()) require(unwrap(call(s, "get")) == null, "stale item preview survived reconnect");
            }
            case "restart" -> {
                require(ids.containsKey("physical"), "test instance IDs not persisted");
                require(instance("physical") != null, "physical instance lost");
                require(crafting("physical") != null, "physical crafting runtime not restored");
                if (premium) {
                    require(instance("virtual") != null && bool(call(crafting("virtual"), "isVirtual")), "virtual instance lost");
                    Object generator = instance("copper");
                    require(generator != null, "generator instance lost");
                    Object storage = unwrap(call(singleton("manager.StorageManager"), "getStorage", generator, "output"));
                    require(storage != null && ((Number) call(storage, "getTotalAmount")).intValue() == 30,
                            "generator output lost after restart");
                    require(((Number) call(singleton("premium.resource.ResourceOption"), "balance", generator, "fuel")).longValue() > 0, "fuel not persisted");
                    require(instance("private") != null, "private instance lost");
                }
            }
            case "stress-start" -> stressStart(p);
            case "stress-check" -> stressCheck(p);
            case "region" -> {
                boolean folia = Boolean.TRUE.equals(call(type("util.SchedulerUtil"), "isFolia"));
                require(folia == "folia".equals(System.getProperty("structory.e2e.platform")), "scheduler selected wrong platform");
                if (folia) {
                    Method method = Bukkit.class.getMethod("isOwnedByCurrentRegion", Location.class);
                    require(Boolean.TRUE.equals(method.invoke(null, p.getLocation())), "not on player's owning region");
                }
                // Access a real block and inventory on the current region.
                require(p.getLocation().getBlock().getType() != null && p.getInventory().getSize() > 0, "region access failed");
            }
            default -> {
                if (stage.startsWith("crash-")) crashAt(p,stage.substring(6));
                else if (stage.startsWith("recover-")) verifyCrash(p,stage.substring(8));
                else throw new IllegalArgumentException("Unknown test " + stage);
            }
        }
    }

    private void awaitLicenseTwenty(Player p,String stage,int retries) throws Exception {
        Object snapshot=call(type("license.LicenseService"),"snapshot");
        int observed=((Number)call(snapshot,"players")).intValue();
        int actual=Bukkit.getOnlinePlayers().size();
        if(observed==20&&actual==20){
            run(p,stage);reply(p,stage,true,"");return;
        }
        // Client socket closure and server PlayerQuitEvent are not synchronous.
        require(retries<60,"expected 20 players; Bukkit="+actual+", entitlement="+observed);
        call(type("util.SchedulerUtil"),"entityLater",p,(Runnable)()->{
            try{awaitLicenseTwenty(p,stage,retries+1);}
            catch(Throwable ex){fail(p,stage,ex);}
        },10L);
    }

    private void copperWhenIdle(Player p,String stage,int retries) throws Exception {
        if(premium && bool(call(type("persistence.transaction.CraftingTransactionService"),"storageBlocked",ids.get("copper")))){
            require(retries<100,"generator remained busy or recovery-locked");
            call(type("util.SchedulerUtil"),"entityLater",p,(Runnable)()->{
                try {copperWhenIdle(p,stage,retries+1);}
                catch(Throwable ex){fail(p,stage,ex);}
            },1L);
            return;
        }
        run(p,stage);reply(p,stage,true,"");
    }

    private void stressStart(Player player) throws Exception {
        require(premium&&stressInstances.isEmpty(),"invalid stress start");
        Object template=structure("e2e_stress");
        require(template!=null,"missing stress fixture");
        Object persistence=singleton("persistence.StructureInstancePersistence");
        stressFailedBefore=((Number)call(call(persistence,"snapshot"),"getFailed")).longValue();
        Location pos=player.getLocation();
        int baseX=(pos.getBlockX()>>4)<<4, baseZ=(pos.getBlockZ()>>4)<<4;
        int y=Math.min(pos.getWorld().getMaxHeight()-2,pos.getBlockY()+18);
        Object manager=singleton("manager.StructureInstanceManager");
        // Test-only construction uses the real validator/create lifecycle but
        // does not impose player spacing on the tightly packed load fixture.
        for(int i=0;i<120;i++){
            Location loc=new Location(pos.getWorld(),baseX+2+i%12,y,baseZ+2+i/12);
            loc.getBlock().setType(Material.REDSTONE_BLOCK,false);
            var validator=make(type("structure.validator.StructureValidator"),template,loc);
            call(validator,"check");
            require(bool(call(validator,"isValid")),"stress layout rejected");
            var event=new PlayerInteractEvent(player,Action.RIGHT_CLICK_BLOCK,null,loc.getBlock(),BlockFace.UP,EquipmentSlot.HAND);
            require(bool(call(validator,"executeDefault",event)),"stress instance creation failed");
            Object instance=find(template,loc);
            require(instance!=null,"stress instance missing");
            stressInstances.add(instance);
        }
        stressTickIntervals.clear();stressLastTick=System.nanoTime();
        stressProbe=call(type("util.SchedulerUtil"),"regionRepeating",pos,(Runnable)()->{
            long now=System.nanoTime();
            stressTickIntervals.add(now-stressLastTick);stressLastTick=now;
        },1L,1L);
    }

    private void stressCheck(Player player) throws Exception {
        require(stressInstances.size()==120,"stress fixture count mismatch");
        if(stressProbe!=null)call(stressProbe,"cancel");
        Object resources=singleton("premium.resource.ResourceOption");
        Object manager=singleton("manager.StructureInstanceManager");
        Object persistence=singleton("persistence.StructureInstancePersistence");
        int total=0;
        for(Object instance:stressInstances){
            Object storage=unwrap(call(singleton("manager.StorageManager"),"getStorage",instance,"output"));
            require(storage!=null,"stress output missing");
            int amount=((Number)call(storage,"getTotalAmount")).intValue();
            long fuel=((Number)call(resources,"balance",instance,"charge")).longValue();
            require(amount==3 && fuel==0,"stress generator failed conservation: output="+amount+", fuel="+fuel);
            total+=amount;
            UUID uuid=(UUID)call(call(instance,"getData"),"getUUID");
            require(!bool(call(type("persistence.transaction.CraftingTransactionService"),"storageBlocked",uuid)),"stress source remained locked");
        }
        require(((Number)call(call(persistence,"snapshot"),"getFailed")).longValue()==stressFailedBefore,"persistence failures under load");
        require(stressTickIntervals.size()>=20,"not enough live tick samples");
        stressTickIntervals.sort(Long::compareTo);
        double p95=stressTickIntervals.get((int)(stressTickIntervals.size()*0.95))/1_000_000.0;
        double max=stressTickIntervals.get(stressTickIntervals.size()-1)/1_000_000.0;
        getLogger().info(String.format(java.util.Locale.ROOT,
                "STRUCTORY LIVE LOAD generators=120 output=%d tick_samples=%d tick_interval_p95_ms=%.2f max_ms=%.2f",
                total,stressTickIntervals.size(),p95,max));
        // A broad responsiveness gate catches severe tick stalls; report
        // raw samples for hardware-specific performance evaluation.
        require(p95<250.0,"stress tick interval p95 exceeded 250ms: "+p95);
        for(Object instance:stressInstances){
            Location loc=(Location)call(call(instance,"getData"),"getCenter");
            call(manager,"delete",instance);
            loc.getBlock().setType(Material.AIR,false);
        }
        stressInstances.clear();stressTickIntervals.clear();
    }

    private Object outlineFrame(String id) throws Exception {
        Object frame=call(type("premium.decoration.particle.OutlineRuntime"),"frame",instance(id),24);
        require(frame!=null,"outline frame not ready for "+id);
        require(((Number)call(call(frame,"samples"),"size")).intValue()>0,"outline samples empty for "+id);
        return frame;
    }
    private java.util.List<?> outlineBoxes(Block b) throws Exception {
        return (java.util.List<?>)call(type("premium.decoration.particle.OutlineRuntime"),"readBlockShape",b,0,0,0);
    }
    private int outlineBound(java.util.List<?> boxes,String property,boolean min) throws Exception {
        require(!boxes.isEmpty(),"missing placed block shape");
        int result=min?Integer.MAX_VALUE:Integer.MIN_VALUE;
        for(Object b:boxes){
            int value=((Number)call(b,property)).intValue();
            result=min?Math.min(result,value):Math.max(result,value);
        }
        return result;
    }
    private void outlineBlockShapes(Player p) throws Exception {
        Location loc=center("physical").clone().add(0,8,0);
        Block block=loc.getBlock();
        org.bukkit.block.data.BlockData previous=block.getBlockData();
        final int U=4096;
        try{
            block.setBlockData(Bukkit.createBlockData("minecraft:stone_slab[type=bottom]"),false);
            var bottom=outlineBoxes(block);
            require(outlineBound(bottom,"y0",true)==0&&outlineBound(bottom,"y1",false)==U/2,"bottom slab height mismatch");
            block.setBlockData(Bukkit.createBlockData("minecraft:stone_slab[type=top]"),false);
            var top=outlineBoxes(block);
            require(outlineBound(top,"y0",true)==U/2&&outlineBound(top,"y1",false)==U,"top slab height mismatch");
            block.setBlockData(Bukkit.createBlockData("minecraft:stone_brick_stairs[facing=north,half=bottom,shape=straight]"),false);
            var north=outlineBoxes(block);
            require(north.size()>1&&outlineBound(north,"x0",true)==0&&outlineBound(north,"x1",false)==U,
                    "stairs flattened or not block-local");
            block.setBlockData(Bukkit.createBlockData("minecraft:stone_brick_stairs[facing=east,half=bottom,shape=straight]"),false);
            require(!new java.util.HashSet<>(north).equals(new java.util.HashSet<>(outlineBoxes(block))),"stairs facing ignored");
            block.setBlockData(Bukkit.createBlockData("minecraft:stone_brick_stairs[facing=east,half=bottom,shape=outer_left]"),false);
            var corner=outlineBoxes(block);
            require(!corner.equals(north)&&corner.size()>1,"corner stair lost its voxel shape");
            block.setBlockData(Bukkit.createBlockData("minecraft:lightning_rod[facing=up]"),false);
            var vertical=outlineBoxes(block);
            require(outlineBound(vertical,"x1",false)-outlineBound(vertical,"x0",true)<U
                    &&outlineBound(vertical,"y1",false)-outlineBound(vertical,"y0",true)==U,"vertical lightning rod is not thin");
            block.setBlockData(Bukkit.createBlockData("minecraft:lightning_rod[facing=east]"),false);
            var horizontal=outlineBoxes(block);
            require(outlineBound(horizontal,"x1",false)-outlineBound(horizontal,"x0",true)==U
                    &&outlineBound(horizontal,"y1",false)-outlineBound(horizontal,"y0",true)<U,"horizontal lightning rod facing ignored");
            Material chain=Material.matchMaterial("IRON_CHAIN");if(chain==null)chain=Material.matchMaterial("CHAIN");
            require(chain!=null,"chain material missing");
            var chainData=(org.bukkit.block.data.Orientable)chain.createBlockData();
            chainData.setAxis(org.bukkit.Axis.Y);block.setBlockData(chainData,false);
            var chainY=outlineBoxes(block);
            require(outlineBound(chainY,"x1",false)-outlineBound(chainY,"x0",true)<U,"chain rendered as full cube");
            chainData.setAxis(org.bukkit.Axis.X);block.setBlockData(chainData,false);
            var chainX=outlineBoxes(block);
            require(outlineBound(chainX,"x1",false)-outlineBound(chainX,"x0",true)==U
                    &&outlineBound(chainX,"y1",false)-outlineBound(chainX,"y0",true)<U,"chain axis ignored");
            block.setBlockData(Bukkit.createBlockData("minecraft:oak_fence[north=true,east=false,south=false,west=false]"),false);
            var fence=outlineBoxes(block);
            require(outlineBound(fence,"z0",true)==0&&outlineBound(fence,"z1",false)<U,"fence connection ignored");
            block.setType(Material.AIR,false);require(outlineBoxes(block).isEmpty(),"air rendered");
            block.setType(Material.BARRIER,false);require(outlineBoxes(block).isEmpty(),"barrier rendered");
        }finally{block.setBlockData(previous,false);}
    }

    private void crashAt(Player p, String checkpointName) throws Exception {
        require(premium, "crash boundary is Premium only");
        require(java.util.Set.of("craft-intent","craft-saved","resource-intent","resource-saved",
                "storage-intent","storage-saved").contains(checkpointName), "unknown crash checkpoint");
        Properties expected = new Properties();
        expected.setProperty("checkpoint", checkpointName);
        p.getInventory().clear();
        if (checkpointName.startsWith("craft-")) {
            p.getInventory().setItem(0,new ItemStack(Material.APPLE));
            p.getInventory().setItem(1,new ItemStack(Material.NETHER_WART));
        } else {
            Object inst = instance("copper");
            Object resources = singleton("premium.resource.ResourceOption");
            Object storage = unwrap(call(singleton("manager.StorageManager"), "getStorage", inst, "output"));
            long fuel = ((Number)call(resources,"balance",inst,"fuel")).longValue();
            if (checkpointName.startsWith("resource-")) {
                require(((Number)call(storage,"getTotalAmount")).intValue()==30,"resource test needs full storage");
                require(fuel+1600<=((Number)call(resources,"capacity",inst,"fuel")).longValue(),"resource capacity too low");
                p.getInventory().setItemInMainHand(new ItemStack(Material.COAL));
                expected.setProperty("fuel",Long.toString(fuel));
            } else {
                require(((Number)call(storage,"getTotalAmount")).intValue()==30,"storage must be funded");
                // Stop production so storage-saved recovery can assert the exact
                // source snapshot even after the player reconnects.
                require(bool(call(resources,"compareAndSet",inst,"fuel",fuel,0L)),"could not pause test generator");
                call(singleton("persistence.StructureInstancePersistence"),"saveCritical",inst);
            }
        }
        try(var out=Files.newOutputStream(getDataFolder().toPath().resolve("crash-expected.properties"))){
            expected.store(out,"isolated crash checkpoint fixture");
        }
        p.saveData();
        var checkpoint=type("persistence.transaction.CraftingTransactionService").getDeclaredField("checkpointObserver");
        checkpoint.setAccessible(true);
        checkpoint.set(null,(java.util.function.Consumer<String>)name->{
            if(checkpointName.equals(name)){
                System.out.println("STRUCTORY_E2E CRASH "+name);
                System.out.flush();
                Runtime.getRuntime().halt(75);
            }
        });
        if(checkpointName.startsWith("craft-")){
            Object c=crafting("virtual");
            Object token=call(c,"issueAutoCraftAuthorization",p);
            require(token!=null,"missing auto authorization before crash");
            call(c,"tryAutoCraft",p,recipe("e2e_recipe"),token);
        } else click(p,center("copper").getBlock(),false);
        throw new AssertionError("Transaction never reached checkpoint "+checkpointName);
    }

    private void verifyCrash(Player p,String checkpointName) throws Exception {
        Properties expected=new Properties();
        try(var in=Files.newInputStream(getDataFolder().toPath().resolve("crash-expected.properties"))){expected.load(in);}
        require(checkpointName.equals(expected.getProperty("checkpoint")),"wrong recovery fixture");
        boolean committed=checkpointName.endsWith("-saved");
        Path journalDir=structory.getDataFolder().toPath().resolve("inventory-transactions");
        require(!Files.exists(journalDir.resolve(p.getUniqueId()+".pending")),"consistent journal not resolved");
        require(Files.isRegularFile(journalDir.resolve(p.getUniqueId()+(committed?".observed-after.last":".observed-before.last"))),
                "matching before/after record not classified");
        if(checkpointName.startsWith("craft-")){
            require(count(p,Material.APPLE)==(committed?0:1)&&count(p,Material.NETHER_WART)==(committed?0:1)
                    &&count(p,Material.DIAMOND)==(committed?1:0),"craft recovery changed inventory or replayed reward");
        } else {
            Object inst=instance("copper");
            Object resources=singleton("premium.resource.ResourceOption");
            Object storage=unwrap(call(singleton("manager.StorageManager"),"getStorage",inst,"output"));
            require(!bool(call(type("persistence.transaction.CraftingTransactionService"),"storageBlocked",ids.get("copper"))),
                    "consistent source left locked");
            if(checkpointName.startsWith("resource-")){
                require(count(p,Material.COAL)==(committed?0:1),"resource recovery consumed/refunded fuel incorrectly");
                require(((Number)call(resources,"balance",inst,"fuel")).longValue()==Long.parseLong(expected.getProperty("fuel"))+(committed?1600:0),
                        "resource recovery changed balance");
            } else {
                require(count(p,Material.COPPER_INGOT)==(committed?30:0),"storage recovery replayed or lost reward");
                require(((Number)call(storage,"getTotalAmount")).intValue()==(committed?0:30),"storage recovery source mismatch");
                if(committed){
                    // Restore fixture for the existing ambiguous source-debited crash.
                    require(((Number)call(storage,"offer",new ItemStack(Material.COPPER_INGOT,30))).intValue()==30,"fixture refill failed");
                    require(bool(call(resources,"compareAndSet",inst,"fuel",0L,6400L)),"fixture fuel refill failed");
                    call(singleton("persistence.StructureInstancePersistence"),"saveCritical",inst);
                }
            }
        }
    }

    private Material guiMaterial(Player player,int slot) throws Exception {
        org.bukkit.inventory.Inventory top=(org.bukkit.inventory.Inventory) call(player.getOpenInventory(),"getTopInventory");
        require(top.getSize()==54,"expected admin 54 slot view, got "+top.getSize());
        ItemStack item=top.getItem(slot);return item==null?Material.AIR:item.getType();
    }
    private void guiClick(Player player,int slot,boolean right) throws Exception {
        Object view=player.getOpenInventory();
        var click=(org.bukkit.event.inventory.InventoryClickEvent) make(org.bukkit.event.inventory.InventoryClickEvent.class,view,
                org.bukkit.event.inventory.InventoryType.SlotType.CONTAINER,slot,
                right?org.bukkit.event.inventory.ClickType.RIGHT:org.bukkit.event.inventory.ClickType.LEFT,
                right?org.bukkit.event.inventory.InventoryAction.PICKUP_HALF:org.bukkit.event.inventory.InventoryAction.PICKUP_ALL);
        Bukkit.getPluginManager().callEvent(click);
        require(click.isCancelled(),"editor click was not cancelled at "+slot);
    }

    private void setup(Player p) throws Exception {
        require(ids.isEmpty(), "setup must run on a new world");
        p.setGameMode(GameMode.SURVIVAL);
        p.getInventory().clear();
        Location pos = p.getLocation();
        int baseX = (pos.getBlockX() >> 4) << 4, baseZ = (pos.getBlockZ() >> 4) << 4;
        int y = Math.max(pos.getWorld().getMinHeight() + 5, pos.getBlockY() + 1);
        Location phys = new Location(pos.getWorld(), baseX + 5, y, baseZ + 5);
        // Same chunk: no cross-region writes from the player's event thread.
        for (int dx = 2; dx <= 13; dx++) for (int dz = 2; dz <= 13; dz++) {
            Location floor = new Location(pos.getWorld(), baseX + dx, y - 1, baseZ + dz);
            floor.getBlock().setType(Material.STONE, false);
            floor.clone().add(0, 1, 0).getBlock().setType(Material.AIR, false);
            floor.clone().add(0, 2, 0).getBlock().setType(Material.AIR, false);
            floor.clone().add(0, 3, 0).getBlock().setType(Material.AIR, false);
        }
        create(p, "physical", "e2e_physical", phys, Material.DIAMOND_BLOCK, false);
        if (premium) {
            create(p, "virtual", "e2e_virtual", phys.clone().add(5, 0, 5), Material.EMERALD_BLOCK, false);
            create(p, "private", "e2e_private", phys.clone().add(0, 0, 5), Material.IRON_BLOCK, false);
            create(p, "copper", "copper_generator", phys.clone().add(5, 0, 0), Material.COPPER_BLOCK, true);
        }
        Properties saved = new Properties();
        ids.forEach((key, id) -> saved.setProperty(key, id.toString()));
        try (var out = Files.newOutputStream(state)) { saved.store(out, "CI-only instance IDs"); }
    }

    private void create(Player p, String id, String key, Location loc, Material material, boolean copper) throws Exception {
        loc.getBlock().setType(material, false);
        Object template = structure(key);
        require(template != null, "missing structure " + key);
        Object layout = call(template, "getLayout");
        require(!bool(call(call(layout, "check", loc, false), "isValid")), "incomplete layout accepted for " + key);
        click(p, loc.getBlock(), true);
        require(find(template, loc) == null, "invalid structure created");
        if (copper) loc.clone().add(0, 1, 0).getBlock().setType(Material.COBBLED_DEEPSLATE_SLAB, false);
        else {
            loc.clone().add(-1, 0, 0).getBlock().setType(Material.STONE, false);
            loc.clone().add(1, 0, 0).getBlock().setType(Material.STONE, false);
        }
        require(bool(call(call(layout, "check", loc, false), "isValid")), "valid layout rejected for " + key);
        click(p, loc.getBlock(), true);
        Object inst = find(template, loc);
        require(inst != null, "actual interact event did not create " + key);
        ids.put(id, (UUID) call(call(inst, "getData"), "getUUID"));
    }

    private Object find(Object template, Location loc) throws Exception {
        Predicate<Object> filter = x -> {
            try {
                Object d = call(x, "getData");
                return call(d, "getStructure") == template
                        && ((Location) call(d, "getCenter")).distance(loc) < 1;
            } catch (Exception ex) { throw new RuntimeException(ex); }
        };
        Collection<?> all = (Collection<?>) call(singleton("manager.StructureInstanceManager"), "getFiltered", filter);
        return all.stream().findFirst().orElse(null);
    }

    private void go(Player p, String stage, String key) throws Exception {
        Location target;
        if (key.equals("far")) target = p.getLocation().clone().add(512, 0, 512);
        else target = center(key).clone().add(0.5, 1.0, 2.5);
        if (bool(call(type("util.SchedulerUtil"), "isFolia"))) {
            @SuppressWarnings("unchecked")
            CompletableFuture<Boolean> teleported = (CompletableFuture<Boolean>) call(p, "teleportAsync", target);
            teleported.whenComplete((ok, error) -> {
                try {
                    call(type("util.SchedulerUtil"), "entity", p, (Runnable) () -> {
                        if (error != null || !Boolean.TRUE.equals(ok)) fail(p, stage, new IllegalStateException("teleport failed", error));
                        else reply(p, stage, true, "");
                    });
                } catch (Exception ex) { fail(p, stage, ex); }
            });
        } else {
            require(p.teleport(target), "teleport rejected");
            reply(p, stage, true, "");
        }
    }

    private void deposit(Player p, String altar, int index, Material material) throws Exception {
        p.getInventory().setItemInMainHand(new ItemStack(material));
        click(p, slot(altar, index), false);
    }

    private Block slot(String altar, int index) throws Exception {
        Object s = unwrap(call(crafting(altar), "getRecipeSlot", index));
        require(s != null, "recipe slot " + index + " missing");
        return ((Location) call(s, "getSlotLocation")).getBlock();
    }

    private void click(Player p, Block block, boolean sneaking) {
        p.setSneaking(sneaking);
        try {
            ItemStack hand = p.getInventory().getItemInMainHand();
            PlayerInteractEvent event = new PlayerInteractEvent(p, Action.RIGHT_CLICK_BLOCK,
                    hand.getType().isAir() ? null : hand, block, BlockFace.UP, EquipmentSlot.HAND);
            event.setUseInteractedBlock(Event.Result.DEFAULT);
            event.setUseItemInHand(Event.Result.DEFAULT);
            Bukkit.getPluginManager().callEvent(event);
        } finally { p.setSneaking(false); }
    }

    private Object structure(String name) throws Exception { return call(singleton("manager.StructureManager"), "getStructureByName", name); }
    private Object recipe(String name) throws Exception { return unwrap(call(singleton("manager.RecipeManager"), "getRecipe", name)); }
    private Object instance(String key) throws Exception {
        UUID id = ids.get(key);
        require(id != null, "missing fixture ID " + key);
        Object value = unwrap(call(singleton("manager.StructureInstanceManager"), "get", id));
        require(value != null, "instance not registered: " + key);
        return value;
    }
    private Location center(String key) throws Exception { return (Location) call(call(instance(key), "getData"), "getCenter"); }
    private Object crafting(String key) throws Exception {
        Object c = unwrap(call(singleton("crafting.option.CraftingOption"), "getCrafting", instance(key)));
        require(c != null, "crafting state missing for " + key);
        return c;
    }
    private int occupied(Object c) throws Exception {
        Object v = call(c, "getNonEmptyRecipeSlots");
        return v instanceof Number ? ((Number) v).intValue() : ((Collection<?>) v).size();
    }
    private Map<?, ?> slots(Object session) throws Exception { return (Map<?, ?>) call(session, "getRecipeSlots"); }
    private int count(Player p, Material m) {
        int n = 0;
        for (ItemStack item : p.getInventory().getStorageContents()) if (item != null && item.getType() == m) n += item.getAmount();
        return n;
    }
    private int worldRewards(String key) throws Exception {
        int n = 0;
        Location c = center(key);
        for (Entity e : c.getWorld().getNearbyEntities(c.clone().add(0.5, 1, 0.5), 2, 2, 2)) {
            if (e instanceof Item item && item.getItemStack().getType() == Material.DIAMOND) n += item.getItemStack().getAmount();
        }
        return n;
    }
    private int rewards(Player p, String key) throws Exception { return count(p, Material.DIAMOND) + worldRewards(key); }
    private boolean hasDisplay(Entity e) {
        if (e instanceof Display) return true;
        for (Entity child : e.getPassengers()) if (hasDisplay(child)) return true;
        return false;
    }
    private Class<?> type(String name) throws Exception { return Class.forName(ROOT + name, true, structory.getClass().getClassLoader()); }
    private Object singleton(String name) throws Exception { return call(type(name), "getInstance"); }
    private static Object unwrap(Object value) { return value instanceof Optional<?> o ? o.orElse(null) : value; }
    private static boolean bool(Object value) { return Boolean.TRUE.equals(value); }
    private static void require(boolean condition, String reason) { if (!condition) throw new AssertionError(reason); }

    private static Object call(Object target, String name, Object... args) throws Exception {
        Class<?> clazz = target instanceof Class<?> c ? c : target.getClass();
        boolean staticCall = target instanceof Class<?>;
        for (Method m : clazz.getMethods()) {
            if (m.getName().equals(name) && Modifier.isStatic(m.getModifiers()) == staticCall && matches(m.getParameterTypes(), args)) {
                m.setAccessible(true);
                return m.invoke(staticCall ? null : target, args);
            }
        }
        throw new NoSuchMethodException(clazz.getName() + "." + name);
    }
    private static Object make(Class<?> clazz, Object... args) throws Exception {
        for (Constructor<?> c : clazz.getConstructors()) if (matches(c.getParameterTypes(), args)) return c.newInstance(args);
        throw new NoSuchMethodException(clazz.getName() + " constructor");
    }
    private static boolean matches(Class<?>[] parameters, Object[] args) {
        if (parameters.length != args.length) return false;
        for (int i = 0; i < args.length; i++) {
            Class<?> p = parameters[i];
            if (p == boolean.class) p = Boolean.class;
            else if (p == int.class) p = Integer.class;
            else if (p == long.class) p = Long.class;
            if (args[i] == null ? parameters[i].isPrimitive() : !p.isInstance(args[i])) return false;
        }
        return true;
    }
    private void reply(Player p, String stage, boolean ok, String detail) {
        String result = "STRUCTORY_E2E " + (ok ? "PASS " : "FAIL ") + stage + (detail.isEmpty() ? "" : " " + detail);
        getLogger().info(result);
        p.sendMessage(result);
    }
    private void fail(Player p, String stage, Throwable error) {
        getLogger().log(java.util.logging.Level.SEVERE, "Failure in " + stage, error);
        reply(p, stage, false, error.toString());
    }
}
