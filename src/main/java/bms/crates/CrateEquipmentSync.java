package bms.crates;

import dev.lone.itemsadder.api.CustomStack;
import dev.lone.itemsadder.api.Events.ItemsAdderLoadDataEvent;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;
import su.nightexpress.nightcore.util.ItemTag;
import su.nightexpress.excellentcrates.ExcellentCratesPlugin;
import su.nightexpress.excellentcrates.api.ExcellentCratesAPI;
import su.nightexpress.excellentcrates.api.reward.items.RewardItemsComponent;
import su.nightexpress.engine.id.Identifier;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;

/** One authoritative stat source; crate enchantments remain explicit overlays. */
final class CrateEquipmentSync implements Listener {
  private final BMSCrateMilestones plugin;
  private BukkitTask pending;
  private boolean busy, again;
  private int preparationRetries;
  private String lastReason;
  CrateEquipmentSync(BMSCrateMilestones plugin) { this.plugin=plugin; }

  @EventHandler public void itemsLoaded(ItemsAdderLoadDataEvent e) {
    // The ItemsAdder event may be asynchronous. All Bukkit/item access stays on
    // the main thread; only immutable strings and file bytes reach the IO task.
    Bukkit.getScheduler().runTask(plugin,()->request("ItemsAdder reload",false));
  }
  void request(String reason,boolean force) {
    if(!force&&!plugin.getConfig().getBoolean("automatic-sync.enabled",true))return;
    lastReason=reason;
    preparationRetries=0;
    if(busy){again=true;return;}
    if(pending!=null)pending.cancel();
    pending=Bukkit.getScheduler().runTaskLater(plugin,()->{
      pending=null;prepare(lastReason);
    },20L);
  }

  static void copyStats(ConfigurationSection s,ItemStack target) {
    String source=s.getString("stats-source");
    if(source==null||source.isBlank())return;
    CustomStack custom=CustomStack.getInstance(source);
    if(custom==null)throw new IllegalArgumentException("Missing stats-source "+source);
    ItemStack original=custom.getItemStack();
    if(original.getType()!=target.getType())throw new IllegalArgumentException("stats-source material differs: "+source);
    ItemMeta from=original.getItemMeta(),to=target.getItemMeta();
    // Copy stats only. Keep the target model, ID, name and custom data intact.
    to.setAttributeModifiers(from.getAttributeModifiers());
    if(from instanceof Damageable a&&to instanceof Damageable b)
      b.setMaxDamage(a.hasMaxDamage()?a.getMaxDamage():null);
    target.setItemMeta(to);
  }
  static double attribute(ItemMeta meta,Attribute attribute,double base) {
    Collection<AttributeModifier> modifiers=meta.getAttributeModifiers(attribute);
    if(modifiers==null)return base;
    double add=0,scalar=0,total=1;
    for(AttributeModifier m:modifiers)switch(m.getOperation()){
      case ADD_NUMBER -> add+=m.getAmount();
      case ADD_SCALAR -> scalar+=m.getAmount();
      case MULTIPLY_SCALAR_1 -> total*=1+m.getAmount();
    }
    return (base+add)*(1+scalar)*total;
  }
  static String number(double n){return java.math.BigDecimal.valueOf(n).setScale(5,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();}
  static List<String> lore(ConfigurationSection s,ItemStack item) {
    List<String> lines=new ArrayList<>(s.getStringList("lore").stream().map(l->l.replace('&','§')).toList());
    if(!s.getBoolean("sync-stats",false))return lines;
    lines.removeIf(l->l.contains("▪")&&(l.contains("Armor")||l.contains("Knockback Resistance")||l.contains("Durability")||l.contains("Melee Damage")||l.contains("Attack Speed")));
    while(!lines.isEmpty()&&lines.getLast().isBlank())lines.removeLast();
    lines.add("");ItemMeta meta=item.getItemMeta();String material=item.getType().name();
    boolean armor=material.endsWith("_HELMET")||material.endsWith("_CHESTPLATE")||material.endsWith("_LEGGINGS")||material.endsWith("_BOOTS");
    if(armor){
      lines.add("§8▪ §7Armor §f+"+number(attribute(meta,Attribute.ARMOR,0)));
      lines.add("§8▪ §7Armor Toughness §f+"+number(attribute(meta,Attribute.ARMOR_TOUGHNESS,0)));
      lines.add("§8▪ §7Knockback Resistance §f"+number(attribute(meta,Attribute.KNOCKBACK_RESISTANCE,0)*100)+"%");
    }else if(material.matches(".*_(SWORD|AXE|PICKAXE|SHOVEL|HOE|SPEAR)")||material.equals("MACE")||material.equals("TRIDENT")){
      lines.add("§8▪ §7Melee Damage §f"+number(attribute(meta,Attribute.ATTACK_DAMAGE,1))+" HP §8(before enchants)");
      lines.add("§8▪ §7Attack Speed §f"+number(attribute(meta,Attribute.ATTACK_SPEED,4))+" /s");
    }
    if(meta instanceof Damageable d)lines.add("§8▪ §7Durability §f"+(d.hasMaxDamage()?d.getMaxDamage():item.getType().getMaxDurability()));
    return lines;
  }
  static String mini(String line){
    StringBuilder out=new StringBuilder();
    String codes="0123456789abcdefklmnor";
    String[] names={"black","dark_blue","dark_green","dark_aqua","dark_red","dark_purple","gold","gray","dark_gray","blue","green","aqua","red","light_purple","yellow","white","obfuscated","bold","strikethrough","underlined","italic","reset"};
    for(int i=0;i<line.length();i++){
      char c=line.charAt(i);
      if(c=='§'&&i+1<line.length()){
        int n=codes.indexOf(Character.toLowerCase(line.charAt(i+1)));
        if(n>=0){out.append('<').append(names[n]).append('>');i++;continue;}
      }
      if(c=='<'||c=='\\')out.append('\\');out.append(c);
    }
    return out.toString();
  }

  private record Change(Path file,byte[] before,byte[] after) {}
  int verifyLoaded(){
    ExcellentCratesAPI api=Bukkit.getServicesManager().load(ExcellentCratesAPI.class);
    if(api==null)throw new IllegalStateException("ExcellentCrates API is not registered");
    var rewards=api.getRewardAPI().orElseThrow();int count=0;
    Path root=Bukkit.getPluginManager().getPlugin("ExcellentCrates").getDataFolder().toPath().resolve("objects/reward").toAbsolutePath().normalize();
    var gear=plugin.getConfig().getConfigurationSection("gear");var crates=plugin.getConfig().getConfigurationSection("crates");
    for(String key:gear.getKeys(false)){
      if(!gear.getBoolean(key+".sync-stats",false))continue;
      ItemStack expected=plugin.gear(key);
      for(String crate:crates.getKeys(false)){
        if(!Files.exists(safeFile(root,crate,key)))continue;
        var reward=rewards.getReward(new Identifier(crate),new Identifier(key));
        if(reward==null)throw new IllegalStateException("Missing loaded reward: "+crate+"/"+key);
        ItemStack icon=reward.getPreview().getIcon().getItemStack();
        if(icon==null||!icon.isSimilar(expected)||icon.getAmount()!=expected.getAmount())throw new IllegalStateException("Stale loaded preview: "+crate+"/"+key);
        boolean actualItems=false;
        for(var component:reward.getComponents().values())if(component instanceof RewardItemsComponent items){
          if(items.getItems().size()!=1)throw new IllegalStateException("Unexpected loaded item count: "+key);
          ItemStack actual=items.getItems().getFirst().getItemStack();
          if(actual==null||!actual.isSimilar(expected)||actual.getAmount()!=expected.getAmount())throw new IllegalStateException("Stale loaded delivered item: "+key);
          actualItems=true;
        }
        if(!actualItems)throw new IllegalStateException("No loaded item reward component: "+key);
        ItemStack display=rewards.getView().createDisplayItem(reward);
        String visible=String.join("\n",display.getItemMeta().getLore()==null?List.of():display.getItemMeta().getLore());
        visible=org.bukkit.ChatColor.stripColor(visible);
        for(String line:expected.getItemMeta().getLore()){
          String plain=org.bukkit.ChatColor.stripColor(line).trim();
          if(!plain.isBlank()&&!visible.contains(plain))throw new IllegalStateException("Reward description hidden in rendered preview: "+key+" / "+plain);
        }
        count++;
      }
    }
    plugin.getLogger().info("Live crate verification OK: "+count+" loaded rewards, delivered items and rendered descriptions.");return count;
  }
  private void reloadExcellentCrates(){
    var core=Bukkit.getPluginManager().getPlugin("ExcellentCrates");
    if(!(core instanceof ExcellentCratesPlugin crates))throw new IllegalStateException("Unsupported ExcellentCrates plugin class");
    crates.reload();
  }
  private static Path safeFile(Path root,String crate,String key){
    if(!crate.matches("[a-z0-9_]+")||!key.matches("[a-z0-9_]+"))throw new IllegalArgumentException("Unsafe crate/profile ID");
    Path file=root.resolve(crate).resolve(key+".yml").normalize();
    if(!file.startsWith(root))throw new IllegalArgumentException("Reward path escapes root");
    return file;
  }
  private void prepare(String reason){
    busy=true;
    try{
      Path root=Bukkit.getPluginManager().getPlugin("ExcellentCrates").getDataFolder().toPath().resolve("objects/reward").toAbsolutePath().normalize();
      List<Change> changes=new ArrayList<>();
      YamlConfiguration exports=new YamlConfiguration();Path exportPath=plugin.getDataFolder().toPath().resolve("exports.yml");
      YamlConfiguration tags=new YamlConfiguration();Path tagsPath=plugin.getDataFolder().toPath().resolve("sync-item-tags.yml");
      if(Files.exists(exportPath))exports.load(exportPath.toFile());
      int templates=0,rewards=0;
      ConfigurationSection gear=plugin.getConfig().getConfigurationSection("gear");
      ConfigurationSection crates=plugin.getConfig().getConfigurationSection("crates");
      for(String key:gear.getKeys(false)){
        ConfigurationSection s=gear.getConfigurationSection(key);
        if(!s.getBoolean("sync-stats",false))continue;
        // Build and validate the entire batch before writing a single reward.
        ItemStack stack=plugin.gear(key);ItemTag tag=ItemTag.of(stack);
        ItemStack roundtrip=tag.getItemStack();
        if(roundtrip==null||roundtrip.getAmount()!=stack.getAmount()||!roundtrip.isSimilar(stack))throw new IllegalStateException("Reward serialization round-trip mismatch: "+key);
        templates++;tags.set(key+".value",tag.getTag());tags.set(key+".data-version",tag.getDataVersion());
        exports.set(key,Base64.getEncoder().encodeToString(stack.serializeAsBytes()));
        for(String crate:crates.getKeys(false)){
          Path file=safeFile(root,crate,key);if(!Files.exists(file))continue;
          YamlConfiguration config=new YamlConfiguration();config.load(file.toFile());
          if(!"vanilla".equals(config.getString("preview.icon.Provider"))||!"vanilla".equals(config.getString("items.item_list.0.Provider")))throw new IllegalStateException("Unexpected provider: "+file);
          ConfigurationSection list=config.getConfigurationSection("items.item_list");
          if(list==null||!list.getKeys(false).equals(Set.of("0")))throw new IllegalStateException("Unexpected reward stack count: "+file);
          for(String location:List.of("preview.icon","items.item_list.0")){
            config.set(location+".Data.Value",tag.getTag());config.set(location+".Data.DataVersion",tag.getDataVersion());
          }
          config.set("preview.lore",stack.getItemMeta().getLore().stream().map(CrateEquipmentSync::mini).toList());
          byte[] before=Files.readAllBytes(file),after=config.saveToString().getBytes(StandardCharsets.UTF_8);rewards++;
          if(!Arrays.equals(before,after))changes.add(new Change(file,before,after));
        }
      }
      byte[] before=Files.exists(exportPath)?Files.readAllBytes(exportPath):null,after=exports.saveToString().getBytes(StandardCharsets.UTF_8);
      if(!Arrays.equals(before,after))changes.add(new Change(exportPath,before,after));
      before=Files.exists(tagsPath)?Files.readAllBytes(tagsPath):null;after=tags.saveToString().getBytes(StandardCharsets.UTF_8);
      if(!Arrays.equals(before,after))changes.add(new Change(tagsPath,before,after));
      int finalTemplates=templates,finalRewards=rewards;
      Bukkit.getScheduler().runTaskAsynchronously(plugin,()->persist(changes,reason,finalTemplates,finalRewards));
    }catch(Exception e){
      // ItemsAdder/AE finish some registrations after the server enables this
      // plugin. Retry a bounded number of times; never publish a partial batch.
      if(++preparationRetries<=4){
        busy=false;long delay=new long[]{100,300,600,1200}[preparationRetries-1];
        plugin.getLogger().warning("Equipment dependencies not ready or template invalid; no rewards changed. Retry "+preparationRetries+"/4 in "+delay/20+"s: "+e.getMessage());
        pending=Bukkit.getScheduler().runTaskLater(plugin,()->{pending=null;prepare(reason+" readiness retry");},delay);
      }else{plugin.getLogger().log(java.util.logging.Level.SEVERE,"Crate equipment sync refused after readiness retries; rewards/progress left unchanged",e);finished();}
    }
  }
  private static void atomic(Path file,byte[] bytes)throws java.io.IOException{
    Files.createDirectories(file.getParent());Path tmp=Files.createTempFile(file.getParent(),".bms-sync-",".tmp");
    try{Files.write(tmp,bytes);try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}}finally{Files.deleteIfExists(tmp);}
  }
  private void persist(List<Change> changes,String reason,int templates,int rewards){
    List<Change> written=new ArrayList<>();
    try{
      Path backup=plugin.getDataFolder().toPath().resolve("sync-backups").resolve(Instant.now().toString().replace(':','-'));
      Path plugins=plugin.getDataFolder().toPath().toAbsolutePath().getParent();
      for(Change c:changes){
        byte[] current=Files.exists(c.file)?Files.readAllBytes(c.file):null;
        if(!Arrays.equals(current,c.before))throw new IllegalStateException("Concurrent reward edit: "+c.file);
        if(c.before!=null)atomic(backup.resolve(plugins.relativize(c.file.toAbsolutePath())),c.before);
      }
      for(Change c:changes){
        byte[] current=Files.exists(c.file)?Files.readAllBytes(c.file):null;
        if(!Arrays.equals(current,c.before))throw new IllegalStateException("Concurrent reward edit: "+c.file);
        atomic(c.file,c.after);written.add(c);
      }
      Bukkit.getScheduler().runTask(plugin,()->{
        try{
          boolean reload=changes.stream().anyMatch(c->c.file.toString().contains("ExcellentCrates"));
          if(reload)reloadExcellentCrates();
          try{verifyLoaded();}catch(IllegalStateException stale){if(reload)throw stale;reloadExcellentCrates();verifyLoaded();}
          plugin.getLogger().info("Equipment sync OK: "+templates+" templates, "+rewards+" crate rewards, "+changes.size()+" changed files; "+reason+". Keys, probabilities and milestone progress unchanged.");
        }catch(Exception e){plugin.getLogger().log(java.util.logging.Level.SEVERE,"Equipment files saved but live crate verification failed; use /ecrates reload and /bmscrateadmin verify",e);}finally{finished();}
      });
    }catch(Exception e){
      for(Change c:written)try{
        if(Arrays.equals(Files.readAllBytes(c.file),c.after)){
          if(c.before==null)Files.delete(c.file);else atomic(c.file,c.before);
        }
      }catch(Exception rollback){e.addSuppressed(rollback);}
      plugin.getLogger().log(java.util.logging.Level.SEVERE,"Crate equipment sync failed; original files restored where safe",e);
      Bukkit.getScheduler().runTask(plugin,this::finished);
    }
  }
  private void finished(){busy=false;if(again){again=false;request("queued reload",true);}}
}
