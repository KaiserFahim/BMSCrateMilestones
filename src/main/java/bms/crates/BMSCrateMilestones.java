package bms.crates;

import dev.lone.itemsadder.api.CustomStack;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.attribute.*;
import net.advancedplugins.ae.api.AEAPI;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import su.nightexpress.excellentcrates.api.reward.event.RewardGrantedEvent;
import java.nio.file.*;
import java.util.*;

public final class BMSCrateMilestones extends JavaPlugin implements Listener, CommandExecutor {
  private YamlConfiguration ledger;
  private CrateEquipmentSync equipmentSync;
  private CrateAbilities abilities;
  private CratePlaceholders cratePlaceholders;
  private final Map<String,List<String>> legacyByName=new HashMap<>();
  private Path ledgerPath;
  private final Map<UUID,String> menus = new HashMap<>();
  private final Map<UUID,Inventory> openMenus = new HashMap<>();
  @Override public void reloadConfig() {
    super.reloadConfig();
    // A removed enchant/override must stay removed; never resurrect it from
    // the bundled first-install example after a reload.
    getConfig().setDefaults(new YamlConfiguration());
  }
  public void onEnable() {
    saveDefaultConfig();
    ledgerPath=getDataFolder().toPath().resolve("progress.yml");
    ledger=new YamlConfiguration();
    try {if(Files.exists(ledgerPath)) ledger.load(ledgerPath.toFile());}
    catch(Exception e){throw new IllegalStateException("Refusing to overwrite unreadable milestone progress",e);}
    Bukkit.getPluginManager().registerEvents(this,this);
    getCommand("bmscrateadmin").setExecutor(this);
    indexLegacyProfiles();
    try {abilities=new CrateAbilities(this,this::legacyProfile);}catch(Exception e){throw new IllegalStateException("Cannot safely load crate abilities",e);}
    if(Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")){cratePlaceholders=new CratePlaceholders(abilities);cratePlaceholders.register();}
    equipmentSync=new CrateEquipmentSync(this);
    Bukkit.getPluginManager().registerEvents(equipmentSync,this);
    equipmentSync.request("startup",false);
    Bukkit.getScheduler().runTaskTimer(this,()->{for(Player p:Bukkit.getOnlinePlayers())previewButton(p);},20L,20L);
    getLogger().info("Tracking successful crate rewards; persistent, once-per-player milestones enabled.");
  }
  private void saveLedger() {
    try {
      Path tmp=ledgerPath.resolveSibling("progress.yml.tmp");
      Files.writeString(tmp,ledger.saveToString());
      try {Files.move(tmp,ledgerPath,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
      catch(AtomicMoveNotSupportedException e){Files.move(tmp,ledgerPath,StandardCopyOption.REPLACE_EXISTING);}
    }catch(Exception e){throw new IllegalStateException("Could not save milestone progress",e);}
  }
  private String path(Player p,String id){return "players."+p.getUniqueId()+"."+id;}
  private ConfigurationSection crates(){return getConfig().getConfigurationSection("crates");}
  @EventHandler(priority=EventPriority.MONITOR)
  public void earned(RewardGrantedEvent e) {
    String id=e.getCrate().idString();
    if(crates()==null || !crates().isConfigurationSection(id)) return;
    String path=path(e.getPlayer(),id)+".opened";
    ledger.set(path,Math.addExact(ledger.getInt(path),1));
    saveLedger();
    if(e.getPlayer().isOnline())deliver(e.getPlayer(),id);
  }
  private List<Integer> steps(String id) {
    var section=crates().getConfigurationSection(id+".milestones");
    return section.getKeys(false).stream().map(Integer::parseInt).sorted().toList();
  }
  private ItemStack reward(String id,int step) {
    return gear(crates().getString(id+".milestones."+step));
  }
  ItemStack gear(String key) {
    ConfigurationSection s=getConfig().getConfigurationSection("gear."+key);
    if(s==null)throw new IllegalArgumentException("Missing gear profile "+key);
    ItemStack item;
    if(s.contains("book-enchant"))item=AEAPI.createEnchantmentBook(s.getString("book-enchant"),s.getInt("book-level"),100,0,null);
    else if(s.contains("item")) {
      CustomStack custom=CustomStack.getInstance(s.getString("item"));
      if(custom==null)throw new IllegalArgumentException("Missing custom item "+s.getString("item"));
      item=custom.getItemStack().clone();
    }else item=new ItemStack(Material.valueOf(s.getString("material")));
    if(item==null)throw new IllegalStateException("Cannot build "+key);
    CrateEquipmentSync.copyStats(s,item);
    for(Enchantment old:new ArrayList<>(item.getEnchantments().keySet()))item.removeEnchantment(old);
    item.setAmount(s.getInt("amount",1));
    ConfigurationSection enchants=s.getConfigurationSection("enchants");
    if(enchants!=null)for(String e:enchants.getKeys(false)) {
      Enchantment enchant=Enchantment.getByKey(NamespacedKey.minecraft(e));
      if(enchant==null)throw new IllegalArgumentException("Unknown enchant "+e);
      if(item.getType()==Material.ENCHANTED_BOOK) {
        var meta=(org.bukkit.inventory.meta.EnchantmentStorageMeta)item.getItemMeta();
        meta.addStoredEnchant(enchant,enchants.getInt(e),true);item.setItemMeta(meta);
      }else item.addUnsafeEnchantment(enchant,enchants.getInt(e));
    }
    ConfigurationSection ae=s.getConfigurationSection("custom-enchants");
    if(ae!=null)for(String e:ae.getKeys(false)){
      if(!AEAPI.isAnEnchantment(e)||!AEAPI.isApplicable(item.getType(),e))throw new IllegalArgumentException("Incompatible AE enchant "+e+" on "+key);
      item=AEAPI.applyEnchant(e,ae.getInt(e),item);
      if(AEAPI.getEnchantLevel(e,item)!=ae.getInt(e))throw new IllegalStateException("AE did not apply "+e+" to "+key);
    }
    if(s.contains("name")){
      ItemMeta meta=item.getItemMeta();meta.setDisplayName(s.getString("name").replace('&','§'));
      List<String> lore=CrateEquipmentSync.lore(s,item);
      meta.setLore(lore);meta.addItemFlags(ItemFlag.HIDE_ENCHANTS);item.setItemMeta(meta);
    }
    return abilities==null?item:abilities.decorate(item,key);
  }
  private void deliver(Player p,String id) {
    String base=path(p,id);int count=ledger.getInt(base+".opened");
    List<Integer> claimed=new ArrayList<>(ledger.getIntegerList(base+".claimed"));
    for(int step:steps(id)) {
      if(count<step || claimed.contains(step)) continue;
      if(p.getInventory().firstEmpty()<0){p.sendMessage("§ePity Reward ready! Make inventory space and click Pity Reward in the crate preview.");return;}
      ItemStack item=reward(id,step);
      p.getInventory().addItem(item);
      claimed.add(step);ledger.set(base+".claimed",claimed);saveLedger();
      p.saveData();
      p.sendMessage("§6Pity Reward! §f"+crates().getString(id+".name")+" §7— §e"+step+" openings. §aBonus item delivered!");
      getLogger().info(p.getUniqueId()+" claimed "+id+" milestone "+step);
    }
  }
  @EventHandler public void joined(PlayerJoinEvent e) {
    Bukkit.getScheduler().runTaskLater(this,()->{if(e.getPlayer().isOnline())for(String id:crates().getKeys(false))deliver(e.getPlayer(),id);},100L);
  }
  private ItemStack icon(ItemStack item,String title,List<String> lore) {
    ItemMeta meta=item.getItemMeta();meta.setDisplayName(title);meta.setLore(lore);item.setItemMeta(meta);return item;
  }
  private String previewCrate(Player p){
    String title=org.bukkit.ChatColor.stripColor(p.getOpenInventory().getTitle());
    for(String id:crates().getKeys(false))if(title.equals(crates().getString(id+".name")+" Crate"))return id;
    return null;
  }
  private void previewButton(Player p){
    String id=previewCrate(p);if(id==null||p.getOpenInventory().getTopInventory().getSize()!=54)return;
    int opened=ledger.getInt(path(p,id)+".opened");
    int next=steps(id).stream().filter(s->s>opened).findFirst().orElse(200);
    p.getOpenInventory().getTopInventory().setItem(49,icon(new ItemStack(Material.WRITABLE_BOOK),"§6§lPity Reward",List.of("§7Guaranteed collection rewards","§7Opened: §f"+opened,"§7Next PT: §e"+next,"§eClick to view your progress")));
  }
  @EventHandler public void previewOpened(InventoryOpenEvent e){
    if(e.getPlayer() instanceof Player p)Bukkit.getScheduler().runTask(this,()->previewButton(p));
  }
  private void menu(Player p,String id) {
    Inventory inv=Bukkit.createInventory(null,45,id==null?"§8Pity Reward":"§8"+crates().getString(id+".name")+" Pity Reward");
    for(int slot=0;slot<45;slot++)inv.setItem(slot,icon(new ItemStack(Material.BLACK_STAINED_GLASS_PANE)," ",List.of()));
    if(id==null) {
      int slot=10;
      for(String key:crates().getKeys(false)) {
        int opened=ledger.getInt(path(p,key)+".opened");
        var custom=CustomStack.getInstance(crates().getString(key+".icon"));
        inv.setItem(slot++,icon(custom==null?new ItemStack(Material.CHEST):custom.getItemStack().clone(),"§6"+crates().getString(key+".name"),List.of("§7Opened: §f"+opened,"§eClick to view guaranteed rewards","§7PT rewards are earned once per crate.")));
      }
      menus.put(p.getUniqueId(),"");
    } else {
      deliver(p,id);int count=ledger.getInt(path(p,id)+".opened");
      List<Integer> claimed=ledger.getIntegerList(path(p,id)+".claimed");
      int index=0,total=steps(id).size();if(total>21)throw new IllegalStateException("Too many PT rewards for this menu");
      int[] slots=total<=11?new int[]{10,11,12,13,14,15,16,20,21,22,23}:java.util.stream.IntStream.range(0,total).map(i->{int row=i/7,rowCount=Math.min(7,total-row*7);return (row+1)*9+1+(7-rowCount)/2+i%7;}).toArray();
      for(int step:steps(id)) {
        ItemStack r=reward(id,step);
        String title=r.getItemMeta().hasDisplayName()?r.getItemMeta().getDisplayName():r.getType().name();
        List<String> details=new ArrayList<>(r.getItemMeta().getLore()==null?List.of():r.getItemMeta().getLore());
        details.add("");details.addAll(List.of("§7PT: §e"+step+" openings","§7Your progress: §f"+count+" / "+step,claimed.contains(step)?"§aClaimed":count>=step?"§eReady — free inventory space":"§cLocked","§7Bonus reward; does not replace your roll."));
        inv.setItem(slots[index++],icon(r,title,details));
      }
      inv.setItem(37,icon(new ItemStack(Material.ARROW),"§eAll Pity Rewards",List.of("§7View all crates")));
      inv.setItem(43,icon(new ItemStack(Material.CHEST),"§6Crate Rewards",List.of("§7Return to this crate's reward preview")));
      menus.put(p.getUniqueId(),id);
    }
    openMenus.put(p.getUniqueId(),inv);p.openInventory(inv);
  }
  @EventHandler(priority=EventPriority.HIGHEST) public void clicked(InventoryClickEvent e) {
    if(e.getWhoClicked() instanceof Player p && previewCrate(p)!=null && e.getRawSlot()==49){
      e.setCancelled(true);String id=previewCrate(p);getLogger().info("Pity Reward button clicked by "+p.getName()+" for "+id);Bukkit.getScheduler().runTask(this,()->menu(p,id));return;
    }
    if(!(e.getWhoClicked() instanceof Player p)||openMenus.get(p.getUniqueId())!=e.getView().getTopInventory())return;
    e.setCancelled(true);
    if(e.getRawSlot()<0||e.getRawSlot()>=e.getView().getTopInventory().getSize())return;
    String id=menus.get(p.getUniqueId());
    if(id==null)return;
    if(id.isEmpty()) {
      List<String> ids=new ArrayList<>(crates().getKeys(false));int index=e.getRawSlot()-10;
      if(index>=0&&index<ids.size())Bukkit.getScheduler().runTask(this,()->menu(p,ids.get(index)));
    } else if(e.getRawSlot()==37) Bukkit.getScheduler().runTask(this,()->menu(p,null));
    else if(e.getRawSlot()==43)Bukkit.getScheduler().runTask(this,()->{p.closeInventory();Bukkit.dispatchCommand(Bukkit.getConsoleSender(),"crate preview "+id+" "+p.getName());});
    else Bukkit.getScheduler().runTask(this,()->menu(p,id));
  }
  @EventHandler public void dragged(InventoryDragEvent e) {
    if(openMenus.get(e.getWhoClicked().getUniqueId())==e.getView().getTopInventory())e.setCancelled(true);
  }
  @EventHandler public void closed(InventoryCloseEvent e) {
    if(openMenus.get(e.getPlayer().getUniqueId())==e.getInventory()){openMenus.remove(e.getPlayer().getUniqueId());menus.remove(e.getPlayer().getUniqueId());}
  }
  private void indexLegacyProfiles(){
    legacyByName.clear();var section=getConfig().getConfigurationSection("gear");if(section==null)return;
    for(String key:section.getKeys(false)){var g=section.getConfigurationSection(key);String name=g.getString("name");if(g.getBoolean("sync-stats",false)&&name!=null)legacyByName.computeIfAbsent(name.replace('&','§'),k->new ArrayList<>()).add(key);}
  }
  private String legacyProfile(ItemStack item){
    if(item==null||!item.hasItemMeta()||!item.getItemMeta().hasDisplayName())return null;
    List<String> candidates=legacyByName.get(item.getItemMeta().getDisplayName());if(candidates==null)return null;
    CustomStack custom=CustomStack.byItemStack(item);if(custom==null)return null;
    for(String key:candidates){
      var g=getConfig().getConfigurationSection("gear."+key);if(!custom.getNamespacedID().equals(g.getString("item")))continue;boolean matches=true;
      var vanilla=g.getConfigurationSection("enchants");if(vanilla!=null)for(String name:vanilla.getKeys(false)){var enchant=Enchantment.getByKey(NamespacedKey.minecraft(name));if(enchant==null||item.getEnchantmentLevel(enchant)<vanilla.getInt(name)){matches=false;break;}}
      var ae=g.getConfigurationSection("custom-enchants");if(matches&&ae!=null)for(String name:ae.getKeys(false))if(AEAPI.getEnchantLevel(name,item)<ae.getInt(name)){matches=false;break;}
      if(matches)return key;
    }
    return null;
  }
  private boolean abilityCommand(CommandSender sender,String[] args){
    if(args.length==0||!Set.of("give","giveset","abilities","settings","set","certify","resetcooldowns").contains(args[0].toLowerCase(Locale.ROOT)))return false;
    if(!sender.hasPermission("bmscrates.admin")){sender.sendMessage("§cMissing permission: bmscrates.admin");return true;}
    try{
      String operation=args[0].toLowerCase(Locale.ROOT);
      if(operation.equals("resetcooldowns")){Player player=args.length>1?Bukkit.getPlayerExact(args[1]):sender instanceof Player p?p:null;if(player==null)throw new IllegalArgumentException("Use /bmscrateadmin resetcooldowns <online-player>");abilities.resetCooldowns(player);sender.sendMessage("§aReset crate ability timers for "+player.getName()+". Inventory and milestone progress unchanged.");return true;}
      if(operation.equals("abilities")){
        Player player=args.length>1?Bukkit.getPlayerExact(args[1]):sender instanceof Player p?p:null;
        if(player==null)throw new IllegalArgumentException("Use /bmscrateadmin abilities <online-player>");
        abilities.refresh(player);sender.sendMessage(abilities.report(player));return true;
      }
      if(operation.equals("settings")){
        String filter=args.length>1?"sets."+CrateAbilities.setName(args[1])+".":"";
        for(String key:abilities.settingKeys())if(filter.isEmpty()||key.startsWith(filter))sender.sendMessage(key+" = "+abilities.setting(key));return true;
      }
      if(operation.equals("set")){
        if(args.length!=3)throw new IllegalArgumentException("Use /bmscrateadmin set <ability-setting-path> <value>");
        abilities.changeSetting(args[1],args[2]);equipmentSync.request("in-game ability setting",true);sender.sendMessage("§aSaved and reloaded "+args[1]+" = "+abilities.setting(args[1])+". Reward refresh scheduled; backup saved.");return true;
      }
      if(args.length<3)throw new IllegalArgumentException("Use /bmscrateadmin give <player> <set> <piece> [amount] or giveset <player> <set>");
      Player target=Bukkit.getPlayerExact(args[1]);if(target==null)throw new IllegalArgumentException("Player must be online");String set=CrateAbilities.setName(args[2]);
      if(operation.equals("certify")){
        if(args.length!=4)throw new IllegalArgumentException("Use /bmscrateadmin certify <player> <set> <piece> for a verified old crate item in their main hand");
        String key=abilities.findProfile(set,args[3]);if(key==null)throw new IllegalArgumentException("Unknown crate equipment profile");
        ItemStack held=target.getInventory().getItemInMainHand();CustomStack actual=CustomStack.byItemStack(held);
        if(actual==null||!actual.getNamespacedID().equals(getConfig().getString("gear."+key+".item")))throw new IllegalArgumentException("Held item ID does not match the selected crate profile");
        target.getInventory().setItemInMainHand(abilities.decorate(held,key));abilities.refreshLater(target);sender.sendMessage("§aCertified the held item as crate profile "+key+"; its stats and enchants were preserved.");return true;
      }
      List<String> keys=new ArrayList<>();
      if(operation.equals("giveset")){
        for(String part:List.of("helmet","chestplate","leggings","boots","sword")){String key=abilities.findProfile(set,part);if(key==null)throw new IllegalArgumentException("Missing profile "+part);keys.add(key);}
        if(set.equals(CrateAbilities.DARK))keys.add(abilities.findProfile(set,"bow"));
        if(set.equals(CrateAbilities.IMPERIAL))keys.add(abilities.findProfile(set,"shield"));
      }else{
        if(args.length<4||args.length>5)throw new IllegalArgumentException("Use /bmscrateadmin give <player> <set> <piece> [amount]");
        String key=abilities.findProfile(set,args[3]);if(key==null)throw new IllegalArgumentException("Unknown piece for this crate set");int amount=args.length==5?Integer.parseInt(args[4]):1;
        if(amount<1||amount>36)throw new IllegalArgumentException("Amount must be 1..36");for(int i=0;i<amount;i++)keys.add(key);
      }
      List<ItemStack> gifts=keys.stream().map(this::gear).toList();long empty=Arrays.stream(target.getInventory().getStorageContents()).filter(i->i==null||i.getType().isAir()).count();
      if(empty<gifts.size())throw new IllegalArgumentException("Need "+gifts.size()+" empty inventory slots; nothing given");
      for(ItemStack gift:gifts){var leftovers=target.getInventory().addItem(gift);if(!leftovers.isEmpty())throw new IllegalStateException("Inventory changed during give; no items were dropped");}
      abilities.refreshLater(target);sender.sendMessage("§aGave "+gifts.size()+" exact crate item(s) to "+target.getName()+". No keys or milestone progress changed.");
    }catch(Exception e){sender.sendMessage("§c"+e.getMessage());}
    return true;
  }
  @Override public List<String> onTabComplete(CommandSender sender,Command cmd,String alias,String[] args){
    if(!sender.hasPermission("bmscrates.admin"))return List.of();List<String> options=new ArrayList<>();
    if(args.length==1)options.addAll(List.of("give","giveset","abilities","settings","set","certify","resetcooldowns","reload","sync","verify","audit","export","status"));
    else if(args.length==2&&Set.of("give","giveset","abilities","certify","resetcooldowns").contains(args[0]))Bukkit.getOnlinePlayers().forEach(p->options.add(p.getName()));
    else if(args.length==2&&args[0].equals("set"))options.addAll(abilities.settingKeys());
    else if(args.length==2&&args[0].equals("settings")||args.length==3&&Set.of("give","giveset","certify").contains(args[0]))options.addAll(List.of("dragonslayer","dark_lord","hero","cursed_archivist","imperial_drakegoat"));
    else if(args.length==4&&Set.of("give","certify").contains(args[0])){try{String set=CrateAbilities.setName(args[2]);for(String part:List.of("helmet","chestplate","leggings","boots","sword","axe","pickaxe","hoe","shovel","bow","crossbow","shield","fishingrod","mace","spear"))if(abilities.findProfile(set,part)!=null)options.add(part);}catch(Exception ignored){}}
    String prefix=args[args.length-1].toLowerCase(Locale.ROOT);return options.stream().filter(s->s.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
  }
  @Override public void onDisable(){if(cratePlaceholders!=null)cratePlaceholders.unregister();if(abilities!=null)abilities.close();}
  public boolean onCommand(CommandSender sender,Command cmd,String label,String[] args) {
    if(args.length>0&&args[0].equalsIgnoreCase("reload")&&sender.hasPermission("bmscrates.admin")){
      reloadConfig();indexLegacyProfiles();try{abilities.reload();}catch(Exception e){sender.sendMessage("Ability reload refused: "+e.getMessage());return true;}equipmentSync.request("crate config reload",true);sender.sendMessage("BMS PT configuration reloaded; player progress preserved.");return true;
    }
    if(abilityCommand(sender,args))return true;
    if(args.length>0&&args[0].equalsIgnoreCase("sync")&&sender.hasPermission("bmscrates.admin")){equipmentSync.request("manual sync",true);sender.sendMessage("Crate equipment sync scheduled; see console for verified result.");return true;}
    if(args.length>0&&args[0].equalsIgnoreCase("verify")&&sender.hasPermission("bmscrates.admin")){try{sender.sendMessage("Live crate verification OK: "+equipmentSync.verifyLoaded()+" rewards.");}catch(Exception e){sender.sendMessage("Live crate verification FAILED: "+e.getMessage());getLogger().log(java.util.logging.Level.SEVERE,"Live crate verification failed",e);}return true;}
    if(args.length>0&&args[0].equalsIgnoreCase("export")&&sender.hasPermission("bmscrates.admin")){
      try {
        YamlConfiguration out=new YamlConfiguration();int count=0;
        for(String key:getConfig().getConfigurationSection("gear").getKeys(false)){
          out.set(key,Base64.getEncoder().encodeToString(gear(key).serializeAsBytes()));count++;
        }
        out.save(getDataFolder().toPath().resolve("exports.yml").toFile());
        sender.sendMessage("BMS gear export OK: "+count+" fully built item stacks, including validated AE enchants.");
      }catch(Exception e){throw new IllegalStateException("Gear export failed",e);}
      return true;
    }
    if(args.length>0&&args[0].equalsIgnoreCase("audit")&&sender.hasPermission("bmscrates.admin")){
      int count=0;
      for(String id:crates().getKeys(false))for(int step:steps(id)){reward(id,step);count++;}
      sender.sendMessage("BMS Pity Rewards OK: "+crates().getKeys(false).size()+" crates, "+count+" valid custom item rewards. Progress file: "+ledgerPath);
      for(Player p:Bukkit.getOnlinePlayers()) {
        String id=previewCrate(p);
        if(id!=null){ItemStack button=p.getOpenInventory().getTopInventory().getItem(49);sender.sendMessage("Preview button check: "+p.getName()+" / "+id+" / "+(button!=null&&button.getType()==Material.WRITABLE_BOOK));}
        if(openMenus.containsKey(p.getUniqueId()))sender.sendMessage("Pity menu check: "+p.getName()+" / "+p.getOpenInventory().getTopInventory().getSize()+" slots");
      }
      return true;
    }
    if(args.length>0&&args[0].equalsIgnoreCase("status")&&sender.hasPermission("bmscrates.admin")){
      sender.sendMessage(ledger.saveToString());return true;
    }
    sender.sendMessage("/bmscrateadmin audit | export | status | reload | sync | verify | give | giveset | abilities | settings | set");
    return true;
  }
}
