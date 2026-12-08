package bms.crates;

/** Small deterministic rules shared by runtime and regression tests. */
final class AbilityMath {
  static double creditedDamage(double finalDamage,double healthBefore){return Math.max(0,Math.min(finalDamage,healthBefore));}
  static double healing(double credited,double fraction,double health,double max){return Math.max(0,Math.min(credited*fraction,max-health));}
  static double bowBonus(boolean fullAtLaunch,boolean fullAtHit,boolean concentration,boolean matching,double set,double bow){return fullAtLaunch&&fullAtHit?((concentration?set:0)+(matching?bow:0)):0;}
  static String resurrection(boolean eligible,boolean blessingReady,boolean secondReady){return !eligible?null:blessingReady?"sovereign_blessing":secondReady?"sovereign_second_life":null;}
  static boolean fullSet(String[] sets,String[] slots){
    if(sets.length!=4||slots.length!=4||sets[0]==null)return false;
    String[] expected={"helmet","chestplate","leggings","boots"};
    for(int i=0;i<4;i++)if(!sets[0].equals(sets[i])||!expected[i].equals(slots[i]))return false;
    return true;
  }
}
