/*
 * Decompiled with CFR 0.152.
 */
package bms.crates;

import dev.lone.itemsadder.api.CustomStack;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import net.advancedplugins.ae.api.AEAPI;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;
import su.nightexpress.excellentcrates.api.reward.event.RewardGrantedEvent;

public final class BMSCrateMilestones
extends JavaPlugin
implements Listener,
CommandExecutor {
    private YamlConfiguration ledger;
    private Path ledgerPath;
    private final Map<UUID, String> menus = new HashMap<UUID, String>();
    private final Map<UUID, Inventory> openMenus = new HashMap<UUID, Inventory>();

    public void onEnable() {
        this.saveDefaultConfig();
        this.ledgerPath = this.getDataFolder().toPath().resolve("progress.yml");
        this.ledger = new YamlConfiguration();
        try {
            if (Files.exists(this.ledgerPath, new LinkOption[0])) {
                this.ledger.load(this.ledgerPath.toFile());
            }
        }
        catch (Exception exception) {
            throw new IllegalStateException("Refusing to overwrite unreadable milestone progress", exception);
        }
        Bukkit.getPluginManager().registerEvents((Listener)this, (Plugin)this);
        this.getCommand("bmscrateadmin").setExecutor((CommandExecutor)this);
        Bukkit.getScheduler().runTaskTimer((Plugin)this, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                this.previewButton(player);
            }
        }, 20L, 20L);
        this.getLogger().info("Tracking successful crate rewards; persistent, once-per-player milestones enabled.");
    }

    private void saveLedger() {
        try {
            Path path = this.ledgerPath.resolveSibling("progress.yml.tmp");
            Files.writeString(path, (CharSequence)this.ledger.saveToString(), new OpenOption[0]);
            try {
                Files.move(path, this.ledgerPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            }
            catch (AtomicMoveNotSupportedException atomicMoveNotSupportedException) {
                Files.move(path, this.ledgerPath, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        catch (Exception exception) {
            throw new IllegalStateException("Could not save milestone progress", exception);
        }
    }

    private String path(Player player, String string) {
        return "players." + String.valueOf(player.getUniqueId()) + "." + string;
    }

    private ConfigurationSection crates() {
        return this.getConfig().getConfigurationSection("crates");
    }

    @EventHandler(priority=EventPriority.MONITOR)
    public void earned(RewardGrantedEvent rewardGrantedEvent) {
        String string = rewardGrantedEvent.getCrate().idString();
        if (this.crates() == null || !this.crates().isConfigurationSection(string)) {
            return;
        }
        String string2 = this.path(rewardGrantedEvent.getPlayer(), string) + ".opened";
        this.ledger.set(string2, (Object)Math.addExact(this.ledger.getInt(string2), 1));
        this.saveLedger();
        if (rewardGrantedEvent.getPlayer().isOnline()) {
            this.deliver(rewardGrantedEvent.getPlayer(), string);
        }
    }

    private List<Integer> steps(String string) {
        ConfigurationSection configurationSection = this.crates().getConfigurationSection(string + ".milestones");
        return configurationSection.getKeys(false).stream().map(Integer::parseInt).sorted().toList();
    }

    private ItemStack reward(String string, int n) {
        return this.gear(this.crates().getString(string + ".milestones." + n));
    }

    private ItemStack gear(String string2) {
        Object object;
        Object object22;
        Object object3;
        ItemStack itemStack;
        ConfigurationSection configurationSection = this.getConfig().getConfigurationSection("gear." + string2);
        if (configurationSection == null) {
            throw new IllegalArgumentException("Missing gear profile " + string2);
        }
        if (configurationSection.contains("book-enchant")) {
            itemStack = AEAPI.createEnchantmentBook((String)configurationSection.getString("book-enchant"), (int)configurationSection.getInt("book-level"), (int)100, (int)0, null);
        } else if (configurationSection.contains("item")) {
            object3 = CustomStack.getInstance((String)configurationSection.getString("item"));
            if (object3 == null) {
                throw new IllegalArgumentException("Missing custom item " + configurationSection.getString("item"));
            }
            itemStack = object3.getItemStack().clone();
        } else {
            itemStack = new ItemStack(Material.valueOf((String)configurationSection.getString("material")));
        }
        if (itemStack == null) {
            throw new IllegalStateException("Cannot build " + string2);
        }
        for (Object object22 : new ArrayList(itemStack.getEnchantments().keySet())) {
            itemStack.removeEnchantment((Enchantment)object22);
        }
        if (configurationSection.contains("armor-base")) {
            object3 = configurationSection.getString("armor-base");
            itemStack.setType(Material.valueOf((String)("NETHERITE_" + (String)object3)));
            object22 = itemStack.getItemMeta();
            object = switch (object3) {
                case "HELMET" -> EquipmentSlotGroup.HEAD;
                case "CHESTPLATE" -> EquipmentSlotGroup.CHEST;
                case "LEGGINGS" -> EquipmentSlotGroup.LEGS;
                default -> EquipmentSlotGroup.FEET;
            };
            double d = switch (object3) {
                case "HELMET", "BOOTS" -> 3.0;
                case "CHESTPLATE" -> 8.0;
                default -> 6.0;
            };
            object22.removeAttributeModifier(Attribute.ARMOR);
            object22.removeAttributeModifier(Attribute.ARMOR_TOUGHNESS);
            object22.addAttributeModifier(Attribute.ARMOR, new AttributeModifier(new NamespacedKey((Plugin)this, "armor"), d, AttributeModifier.Operation.ADD_NUMBER, (EquipmentSlotGroup)object));
            object22.addAttributeModifier(Attribute.ARMOR_TOUGHNESS, new AttributeModifier(new NamespacedKey((Plugin)this, "toughness"), 3.0, AttributeModifier.Operation.ADD_NUMBER, (EquipmentSlotGroup)object));
            Damageable damageable = (Damageable)object22;
            damageable.setMaxDamage(switch (object3) {
                case "HELMET" -> 407;
                case "CHESTPLATE" -> 592;
                case "LEGGINGS" -> 555;
                default -> 481;
            });
            itemStack.setItemMeta((ItemMeta)object22);
        }
        itemStack.setAmount(configurationSection.getInt("amount", 1));
        object3 = configurationSection.getConfigurationSection("enchants");
        if (object3 != null) {
            object22 = object3.getKeys(false).iterator();
            while (object22.hasNext()) {
                object = (String)object22.next();
                Enchantment enchantment = Enchantment.getByKey((NamespacedKey)NamespacedKey.minecraft((String)object));
                if (enchantment == null) {
                    throw new IllegalArgumentException("Unknown enchant " + (String)object);
                }
                if (itemStack.getType() == Material.ENCHANTED_BOOK) {
                    EnchantmentStorageMeta enchantmentStorageMeta = (EnchantmentStorageMeta)itemStack.getItemMeta();
                    enchantmentStorageMeta.addStoredEnchant(enchantment, object3.getInt((String)object), true);
                    itemStack.setItemMeta((ItemMeta)enchantmentStorageMeta);
                    continue;
                }
                itemStack.addUnsafeEnchantment(enchantment, object3.getInt((String)object));
            }
        }
        if ((object22 = configurationSection.getConfigurationSection("custom-enchants")) != null) {
            for (String string3 : object22.getKeys(false)) {
                if (!AEAPI.isAnEnchantment((String)string3) || !AEAPI.isApplicable((Material)itemStack.getType(), (String)string3)) {
                    throw new IllegalArgumentException("Incompatible AE enchant " + string3 + " on " + string2);
                }
                itemStack = AEAPI.applyEnchant((String)string3, (int)object22.getInt(string3), (ItemStack)itemStack);
                if (AEAPI.getEnchantLevel((String)string3, (ItemStack)itemStack) == object22.getInt(string3)) continue;
                throw new IllegalStateException("AE did not apply " + string3 + " to " + string2);
            }
        }
        if (configurationSection.contains("name")) {
            object = itemStack.getItemMeta();
            object.setDisplayName(configurationSection.getString("name").replace('&', '\u00a7'));
            ArrayList<String> arrayList = new ArrayList<String>(configurationSection.getStringList("lore").stream().map(string -> string.replace('&', '\u00a7')).toList());
            object.setLore(arrayList);
            object.addItemFlags(new ItemFlag[]{ItemFlag.HIDE_ENCHANTS});
            itemStack.setItemMeta((ItemMeta)object);
        }
        return itemStack;
    }

    private void deliver(Player player, String string) {
        String string2 = this.path(player, string);
        int n = this.ledger.getInt(string2 + ".opened");
        ArrayList<Integer> arrayList = new ArrayList<Integer>(this.ledger.getIntegerList(string2 + ".claimed"));
        for (int n2 : this.steps(string)) {
            if (n < n2 || arrayList.contains(n2)) continue;
            if (player.getInventory().firstEmpty() < 0) {
                player.sendMessage("\u00a7ePity Reward ready! Make inventory space and click Pity Reward in the crate preview.");
                return;
            }
            ItemStack itemStack = this.reward(string, n2);
            player.getInventory().addItem(new ItemStack[]{itemStack});
            arrayList.add(n2);
            this.ledger.set(string2 + ".claimed", arrayList);
            this.saveLedger();
            player.saveData();
            player.sendMessage("\u00a76Pity Reward! \u00a7f" + this.crates().getString(string + ".name") + " \u00a77\u2014 \u00a7e" + n2 + " openings. \u00a7aBonus item delivered!");
            this.getLogger().info(String.valueOf(player.getUniqueId()) + " claimed " + string + " milestone " + n2);
        }
    }

    @EventHandler
    public void joined(PlayerJoinEvent playerJoinEvent) {
        Bukkit.getScheduler().runTaskLater((Plugin)this, () -> {
            if (playerJoinEvent.getPlayer().isOnline()) {
                for (String string : this.crates().getKeys(false)) {
                    this.deliver(playerJoinEvent.getPlayer(), string);
                }
            }
        }, 100L);
    }

    private ItemStack icon(ItemStack itemStack, String string, List<String> list) {
        ItemMeta itemMeta = itemStack.getItemMeta();
        itemMeta.setDisplayName(string);
        itemMeta.setLore(list);
        itemStack.setItemMeta(itemMeta);
        return itemStack;
    }

    private String previewCrate(Player player) {
        String string = ChatColor.stripColor((String)player.getOpenInventory().getTitle());
        for (String string2 : this.crates().getKeys(false)) {
            if (!string.equals(this.crates().getString(string2 + ".name") + " Crate")) continue;
            return string2;
        }
        return null;
    }

    private void previewButton(Player player) {
        String string = this.previewCrate(player);
        if (string == null || player.getOpenInventory().getTopInventory().getSize() != 54) {
            return;
        }
        int n = this.ledger.getInt(this.path(player, string) + ".opened");
        int n3 = this.steps(string).stream().filter(n2 -> n2 > n).findFirst().orElse(200);
        player.getOpenInventory().getTopInventory().setItem(49, this.icon(new ItemStack(Material.WRITABLE_BOOK), "\u00a76\u00a7lPity Reward", List.of("\u00a77Guaranteed collection rewards", "\u00a77Opened: \u00a7f" + n, "\u00a77Next PT: \u00a7e" + n3, "\u00a7eClick to view your progress")));
    }

    @EventHandler
    public void previewOpened(InventoryOpenEvent inventoryOpenEvent) {
        HumanEntity humanEntity = inventoryOpenEvent.getPlayer();
        if (humanEntity instanceof Player) {
            Player player = (Player)humanEntity;
            Bukkit.getScheduler().runTask((Plugin)this, () -> this.previewButton(player));
        }
    }

    private void menu(Player player, String string) {
        int n;
        Inventory inventory = Bukkit.createInventory(null, (int)45, (String)(string == null ? "\u00a78Pity Reward" : "\u00a78" + this.crates().getString(string + ".name") + " Pity Reward"));
        for (n = 0; n < 45; ++n) {
            inventory.setItem(n, this.icon(new ItemStack(Material.BLACK_STAINED_GLASS_PANE), " ", List.of()));
        }
        if (string == null) {
            n = 10;
            for (String string2 : this.crates().getKeys(false)) {
                int n3 = this.ledger.getInt(this.path(player, string2) + ".opened");
                CustomStack customStack = CustomStack.getInstance((String)this.crates().getString(string2 + ".icon"));
                inventory.setItem(n++, this.icon(customStack == null ? new ItemStack(Material.CHEST) : customStack.getItemStack().clone(), "\u00a76" + this.crates().getString(string2 + ".name"), List.of("\u00a77Opened: \u00a7f" + n3, "\u00a7eClick to view guaranteed rewards", "\u00a77PT rewards are earned once per crate.")));
            }
            this.menus.put(player.getUniqueId(), "");
        } else {
            int[] nArray;
            this.deliver(player, string);
            n = this.ledger.getInt(this.path(player, string) + ".opened");
            List list = this.ledger.getIntegerList(this.path(player, string) + ".claimed");
            int n4 = 0;
            int n5 = this.steps(string).size();
            if (n5 > 21) {
                throw new IllegalStateException("Too many PT rewards for this menu");
            }
            if (n5 <= 11) {
                int[] nArray2 = new int[11];
                nArray2[0] = 10;
                nArray2[1] = 11;
                nArray2[2] = 12;
                nArray2[3] = 13;
                nArray2[4] = 14;
                nArray2[5] = 15;
                nArray2[6] = 16;
                nArray2[7] = 20;
                nArray2[8] = 21;
                nArray2[9] = 22;
                nArray = nArray2;
                nArray2[10] = 23;
            } else {
                nArray = IntStream.range(0, n5).map(n2 -> {
                    int n3 = n2 / 7;
                    int n4 = Math.min(7, n5 - n3 * 7);
                    return (n3 + 1) * 9 + 1 + (7 - n4) / 2 + n2 % 7;
                }).toArray();
            }
            int[] nArray3 = nArray;
            for (int n6 : this.steps(string)) {
                ItemStack itemStack = this.reward(string, n6);
                String string3 = itemStack.getItemMeta().hasDisplayName() ? itemStack.getItemMeta().getDisplayName() : itemStack.getType().name();
                inventory.setItem(nArray3[n4++], this.icon(itemStack, string3, List.of("\u00a77PT: \u00a7e" + n6 + " openings", "\u00a77Your progress: \u00a7f" + n + " / " + n6, list.contains(n6) ? "\u00a7aClaimed" : (n >= n6 ? "\u00a7eReady \u2014 free inventory space" : "\u00a7cLocked"), "\u00a77Bonus reward; does not replace your roll.")));
            }
            inventory.setItem(37, this.icon(new ItemStack(Material.ARROW), "\u00a7eAll Pity Rewards", List.of("\u00a77View all crates")));
            inventory.setItem(43, this.icon(new ItemStack(Material.CHEST), "\u00a76Crate Rewards", List.of("\u00a77Return to this crate's reward preview")));
            this.menus.put(player.getUniqueId(), string);
        }
        this.openMenus.put(player.getUniqueId(), inventory);
        player.openInventory(inventory);
    }

    @EventHandler(priority=EventPriority.HIGHEST)
    public void clicked(InventoryClickEvent inventoryClickEvent) {
        Player player;
        Object object = inventoryClickEvent.getWhoClicked();
        if (object instanceof Player && this.previewCrate(player = (Player)object) != null && inventoryClickEvent.getRawSlot() == 49) {
            inventoryClickEvent.setCancelled(true);
            object = this.previewCrate(player);
            this.getLogger().info("Pity Reward button clicked by " + player.getName() + " for " + (String)object);
            Bukkit.getScheduler().runTask((Plugin)this, () -> this.lambda$clicked$0(player, (String)object));
            return;
        }
        object = inventoryClickEvent.getWhoClicked();
        if (!(object instanceof Player) || this.openMenus.get((player = (Player)object).getUniqueId()) != inventoryClickEvent.getView().getTopInventory()) {
            return;
        }
        inventoryClickEvent.setCancelled(true);
        if (inventoryClickEvent.getRawSlot() < 0 || inventoryClickEvent.getRawSlot() >= inventoryClickEvent.getView().getTopInventory().getSize()) {
            return;
        }
        object = this.menus.get(player.getUniqueId());
        if (object == null) {
            return;
        }
        if (((String)object).isEmpty()) {
            ArrayList arrayList = new ArrayList(this.crates().getKeys(false));
            int n = inventoryClickEvent.getRawSlot() - 10;
            if (n >= 0 && n < arrayList.size()) {
                Bukkit.getScheduler().runTask((Plugin)this, () -> this.menu(player, (String)arrayList.get(n)));
            }
        } else if (inventoryClickEvent.getRawSlot() == 37) {
            Bukkit.getScheduler().runTask((Plugin)this, () -> this.menu(player, null));
        } else if (inventoryClickEvent.getRawSlot() == 43) {
            Bukkit.getScheduler().runTask((Plugin)this, () -> BMSCrateMilestones.lambda$clicked$3(player, (String)object));
        } else {
            Bukkit.getScheduler().runTask((Plugin)this, () -> this.lambda$clicked$4(player, (String)object));
        }
    }

    @EventHandler
    public void dragged(InventoryDragEvent inventoryDragEvent) {
        if (this.openMenus.get(inventoryDragEvent.getWhoClicked().getUniqueId()) == inventoryDragEvent.getView().getTopInventory()) {
            inventoryDragEvent.setCancelled(true);
        }
    }

    @EventHandler
    public void closed(InventoryCloseEvent inventoryCloseEvent) {
        if (this.openMenus.get(inventoryCloseEvent.getPlayer().getUniqueId()) == inventoryCloseEvent.getInventory()) {
            this.openMenus.remove(inventoryCloseEvent.getPlayer().getUniqueId());
            this.menus.remove(inventoryCloseEvent.getPlayer().getUniqueId());
        }
    }

    public boolean onCommand(CommandSender commandSender, Command command, String string, String[] stringArray) {
        if (stringArray.length > 0 && stringArray[0].equalsIgnoreCase("reload") && commandSender.hasPermission("bmscrates.admin")) {
            this.reloadConfig();
            commandSender.sendMessage("BMS PT configuration reloaded; player progress preserved.");
            return true;
        }
        if (stringArray.length > 0 && stringArray[0].equalsIgnoreCase("export") && commandSender.hasPermission("bmscrates.admin")) {
            try {
                YamlConfiguration yamlConfiguration = new YamlConfiguration();
                int n = 0;
                for (String string2 : this.getConfig().getConfigurationSection("gear").getKeys(false)) {
                    yamlConfiguration.set(string2, (Object)Base64.getEncoder().encodeToString(this.gear(string2).serializeAsBytes()));
                    ++n;
                }
                yamlConfiguration.save(this.getDataFolder().toPath().resolve("exports.yml").toFile());
                commandSender.sendMessage("BMS gear export OK: " + n + " fully built item stacks, including validated AE enchants.");
            }
            catch (Exception exception) {
                throw new IllegalStateException("Gear export failed", exception);
            }
            return true;
        }
        if (stringArray.length > 0 && stringArray[0].equalsIgnoreCase("audit") && commandSender.hasPermission("bmscrates.admin")) {
            Object object;
            int n = 0;
            for (String string3 : this.crates().getKeys(false)) {
                object = this.steps(string3).iterator();
                while (object.hasNext()) {
                    int n2 = object.next();
                    this.reward(string3, n2);
                    ++n;
                }
            }
            commandSender.sendMessage("BMS Pity Rewards OK: " + this.crates().getKeys(false).size() + " crates, " + n + " valid custom item rewards. Progress file: " + String.valueOf(this.ledgerPath));
            for (String string3 : Bukkit.getOnlinePlayers()) {
                object = this.previewCrate((Player)string3);
                if (object != null) {
                    ItemStack itemStack = string3.getOpenInventory().getTopInventory().getItem(49);
                    commandSender.sendMessage("Preview button check: " + string3.getName() + " / " + (String)object + " / " + (itemStack != null && itemStack.getType() == Material.WRITABLE_BOOK));
                }
                if (!this.openMenus.containsKey(string3.getUniqueId())) continue;
                commandSender.sendMessage("Pity menu check: " + string3.getName() + " / " + string3.getOpenInventory().getTopInventory().getSize() + " slots");
            }
            return true;
        }
        if (stringArray.length > 0 && stringArray[0].equalsIgnoreCase("status") && commandSender.hasPermission("bmscrates.admin")) {
            commandSender.sendMessage(this.ledger.saveToString());
            return true;
        }
        commandSender.sendMessage("/bmscrateadmin audit | export | status | reload");
        return true;
    }

    private /* synthetic */ void lambda$clicked$4(Player player, String string) {
        this.menu(player, string);
    }

    private static /* synthetic */ void lambda$clicked$3(Player player, String string) {
        player.closeInventory();
        Bukkit.dispatchCommand((CommandSender)Bukkit.getConsoleSender(), (String)("crate preview " + string + " " + player.getName()));
    }

    private /* synthetic */ void lambda$clicked$0(Player player, String string) {
        this.menu(player, string);
    }
}

