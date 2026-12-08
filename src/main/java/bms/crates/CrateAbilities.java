package bms.crates;

import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Function;

/** Event-driven crate skills. No world/entity scans, synchronous per-hit IO or
 * newly registered global enchantments. AE's existing crate enchants remain. */
final class CrateAbilities implements Listener,AutoCloseable {
  static final String DRAGON="dragonslayer",DARK="dark_lord",HERO="hero",CURSED="cursed_archivist",IMPERIAL="imperial_drakegoat";
  private final JavaPlugin plugin;
  private final Function<ItemStack,String> legacy;
  private final NamespacedKey provenance,healthKey,absorptionKey;
  private final Path configFile;
  final AbilityStateStore state;
  private YamlConfiguration rules;
  private final Map<UUID,Loadout> loadouts=new HashMap<>();
  private final Set<UUID> refreshQueued=new HashSet<>(),healthQueued=new HashSet<>(),recovering=new HashSet<>();
  private final Set<EntityRegainHealthEvent> ownHealing=Collections.newSetFromMap(new IdentityHashMap<>());
  private final Map<UUID,Shot> shots=new HashMap<>();
  private final Map<UUID,Dot> dots=new HashMap<>();
  private final Map<UUID,Combo> combos=new HashMap<>();
  private final Map<UUID,AttackCharge> attackCharges=new HashMap<>();
  private final java.util.concurrent.ConcurrentHashMap<UUID,Map<String,String>> hud=new java.util.concurrent.ConcurrentHashMap<>();
  private final Map<UUID,OwnedAbsorption> absorption=new HashMap<>();
  private final IdentityHashMap<EntityDamageEvent,Hit> hits=new IdentityHashMap<>();
  private final IdentityHashMap<EntityResurrectEvent,Resurrection> resurrections=new IdentityHashMap<>();
  private int pulse;
  record Profile(String key,String set,String piece) {}
  record Loadout(String full,Profile hand,Profile offhand) {static final Loadout EMPTY=new Loadout(null,null,null);}
  record Shot(UUID owner,boolean fullDark,boolean darkBow,boolean charged,long expires) {}
  record Dot(UUID owner,long expires) {}
  record Combo(UUID target,int hits,long started) {}
  record AttackCharge(UUID target,float strength,int tick) {}
  static final class OwnedAbsorption {double remaining;long expires;OwnedAbsorption(double n,long e){remaining=n;expires=e;}}
  static final class Hit {
    Player attacker;LivingEntity victim;double healthBefore;boolean melee,charged,dragonrend,verdict,thunder,annotation;
    boolean comboEligible;double force=1;String attackerFull;long at;
  }
  record Resurrection(Player player,String ability,long oldCooldown,long oldCurse,long started,ItemStack physical,EquipmentSlot hand) {}

  CrateAbilities(JavaPlugin plugin,Function<ItemStack,String> legacy)throws Exception{
    this.plugin=plugin;this.legacy=legacy;provenance=new NamespacedKey(plugin,"crate_profile");healthKey=new NamespacedKey(plugin,"forbidden_knowledge");absorptionKey=new NamespacedKey(plugin,"temporary_absorption");
    configFile=plugin.getDataFolder().toPath().resolve("abilities.yml");
    if(!Files.exists(configFile))plugin.saveResource("abilities.yml",false);
    state=new AbilityStateStore(plugin.getDataFolder().toPath().resolve("ability-state.yml"),System::currentTimeMillis);
    reload();Bukkit.getPluginManager().registerEvents(this,plugin);
    Bukkit.getScheduler().runTaskTimer(plugin,this::heartbeat,10,10);
    Bukkit.getOnlinePlayers().forEach(this::refreshLater);
  }
  void reload()throws Exception{
    YamlConfiguration next=new YamlConfiguration();next.load(configFile.toFile());
    if(next.getConfigurationSection("sets")==null||next.getConfigurationSection("profiles")==null)throw new IllegalArgumentException("abilities.yml requires sets and profiles");
    try(var stream=plugin.getResource("abilities.yml");var reader=new java.io.InputStreamReader(Objects.requireNonNull(stream),java.nio.charset.StandardCharsets.UTF_8)){
      var defaults=YamlConfiguration.loadConfiguration(reader);
      for(String key:defaults.getKeys(true))if(key.startsWith("sets.")&&!defaults.isConfigurationSection(key)){
        if(!next.contains(key))throw new IllegalArgumentException("Missing ability setting: "+key+"; disable it using enabled: false instead");
        if(defaults.get(key) instanceof Number&&!(next.get(key) instanceof Number)||defaults.get(key) instanceof Boolean&&!(next.get(key) instanceof Boolean))throw new IllegalArgumentException("Wrong ability setting type: "+key);
      }
    }
    for(String key:next.getKeys(true))if(next.get(key) instanceof Number n){
      double v=n.doubleValue();if(!Double.isFinite(v)||v<0)throw new IllegalArgumentException("Invalid nonnegative ability setting: "+key);
      if((key.endsWith(".chance")||key.endsWith(".reduction")||key.endsWith(".health-threshold")||key.endsWith(".healing-fraction")||key.equals("charged-hit-threshold"))&&v>1)throw new IllegalArgumentException("Fraction must be 0..1: "+key);
    }
    rules=next;Bukkit.getOnlinePlayers().forEach(this::refreshLater);
  }
  boolean enabled(){return rules.getBoolean("enabled",true);}
  private String path(String set,String ability){return "sets."+set+"."+ability;}
  private boolean on(String set,String ability){return enabled()&&rules.getBoolean(path(set,ability)+".enabled",true);}
  private double n(String set,String ability,String field){return rules.getDouble(path(set,ability)+"."+field);}
  private boolean ready(Player p,String key){return state.ready(p.getUniqueId(),key);}
  private void cooldown(Player p,String set,String ability){state.start(p.getUniqueId(),ability,n(set,ability,"cooldown-seconds"));}
  private boolean chance(String set,String ability){return java.util.concurrent.ThreadLocalRandom.current().nextDouble()<n(set,ability,"chance");}
  private boolean charged(Player p,LivingEntity target){
    AttackCharge snapshot=attackCharges.remove(p.getUniqueId());
    double strength=snapshot!=null&&snapshot.tick==Bukkit.getCurrentTick()&&snapshot.target.equals(target.getUniqueId())?snapshot.strength:p.getAttackCooldown();
    return strength>=rules.getDouble("charged-hit-threshold",.99);
  }
  private static boolean is(Profile p,String set,String piece){return p!=null&&set.equals(p.set)&&piece.equals(p.piece);}
  Profile profile(ItemStack item){
    if(item==null||item.getType().isAir()||!item.hasItemMeta())return null;
    String key=item.getItemMeta().getPersistentDataContainer().get(provenance,PersistentDataType.STRING);
    if(key==null&&rules.getBoolean("legacy-crate-migration",true)&&legacy!=null){
      key=legacy.apply(item);
      if(key!=null){ItemMeta meta=item.getItemMeta();meta.getPersistentDataContainer().set(provenance,PersistentDataType.STRING,key);item.setItemMeta(meta);}
    }
    if(key==null)return null;String set=rules.getString("profiles."+key+".set"),piece=rules.getString("profiles."+key+".piece");
    return set==null||piece==null?null:new Profile(key,set,piece);
  }
  ItemStack decorate(ItemStack item,String key){
    if(!rules.isConfigurationSection("profiles."+key))return item;
    ItemMeta meta=item.getItemMeta();meta.getPersistentDataContainer().set(provenance,PersistentDataType.STRING,key);
    List<String> lore=new ArrayList<>(meta.getLore()==null?List.of():meta.getLore());
    List<String> extra=description(key);if(!extra.isEmpty()){lore.add("");lore.add("§6§lABILITIES");lore.addAll(extra);}
    if(rules.getBoolean("presentation.hide-duplicate-attributes",true))meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
    meta.setLore(lore);item.setItemMeta(meta);return item;
  }
  private static String f(double n){return java.math.BigDecimal.valueOf(n).setScale(5,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();}
  private String pct(String s,String a,String k){return f(n(s,a,k)*100)+"%";}
  private String sec(String s,String a,String k){return f(n(s,a,k))+"s";}
  private void line(List<String> l,String s,String a,String name,String text){
    if(!on(s,a))return;
    String glyph=rules.getBoolean("presentation.stitch-names",true)?rules.getString("presentation.glyphs."+a,""):"";
    l.add(glyph.isBlank()?"§e"+name:"§f"+glyph);
    String compact=switch(a){
      case "sovereign-guard"->"4/4: -"+pct(s,a,"reduction")+" damage (all sources).";
      case "turtles-last-stand"->"4/4: below "+pct(s,a,"health-threshold")+" HP: Turtle "+sec(s,a,"duration-seconds")+". CD "+sec(s,a,"cooldown-seconds")+".";
      case "sovereigns-commitment"->"After Turtle: no pearls "+sec(s,a,"duration-seconds")+".";
      case "sovereign-second-life"->"4/4 + shield: full-HP revive. 4 gold hearts; CD "+sec(s,a,"cooldown-seconds")+".";
      case "sovereign-blessing"->"4/4 + shield: Totem revive first. 4 gold hearts; CD "+sec(s,a,"cooldown-seconds")+".";
      case "sovereigns-curse"->"After either revive: no normal Totems "+sec(IMPERIAL,a,"duration-seconds")+".";
      case "hunters-vulnerability"->"4/4: hit = Hunted/glow "+sec(s,a,"duration-seconds")+". +"+pct(s,a,"player-damage-extra")+" player damage while Hunted.";
      case "sanguine-covenant"->"4/4: heal "+pct(s,a,"healing-fraction")+" of actual damage dealt.";
      case "final-annotation"->"4/4 + sword: "+f(n(s,a,"hits"))+" charged hits, same foe in "+sec(s,a,"window-seconds")+": +"+f(n(s,a,"bonus-damage-hp"))+" HP damage. CD "+sec(s,a,"cooldown-seconds")+".";
      default->text.replace("Sword only: charged hits, ","Sword: charged hit, ").replace("Bow only: fully drawn hits, ","Bow: full draw, ").replace(" chance for "," chance: ").replace(" damage; CD 0s."," damage. No cooldown.").replace("combat hits mark/glow you for ","hit = Hunted/glow ").replace("additive bow damage","extra bow damage").replace("maximum HP","max HP").replace("charged hits grant ","charged hit: ").replace("melee hits suppress Umbral Precision","melee hit stops armor bow bonus");
    };
    int width=Math.max(24,Math.min(48,rules.getInt("presentation.description-width",34)));StringBuilder line=new StringBuilder();
    for(String word:compact.split(" ")){if(line.length()>0&&line.length()+word.length()+1>width){l.add("§7 "+line);line.setLength(0);}if(line.length()>0)line.append(' ');line.append(word);}if(!line.isEmpty())l.add("§7 "+line);
  }
  List<String> description(String key){
    String s=rules.getString("profiles."+key+".set"),part=rules.getString("profiles."+key+".piece","");List<String> l=new ArrayList<>();
    if(!enabled()||s==null)return l;
    boolean armor=Set.of("helmet","chestplate","leggings","boots").contains(part);
    if(armor)switch(s){
      case DRAGON -> {line(l,s,"wyrmguard","Wyrmguard","4/4: -"+pct(s,"wyrmguard","reduction")+" hostile-mob damage.");line(l,s,"hunters-vulnerability","Hunter's Vulnerability","4/4: combat hits mark/glow you for "+sec(s,"hunters-vulnerability","duration-seconds")+"; +"+pct(s,"hunters-vulnerability","player-damage-extra")+" player damage while Hunted.");}
      case DARK -> {line(l,s,"umbral-precision","Umbral Precision","4/4: +"+pct(s,"umbral-precision","extra-bow-damage")+" bow damage.");line(l,s,"last-dominion","Last Dominion","4/4: below "+pct(s,"last-dominion","health-threshold")+" HP, +"+f(n(s,"last-dominion","absorption-hp"))+" absorption HP for "+sec(s,"last-dominion","duration-seconds")+"; CD "+sec(s,"last-dominion","cooldown-seconds")+".");line(l,s,"broken-concentration","Broken Concentration","4/4: melee hits suppress Umbral Precision for "+sec(s,"broken-concentration","duration-seconds")+".");line(l,s,"shadows-fragility","Shadow's Fragility","4/4: +"+pct(s,"shadows-fragility","extra-incoming-damage")+" damage from all sources.");}
      case HERO -> {line(l,s,"astral-aegis","Astral Aegis","4/4: always -"+pct(s,"astral-aegis","reduction")+" combat damage.");line(l,s,"aegis-fracture","Aegis Fracture","4/4: combat hits cost +"+f(n(s,"aegis-fracture","extra-chestplate-wear"))+" chestplate durability.");}
      case CURSED -> {line(l,s,"forbidden-knowledge","Forbidden Knowledge","4/4: +"+f(n(s,"forbidden-knowledge","maximum-health-hp"))+" maximum HP.");line(l,s,"sanguine-covenant","Sanguine Covenant","4/4: heal "+pct(s,"sanguine-covenant","healing-fraction")+" of actual damage dealt.");line(l,s,"forbidden-dependency","Forbidden Dependency","4/4: lifesteal blocks other healing for "+sec(s,"forbidden-dependency","duration-seconds")+".");}
      case IMPERIAL -> {line(l,s,"sovereign-guard","Sovereign Guard","4/4: -"+pct(s,"sovereign-guard","reduction")+" damage from all sources.");line(l,s,"turtles-last-stand","Turtle's Last Stand","4/4: below "+pct(s,"turtles-last-stand","health-threshold")+" HP, Turtle Master "+sec(s,"turtles-last-stand","duration-seconds")+"; CD "+sec(s,"turtles-last-stand","cooldown-seconds")+".");line(l,s,"sovereigns-commitment","Sovereign's Commitment","Turtle activation locks ender pearls for "+sec(s,"sovereigns-commitment","duration-seconds")+".");line(l,s,"sovereign-second-life","Sovereign Second Life","4/4 + Imperial shield: native save, full HP + 4 golden hearts; own CD "+sec(s,"sovereign-second-life","cooldown-seconds")+".");curseLore(l);}
    }
    if(part.equals("sword"))switch(s){
      case DRAGON -> line(l,s,"dragonrend","Dragonrend","Sword only: charged hits, "+pct(s,"dragonrend","chance")+" chance for +"+pct(s,"dragonrend","extra-damage")+" damage; CD "+sec(s,"dragonrend","cooldown-seconds")+".");
      case HERO -> line(l,s,"shieldforge","Shieldforge","4/4 + sword: charged hits grant "+f(n(s,"shieldforge","absorption-hp"))+" absorption HP for "+sec(s,"shieldforge","duration-seconds")+"; CD "+sec(s,"shieldforge","cooldown-seconds")+".");
      case CURSED -> {line(l,s,"final-annotation","Final Annotation","4/4 + sword: "+f(n(s,"final-annotation","hits"))+" charged hits / same target / "+sec(s,"final-annotation","window-seconds")+": +"+f(n(s,"final-annotation","bonus-damage-hp"))+" damage; CD "+sec(s,"final-annotation","cooldown-seconds")+".");line(l,s,"blinding-script","Blinding Script","Sword only: charged hits refresh "+sec(s,"blinding-script","duration-seconds")+" blindness.");}
      case IMPERIAL -> {line(l,s,"imperial-verdict","Imperial Verdict","4/4 + sword: charged hits, "+pct(s,"imperial-verdict","chance")+" chance for +"+pct(s,"imperial-verdict","extra-damage")+" damage; CD "+sec(s,"imperial-verdict","cooldown-seconds")+".");line(l,s,"sovereigns-fury","Sovereign's Fury","Sword only: below "+pct(s,"sovereigns-fury","health-threshold")+" HP, +"+pct(s,"sovereigns-fury","extra-damage")+" sword damage.");}
    }
    if(s.equals(DARK)&&part.equals("bow")){line(l,s,"dark-resonance","Dark Resonance","4/4 + bow: +"+pct(s,"dark-resonance","extra-bow-damage")+" additive bow damage.");line(l,s,"thunderstrike","Thunderstrike","Bow only: fully drawn hits, "+pct(s,"thunderstrike","chance")+" chance for +"+f(n(s,"thunderstrike","bonus-damage-hp"))+" lightning damage; CD "+sec(s,"thunderstrike","cooldown-seconds")+".");}
    if(s.equals(IMPERIAL)&&part.equals("shield")){line(l,s,"sovereign-blessing","Sovereign Blessing","Imperial 4/4 + held shield: native Totem save; own CD "+sec(s,"sovereign-blessing","cooldown-seconds")+". Takes priority over Second Life.");curseLore(l);}
    return l;
  }
  private void curseLore(List<String> l){line(l,IMPERIAL,"sovereigns-curse","Sovereign's Curse","Either save locks normal Totems for "+sec(IMPERIAL,"sovereigns-curse","duration-seconds")+"; Blessing and Second Life keep independent cooldowns.");}

  void refreshLater(Player p){if(refreshQueued.add(p.getUniqueId()))Bukkit.getScheduler().runTask(plugin,()->{refreshQueued.remove(p.getUniqueId());if(p.isOnline())refresh(p);});}
  void refresh(Player p){
    ItemStack[] a={p.getInventory().getHelmet(),p.getInventory().getChestplate(),p.getInventory().getLeggings(),p.getInventory().getBoots()};String[] sets=new String[4],slots=new String[4];
    for(int i=0;i<4;i++){Profile q=profile(a[i]);if(q!=null){sets[i]=q.set;slots[i]=q.piece;}}
    String full=enabled()&&AbilityMath.fullSet(sets,slots)?sets[0]:null;Profile hand=profile(p.getInventory().getItemInMainHand()),off=profile(p.getInventory().getItemInOffHand());Loadout old=loadouts.getOrDefault(p.getUniqueId(),Loadout.EMPTY),next=new Loadout(full,hand,off);
    if(full==null&&hand==null&&off==null)loadouts.remove(p.getUniqueId());else loadouts.put(p.getUniqueId(),next);
    var attribute=p.getAttribute(Attribute.MAX_HEALTH);var existing=attribute.getModifier(healthKey);double bonus=CURSED.equals(full)&&on(CURSED,"forbidden-knowledge")?n(CURSED,"forbidden-knowledge","maximum-health-hp"):0;
    if(existing!=null&&(bonus==0||existing.getAmount()!=bonus))attribute.removeModifier(existing);
    if(bonus>0&&attribute.getModifier(healthKey)==null)attribute.addTransientModifier(new AttributeModifier(healthKey,bonus,AttributeModifier.Operation.ADD_NUMBER));
    if(p.getHealth()>attribute.getValue())p.setHealth(attribute.getValue());
    if(!Objects.equals(old.full,next.full))p.sendActionBar(next.full==null?"§7Crate set bonus inactive":"§aCrate set active: "+next.full+" 4/4");
    if(!state.ready(p.getUniqueId(),"hunted"))potion(p,PotionEffectType.GLOWING,Math.max(1,(int)(state.remaining(p.getUniqueId(),"hunted")/50)),0);
  }
  private Loadout loadout(Player p){if(refreshQueued.remove(p.getUniqueId()))refresh(p);return loadouts.getOrDefault(p.getUniqueId(),Loadout.EMPTY);}
  private boolean full(Player p,String set){return enabled()&&set.equals(loadout(p).full);}
  private boolean imperialShield(Player p){Loadout l=loadout(p);return full(p,IMPERIAL)&&(is(l.hand,IMPERIAL,"shield")||is(l.offhand,IMPERIAL,"shield"));}
  private static void potion(LivingEntity e,PotionEffectType type,int ticks,int amplifier){
    PotionEffect old=e.getPotionEffect(type);if(old!=null&&(old.getAmplifier()>amplifier||old.getAmplifier()==amplifier&&old.getDuration()>ticks))return;
    e.addPotionEffect(new PotionEffect(type,ticks,amplifier,true,false,true));
  }
  private void heartbeat(){
    long now=state.now();
    for(var entry:new ArrayList<>(absorption.entrySet()))if(entry.getValue().expires<=now){Player p=Bukkit.getPlayer(entry.getKey());if(p!=null)clearAbsorption(p);else absorption.remove(entry.getKey());}
    if(++pulse%10==0){state.flushAsync();shots.values().removeIf(s->s.expires<=now);dots.values().removeIf(d->d.expires<=now);combos.values().removeIf(c->now-c.started>60000);attackCharges.values().removeIf(c->c.tick<Bukkit.getCurrentTick()-1);}
    int period=Math.max(10,rules.getInt("particles.period-ticks",40));
    if((pulse*10)%Math.max(10,rules.getInt("hud.update-period-ticks",10))==0)Bukkit.getOnlinePlayers().forEach(this::updateHud);
    if(enabled()&&rules.getBoolean("particles.enabled",true)&&(pulse*10)%period==0)for(var entry:loadouts.entrySet())if(HERO.equals(entry.getValue().full)&&on(HERO,"astral-aegis")){
      Player p=Bukkit.getPlayer(entry.getKey());if(p!=null&&p.isOnline())p.spawnParticle(Particle.END_ROD,p.getLocation().add(0,1,0),Math.min(5,Math.max(1,rules.getInt("particles.count",2))),.3,.3,.3,0);
    }
  }
  @EventHandler public void joined(PlayerJoinEvent e){refreshLater(e.getPlayer());}
  @EventHandler public void respawned(PlayerRespawnEvent e){refreshLater(e.getPlayer());}
  @EventHandler public void held(PlayerItemHeldEvent e){refreshLater(e.getPlayer());}
  @EventHandler public void swapped(PlayerSwapHandItemsEvent e){refreshLater(e.getPlayer());}
  @EventHandler public void slots(io.papermc.paper.event.player.PlayerInventorySlotChangeEvent e){refreshLater(e.getPlayer());}
  @EventHandler public void armor(com.destroystokyo.paper.event.player.PlayerArmorChangeEvent e){refreshLater(e.getPlayer());}
  @EventHandler public void inventory(InventoryClickEvent e){if(e.getWhoClicked() instanceof Player p)refreshLater(p);}
  @EventHandler public void dragged(InventoryDragEvent e){if(e.getWhoClicked() instanceof Player p)refreshLater(p);}
  @EventHandler public void broken(PlayerItemBreakEvent e){refreshLater(e.getPlayer());}
  @EventHandler public void quit(PlayerQuitEvent e){clearAbsorption(e.getPlayer());loadouts.remove(e.getPlayer().getUniqueId());combos.remove(e.getPlayer().getUniqueId());attackCharges.remove(e.getPlayer().getUniqueId());hud.remove(e.getPlayer().getUniqueId());state.flushSync();}
  @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void attackCharge(io.papermc.paper.event.player.PrePlayerAttackEntityEvent e){
    if(enabled()&&e.willAttack()&&loadout(e.getPlayer()).hand!=null)attackCharges.put(e.getPlayer().getUniqueId(),new AttackCharge(e.getAttacked().getUniqueId(),e.getPlayer().getAttackCooldown(),Bukkit.getCurrentTick()));
  }
  @EventHandler public void died(EntityDeathEvent e){dots.remove(e.getEntity().getUniqueId());if(e.getEntity() instanceof Player p)combos.remove(p.getUniqueId());}

  @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void launch(ProjectileLaunchEvent e){
    if(e.getEntity() instanceof EnderPearl pearl&&pearl.getShooter() instanceof Player p&&!ready(p,"pearl_lock")){e.setCancelled(true);p.sendActionBar("§cSovereign's Commitment: ender pearls locked for "+(state.remaining(p.getUniqueId(),"pearl_lock")+999)/1000+"s");}
  }
  @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void bow(EntityShootBowEvent e){
    if(!enabled()||!(e.getEntity() instanceof Player p)||e.getBow()==null||e.getBow().getType()!=Material.BOW)return;
    Profile weapon=profile(e.getBow());boolean dark=is(weapon,DARK,"bow"),set=full(p,DARK);
    if(dark||set)shots.put(e.getProjectile().getUniqueId(),new Shot(p.getUniqueId(),set,dark,e.getForce()>=rules.getDouble("charged-hit-threshold",.99),state.now()+120000));
  }
  @EventHandler public void projectileHit(ProjectileHitEvent e){Bukkit.getScheduler().runTask(plugin,()->shots.remove(e.getEntity().getUniqueId()));}
  private Player owner(Entity e){
    if(e instanceof Player p)return p;
    if(e instanceof Projectile p&&p.getShooter() instanceof Player player)return player;
    if(e instanceof TNTPrimed t&&t.getSource() instanceof Player p)return p;
    if(e instanceof AreaEffectCloud cloud&&cloud.getSource() instanceof Player p)return p;
    if(e instanceof Tameable tame&&tame.getOwner() instanceof Player p)return p;
    return null;
  }
  @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void combust(EntityCombustByEntityEvent e){Player p=owner(e.getCombuster());if(p!=null&&full(p,CURSED))dots.put(e.getEntity().getUniqueId(),new Dot(p.getUniqueId(),state.now()+Math.max(1000,Math.round(e.getDuration()*1000D))));}
  @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void splash(PotionSplashEvent e){
    Player p=owner(e.getPotion());if(p==null||!full(p,CURSED))return;
    int ticks=e.getPotion().getEffects().stream().filter(x->x.getType().equals(PotionEffectType.POISON)||x.getType().equals(PotionEffectType.WITHER)).mapToInt(PotionEffect::getDuration).max().orElse(0);
    if(ticks>0)for(LivingEntity target:e.getAffectedEntities())dots.put(target.getUniqueId(),new Dot(p.getUniqueId(),state.now()+Math.round(ticks*50*e.getIntensity(target))));
  }
  @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void cloud(AreaEffectCloudApplyEvent e){
    Player p=owner(e.getEntity());if(p!=null&&full(p,CURSED))for(LivingEntity target:e.getAffectedEntities())dots.put(target.getUniqueId(),new Dot(p.getUniqueId(),state.now()+120000));
  }
  private Player attacker(EntityDamageEvent e){
    Player p=owner(e.getDamageSource().getCausingEntity());
    if(p==null&&e instanceof EntityDamageByEntityEvent hit)p=owner(hit.getDamager());
    if(p==null&&Set.of(EntityDamageEvent.DamageCause.FIRE_TICK,EntityDamageEvent.DamageCause.POISON,EntityDamageEvent.DamageCause.WITHER).contains(e.getCause())){Dot d=dots.get(e.getEntity().getUniqueId());if(d!=null&&d.expires>state.now())p=Bukkit.getPlayer(d.owner);}
    return p;
  }
  private boolean combat(EntityDamageEvent e){return e instanceof EntityDamageByEntityEvent||Set.of(EntityDamageEvent.DamageCause.MAGIC,EntityDamageEvent.DamageCause.POISON,EntityDamageEvent.DamageCause.WITHER,EntityDamageEvent.DamageCause.SONIC_BOOM,EntityDamageEvent.DamageCause.DRAGON_BREATH).contains(e.getCause());}
  private boolean hostile(EntityDamageEvent e,Player victim){Entity source=e.getDamageSource().getCausingEntity();if(source instanceof Enemy)return true;return source instanceof Mob m&&m.getTarget()!=null&&m.getTarget().getUniqueId().equals(victim.getUniqueId());}
  @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void damage(EntityDamageEvent e){
    if(!enabled()||!(e.getEntity() instanceof LivingEntity victim)||e.getDamage()<=0)return;
    Player p=attacker(e);Player defender=victim instanceof Player player?player:null;
    if((p==null||loadout(p)==Loadout.EMPTY)&&(defender==null||loadout(defender)==Loadout.EMPTY)&&!(defender!=null&&!ready(defender,"hunted")))return;
    Hit h=new Hit();h.attacker=p;h.victim=victim;h.healthBefore=victim.getHealth();h.at=state.now();double factor=1,flat=0;
    if(p!=null){
      Loadout l=loadout(p);h.attackerFull=l.full;h.melee=e.getCause()==EntityDamageEvent.DamageCause.ENTITY_ATTACK&&e instanceof EntityDamageByEntityEvent d&&d.getDamager()==p;h.charged=h.melee&&charged(p,victim);
      if(h.melee&&is(l.hand,IMPERIAL,"sword")&&on(IMPERIAL,"sovereigns-fury")&&p.getHealth()/p.getAttribute(Attribute.MAX_HEALTH).getValue()<n(IMPERIAL,"sovereigns-fury","health-threshold"))factor+=n(IMPERIAL,"sovereigns-fury","extra-damage");
      if(h.charged&&is(l.hand,DRAGON,"sword")&&on(DRAGON,"dragonrend")&&ready(p,"dragonrend")&&chance(DRAGON,"dragonrend")){h.dragonrend=true;factor+=n(DRAGON,"dragonrend","extra-damage");}
      if(h.charged&&full(p,IMPERIAL)&&is(l.hand,IMPERIAL,"sword")&&on(IMPERIAL,"imperial-verdict")&&ready(p,"imperial-verdict")&&chance(IMPERIAL,"imperial-verdict")){h.verdict=true;factor+=n(IMPERIAL,"imperial-verdict","extra-damage");}
      if(h.charged&&full(p,CURSED)&&is(l.hand,CURSED,"sword")&&on(CURSED,"final-annotation")&&ready(p,"final-annotation")){
        h.comboEligible=true;Combo c=combos.get(p.getUniqueId());int count=c!=null&&c.target.equals(victim.getUniqueId())&&state.now()-c.started<=n(CURSED,"final-annotation","window-seconds")*1000?c.hits+1:1;
        if(count>=n(CURSED,"final-annotation","hits")){h.annotation=true;flat+=n(CURSED,"final-annotation","bonus-damage-hp");}
      }
      if(e instanceof EntityDamageByEntityEvent d){Shot shot=shots.get(d.getDamager().getUniqueId());if(shot!=null&&shot.owner.equals(p.getUniqueId())){
        factor+=AbilityMath.bowBonus(shot.fullDark,full(p,DARK),ready(p,"broken_concentration"),shot.darkBow,on(DARK,"umbral-precision")?n(DARK,"umbral-precision","extra-bow-damage"):0,on(DARK,"dark-resonance")?n(DARK,"dark-resonance","extra-bow-damage"):0);
        if(shot.darkBow&&shot.charged&&on(DARK,"thunderstrike")&&ready(p,"thunderstrike")&&chance(DARK,"thunderstrike")){h.thunder=true;flat+=n(DARK,"thunderstrike","bonus-damage-hp");}
      }}
    }
    double incoming=1;
    if(defender!=null){
      if(full(defender,DRAGON)&&on(DRAGON,"wyrmguard")&&hostile(e,defender))incoming*=1-n(DRAGON,"wyrmguard","reduction");
      if(full(defender,HERO)&&on(HERO,"astral-aegis")&&combat(e))incoming*=1-n(HERO,"astral-aegis","reduction");
      if(full(defender,IMPERIAL)&&on(IMPERIAL,"sovereign-guard"))incoming*=1-n(IMPERIAL,"sovereign-guard","reduction");
      if(full(defender,DARK)&&on(DARK,"shadows-fragility"))incoming*=1+n(DARK,"shadows-fragility","extra-incoming-damage");
      if(p!=null&&p!=defender&&on(DRAGON,"hunters-vulnerability")&&!ready(defender,"hunted"))incoming*=1+n(DRAGON,"hunters-vulnerability","player-damage-extra");
    }
    hits.put(e,h);e.setDamage(Math.max(0,(e.getDamage()*factor+flat)*incoming));
  }
  @EventHandler(priority=EventPriority.MONITOR) public void damaged(EntityDamageEvent e){
    Hit h=hits.remove(e);if(h==null||e.isCancelled())return;
    double absorbed=e.isApplicable(EntityDamageEvent.DamageModifier.ABSORPTION)?Math.max(0,-e.getDamage(EntityDamageEvent.DamageModifier.ABSORPTION)):0;
    if(e.getFinalDamage()<=0&&absorbed<=0)return;
    if(h.victim instanceof Player target){
      OwnedAbsorption owned=absorption.get(target.getUniqueId());if(owned!=null)owned.remaining=Math.max(0,owned.remaining-absorbed);
      if(combat(e)){
        if(full(target,DRAGON)&&on(DRAGON,"hunters-vulnerability")){state.start(target.getUniqueId(),"hunted",n(DRAGON,"hunters-vulnerability","duration-seconds"));potion(target,PotionEffectType.GLOWING,(int)Math.round(n(DRAGON,"hunters-vulnerability","duration-seconds")*20),0);}
        if(full(target,DARK)&&on(DARK,"broken-concentration")&&e.getCause()==EntityDamageEvent.DamageCause.ENTITY_ATTACK)state.start(target.getUniqueId(),"broken_concentration",n(DARK,"broken-concentration","duration-seconds"));
        if(full(target,HERO)&&on(HERO,"aegis-fracture"))wearChestplate(target,(int)Math.round(n(HERO,"aegis-fracture","extra-chestplate-wear")));
      }
      healthCheckLater(target);
    }
    Player p=h.attacker;if(p==null||!p.isOnline()||e.getFinalDamage()<=0)return;
    if(h.dragonrend)cooldown(p,DRAGON,"dragonrend");
    if(h.verdict){cooldown(p,IMPERIAL,"imperial-verdict");h.victim.getWorld().spawnParticle(Particle.FLAME,h.victim.getLocation().add(0,1,0),5,.25,.35,.25,0);}
    if(h.thunder){cooldown(p,DARK,"thunderstrike");h.victim.getWorld().strikeLightningEffect(h.victim.getLocation());}
    if(h.comboEligible){
      if(h.annotation){combos.remove(p.getUniqueId());cooldown(p,CURSED,"final-annotation");}
      else{Combo c=combos.get(p.getUniqueId());boolean same=c!=null&&c.target.equals(h.victim.getUniqueId())&&h.at-c.started<=n(CURSED,"final-annotation","window-seconds")*1000;combos.put(p.getUniqueId(),new Combo(h.victim.getUniqueId(),same?c.hits+1:1,same?c.started:h.at));}
    }
    if(h.charged&&is(loadout(p).hand,CURSED,"sword")&&on(CURSED,"blinding-script"))potion(h.victim,PotionEffectType.BLINDNESS,Math.max(1,(int)Math.round(n(CURSED,"blinding-script","duration-seconds")*20)),0);
    if(h.charged&&full(p,HERO)&&is(loadout(p).hand,HERO,"sword")&&on(HERO,"shieldforge")&&ready(p,"shieldforge")&&giveAbsorption(p,n(HERO,"shieldforge","absorption-hp"),n(HERO,"shieldforge","duration-seconds")))cooldown(p,HERO,"shieldforge");
    if(p!=h.victim&&full(p,CURSED)&&on(CURSED,"sanguine-covenant")){
      double amount=AbilityMath.healing(AbilityMath.creditedDamage(e.getFinalDamage(),h.healthBefore),n(CURSED,"sanguine-covenant","healing-fraction"),p.getHealth(),p.getAttribute(Attribute.MAX_HEALTH).getValue());
      if(amount>0){EntityRegainHealthEvent heal=new EntityRegainHealthEvent(p,amount,EntityRegainHealthEvent.RegainReason.CUSTOM);ownHealing.add(heal);try{
        Bukkit.getPluginManager().callEvent(heal);
        if(!heal.isCancelled()&&heal.getAmount()>0){p.setHealth(Math.min(p.getAttribute(Attribute.MAX_HEALTH).getValue(),p.getHealth()+heal.getAmount()));if(on(CURSED,"forbidden-dependency"))state.start(p.getUniqueId(),"healing_lock",n(CURSED,"forbidden-dependency","duration-seconds"));}
      }finally{ownHealing.remove(heal);}}
    }
  }
  private void healthCheckLater(Player p){if(healthQueued.add(p.getUniqueId()))Bukkit.getScheduler().runTask(plugin,()->{
    healthQueued.remove(p.getUniqueId());if(!p.isOnline()||p.isDead()||p.getHealth()<=0||recovering.contains(p.getUniqueId()))return;double ratio=p.getHealth()/p.getAttribute(Attribute.MAX_HEALTH).getValue();
    if(full(p,DARK)&&on(DARK,"last-dominion")&&ratio<n(DARK,"last-dominion","health-threshold")&&ready(p,"last-dominion")&&giveAbsorption(p,n(DARK,"last-dominion","absorption-hp"),n(DARK,"last-dominion","duration-seconds")))cooldown(p,DARK,"last-dominion");
    if(full(p,IMPERIAL)&&on(IMPERIAL,"turtles-last-stand")&&ratio<n(IMPERIAL,"turtles-last-stand","health-threshold")&&ready(p,"turtles-last-stand")){
      int ticks=(int)Math.round(n(IMPERIAL,"turtles-last-stand","duration-seconds")*20);potion(p,PotionEffectType.RESISTANCE,ticks,(int)n(IMPERIAL,"turtles-last-stand","resistance-amplifier"));potion(p,PotionEffectType.SLOWNESS,ticks,(int)n(IMPERIAL,"turtles-last-stand","slowness-amplifier"));cooldown(p,IMPERIAL,"turtles-last-stand");
      if(on(IMPERIAL,"sovereigns-commitment"))state.start(p.getUniqueId(),"pearl_lock",n(IMPERIAL,"sovereigns-commitment","duration-seconds"));
    }
  });}
  private boolean giveAbsorption(Player p,double amount,double seconds){
    if(amount<=0||absorption.containsKey(p.getUniqueId()))return false;
    var a=p.getAttribute(Attribute.MAX_ABSORPTION);if(a==null)return false;var old=a.getModifier(absorptionKey);if(old!=null)a.removeModifier(old);
    a.addTransientModifier(new AttributeModifier(absorptionKey,amount,AttributeModifier.Operation.ADD_NUMBER));p.setAbsorptionAmount(p.getAbsorptionAmount()+amount);absorption.put(p.getUniqueId(),new OwnedAbsorption(amount,state.now()+Math.round(seconds*1000)));return true;
  }
  private void clearAbsorption(Player p){
    OwnedAbsorption owned=absorption.remove(p.getUniqueId());if(owned!=null)p.setAbsorptionAmount(Math.max(0,p.getAbsorptionAmount()-owned.remaining));var a=p.getAttribute(Attribute.MAX_ABSORPTION);if(a!=null&&a.getModifier(absorptionKey)!=null)a.removeModifier(a.getModifier(absorptionKey));
  }
  private void wearChestplate(Player p,int wear){
    ItemStack item=p.getInventory().getChestplate();if(wear<=0||item==null||!(item.getItemMeta() instanceof org.bukkit.inventory.meta.Damageable d)||d.isUnbreakable())return;
    int max=d.hasMaxDamage()?d.getMaxDamage():item.getType().getMaxDurability();int next=d.getDamage()+wear;
    if(next>=max){p.getInventory().setChestplate(null);p.playSound(p.getLocation(),Sound.ENTITY_ITEM_BREAK,.5f,1);refreshLater(p);}else{d.setDamage(next);item.setItemMeta(d);p.getInventory().setChestplate(item);}
  }
  @EventHandler(priority=EventPriority.HIGHEST,ignoreCancelled=true) public void healing(EntityRegainHealthEvent e){if(e.getEntity() instanceof Player p&&on(CURSED,"forbidden-dependency")&&!ownHealing.contains(e)&&!ready(p,"healing_lock"))e.setCancelled(true);}
  @EventHandler(priority=EventPriority.HIGHEST) public void resurrection(EntityResurrectEvent e){
    if(!(e.getEntity() instanceof Player p)||!enabled())return;refresh(p);boolean curse=!ready(p,"totem_lock");
    if(curse&&e.getHand()!=null)e.setCancelled(true);
    boolean eligible=imperialShield(p);
    String ability=AbilityMath.resurrection(eligible,on(IMPERIAL,"sovereign-blessing")&&ready(p,"sovereign-blessing"),on(IMPERIAL,"sovereign-second-life")&&ready(p,"sovereign-second-life"));
    if(ability==null)return;String key=ability.replace('_','-');long old=state.until(p.getUniqueId(),key),oldCurse=state.until(p.getUniqueId(),"totem_lock");
    cooldown(p,IMPERIAL,key);if(on(IMPERIAL,"sovereigns-curse"))state.start(p.getUniqueId(),"totem_lock",n(IMPERIAL,"sovereigns-curse","duration-seconds"));
    try{state.flushSync();}catch(RuntimeException failure){state.deadline(p.getUniqueId(),key,old);state.deadline(p.getUniqueId(),"totem_lock",oldCurse);plugin.getLogger().log(java.util.logging.Level.SEVERE,"Sovereign save refused: cooldown persistence failed",failure);return;}
    ItemStack physical=e.getHand()==null?null:p.getInventory().getItem(e.getHand());if(physical!=null)physical=physical.clone();clearAbsorption(p);e.setCancelled(false);resurrections.put(e,new Resurrection(p,key,old,oldCurse,state.until(p.getUniqueId(),key),physical,e.getHand()));
  }
  @EventHandler(priority=EventPriority.MONITOR) public void resurrected(EntityResurrectEvent e){
    Resurrection r=resurrections.remove(e);if(r==null)return;
    if(e.isCancelled()){state.deadline(r.player.getUniqueId(),r.ability,r.oldCooldown);state.deadline(r.player.getUniqueId(),"totem_lock",r.oldCurse);state.flushSync();return;}
    recovering.add(r.player.getUniqueId());Bukkit.getScheduler().runTask(plugin,()->{
      Player p=r.player;recovering.remove(p.getUniqueId());if(!p.isOnline()||p.isDead())return;
      if(r.ability.equals("sovereign-second-life"))p.setHealth(p.getAttribute(Attribute.MAX_HEALTH).getValue());
      // Native resurrection supplies the normal 8 absorption HP and effects.
      // Refund a physical Totem if native code consumed it for this gear save.
      if(r.physical!=null&&r.physical.getType()==Material.TOTEM_OF_UNDYING){ItemStack now=p.getInventory().getItem(r.hand);int expected=r.physical.getAmount()-1;
        if(expected==0&&(now==null||now.getType().isAir())||now!=null&&now.isSimilar(r.physical)&&now.getAmount()==expected)p.getInventory().setItem(r.hand,r.physical);
        else plugin.getLogger().warning("A concurrent inventory edit prevented automatic Totem refund for "+p.getUniqueId());
      }
      p.sendActionBar(r.ability.equals("sovereign-blessing")?"§6Sovereign Blessing saved you":"§6Sovereign Second Life restored you");
      healthCheckLater(p);
    });
  }
  String report(Player p){Loadout l=loadout(p);return "Set: "+(l.full==null?"none":l.full+" 4/4")+"; hand: "+l.hand+"; shield synergy: "+imperialShield(p)+"; Blessing "+(state.remaining(p.getUniqueId(),"sovereign-blessing")+999)/1000+"s; Second Life "+(state.remaining(p.getUniqueId(),"sovereign-second-life")+999)/1000+"s; Totem lock "+(state.remaining(p.getUniqueId(),"totem_lock")+999)/1000+"s";}
  String hudValue(UUID player,String key){return hud.getOrDefault(player,Map.of()).getOrDefault(key,key.equals("active")||key.endsWith("_active")?"false":"");}
  private void updateHud(Player p){
    Map<String,String> values=new HashMap<>();List<String[]> rows=new ArrayList<>();Loadout l=loadout(p);
    if(enabled()&&rules.getBoolean("hud.enabled",true)&&!p.isDead()){
      if(imperialShield(p)){hudRow(rows,p,IMPERIAL,"sovereign-blessing","Blessing","shield");hudRow(rows,p,IMPERIAL,"sovereign-second-life","Second Life","heart");}
      if(IMPERIAL.equals(l.full))hudRow(rows,p,IMPERIAL,"turtles-last-stand","Turtle Guard","shield");
      if(DARK.equals(l.full))hudRow(rows,p,DARK,"last-dominion","Last Dominion","heart");
      if(is(l.hand,DARK,"bow"))hudRow(rows,p,DARK,"thunderstrike","Thunderstrike","bolt");
      if(HERO.equals(l.full)&&is(l.hand,HERO,"sword"))hudRow(rows,p,HERO,"shieldforge","Shieldforge","shield");
      if(CURSED.equals(l.full)&&is(l.hand,CURSED,"sword"))hudRow(rows,p,CURSED,"final-annotation","Annotation","book");
      if(IMPERIAL.equals(l.full)&&is(l.hand,IMPERIAL,"sword"))hudRow(rows,p,IMPERIAL,"imperial-verdict","Imperial Verdict","sword");
      if(is(l.hand,DRAGON,"sword")&&on(DRAGON,"dragonrend"))rows.add(new String[]{"Dragonrend","<aqua>"+pct(DRAGON,"dragonrend","chance")+" PROC","sword"});
      if(is(l.hand,CURSED,"sword")&&on(CURSED,"blinding-script"))rows.add(new String[]{"Blinding Script","<green>ON","book"});
      if(HERO.equals(l.full)&&on(HERO,"astral-aegis"))rows.add(new String[]{"Astral Aegis","<green>ACTIVE","shield"});
      hudLock(rows,p,IMPERIAL,"sovereigns-curse","totem_lock","Totem Seal","lock");hudLock(rows,p,IMPERIAL,"sovereigns-commitment","pearl_lock","Pearl Lock","lock");hudLock(rows,p,CURSED,"forbidden-dependency","healing_lock","Healing Lock","lock");hudLock(rows,p,DRAGON,"hunters-vulnerability","hunted","Hunted","sword");hudLock(rows,p,DARK,"broken-concentration","broken_concentration","Broken Focus","bow");
    }
    values.put("active",String.valueOf(!rows.isEmpty()));for(int i=0;i<Math.min(6,rows.size());i++){String prefix="slot"+(i+1)+"_";String[] row=rows.get(i);values.put(prefix+"active","true");values.put(prefix+"name",row[0]);values.put(prefix+"state",row[1]);values.put(prefix+"type",row[2]);}hud.put(p.getUniqueId(),Map.copyOf(values));
  }
  private String timer(Player p,String key){long seconds=(state.remaining(p.getUniqueId(),key)+999)/1000;return seconds==0?"<green>READY":seconds>=60?"<gold>"+(seconds/60)+":"+String.format(java.util.Locale.ROOT,"%02d",seconds%60):"<gold>"+seconds+"s";}
  private void hudRow(List<String[]> rows,Player p,String set,String ability,String name,String type){if(on(set,ability))rows.add(new String[]{name,timer(p,ability),type});}
  private void hudLock(List<String[]> rows,Player p,String set,String ability,String key,String name,String type){if(on(set,ability)&&!ready(p,key))rows.add(new String[]{name,timer(p,key).replace("<gold>","<red>"),type});}
  Set<String> settingKeys(){Set<String> result=new TreeSet<>();for(String k:rules.getKeys(true))if(!k.startsWith("profiles.")&&!rules.isConfigurationSection(k))result.add(k);return result;}
  Object setting(String key){return rules.get(key);}
  void resetCooldowns(Player p){state.reset(p.getUniqueId());combos.remove(p.getUniqueId());state.flushSync();}
  Set<String> profileKeys(){return rules.getConfigurationSection("profiles").getKeys(false);}
  String findProfile(String set,String part){for(String key:profileKeys())if(set.equals(rules.getString("profiles."+key+".set"))&&part.equals(rules.getString("profiles."+key+".piece")))return key;return null;}
  static String setName(String s){return switch(s.toLowerCase(Locale.ROOT)){case "dragon","dragonslayer","dragon_fossil"->DRAGON;case "dark","darklord","dark_lord","dark_metal"->DARK;case "hero","star_metal"->HERO;case "cursed","archivist","cursed_archivist"->CURSED;case "imperial","drakegoat","imperial_drakegoat"->IMPERIAL;default->throw new IllegalArgumentException("Unknown set: "+s);};}
  void changeSetting(String key,String value)throws Exception{
    if(!settingKeys().contains(key))throw new IllegalArgumentException("Unknown editable setting: "+key);
    Object old=rules.get(key),parsed=old instanceof Boolean?switch(value.toLowerCase(Locale.ROOT)){case "true"->true;case "false"->false;default->throw new IllegalArgumentException("Expected true or false");}:old instanceof Number?Double.valueOf(value):value;
    YamlConfiguration next=new YamlConfiguration();next.load(configFile.toFile());next.set(key,parsed);
    Path backup=plugin.getDataFolder().toPath().resolve("ability-config-backups").resolve(System.currentTimeMillis()+"-abilities.yml");Files.createDirectories(backup.getParent());Files.copy(configFile,backup);
    Path tmp=Files.createTempFile(configFile.getParent(),".abilities-",".tmp");Files.writeString(tmp,next.saveToString());Files.move(tmp,configFile,StandardCopyOption.REPLACE_EXISTING);
    try{reload();}catch(Exception invalid){Files.copy(backup,configFile,StandardCopyOption.REPLACE_EXISTING);reload();throw invalid;}
  }
  @Override public void close(){for(Player p:Bukkit.getOnlinePlayers()){clearAbsorption(p);var a=p.getAttribute(Attribute.MAX_HEALTH);if(a.getModifier(healthKey)!=null)a.removeModifier(a.getModifier(healthKey));if(p.getHealth()>a.getValue())p.setHealth(a.getValue());}state.close();}
}
