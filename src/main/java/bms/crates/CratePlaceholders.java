package bms.crates;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/** Placeholder reads immutable, precomputed snapshots; never touches Bukkit off-thread. */
final class CratePlaceholders extends PlaceholderExpansion {
  private final CrateAbilities abilities;
  CratePlaceholders(CrateAbilities abilities){this.abilities=abilities;}
  @Override public String getIdentifier(){return "bmscrate";}
  @Override public String getAuthor(){return "BMS";}
  @Override public String getVersion(){return "1.3.1";}
  @Override public boolean persist(){return true;}
  @Override public String onRequest(OfflinePlayer player,String params){return player==null?"":abilities.hudValue(player.getUniqueId(),params);}
}
