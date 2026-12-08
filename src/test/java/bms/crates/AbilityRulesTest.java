package bms.crates;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

public class AbilityRulesTest {
  static int assertions;
  static void yes(boolean value,String label){if(!value)throw new AssertionError(label);assertions++;}
  static void near(double a,double b,String label){yes(Math.abs(a-b)<1e-8,label+": "+a+" != "+b);}
  public static void main(String[] args)throws Exception{
    yes(AbilityMath.fullSet(new String[]{"hero","hero","hero","hero"},new String[]{"helmet","chestplate","leggings","boots"}),"full matching set");
    yes(!AbilityMath.fullSet(new String[]{"hero","hero","hero","dark_lord"},new String[]{"helmet","chestplate","leggings","boots"}),"mixed set excluded");
    yes(!AbilityMath.fullSet(new String[]{"hero","hero","hero",null},new String[]{"helmet","chestplate","leggings",null}),"partial set excluded");
    yes(!AbilityMath.fullSet(new String[]{"hero","hero","hero","hero"},new String[]{"boots","chestplate","leggings","helmet"}),"wrong slots excluded");
    near(AbilityMath.bowBonus(true,true,true,true,.2,.05),.25,"bow percentages additive");
    near(AbilityMath.bowBonus(true,true,false,true,.2,.05),.05,"broken concentration retains bow's five points");
    near(AbilityMath.bowBonus(false,true,true,true,.2,.05),0,"no set swapping launch exploit");
    near(AbilityMath.bowBonus(true,false,true,true,.2,.05),0,"set required at impact");
    near(AbilityMath.healing(AbilityMath.creditedDamage(100,4),.25,10,28),1,"overkill excluded from leech");
    near(AbilityMath.healing(20,.25,27,28),1,"healing capped to actual missing HP");
    near(AbilityMath.healing(20,.25,28,28),0,"no overhealing");
    yes("sovereign_blessing".equals(AbilityMath.resurrection(true,true,true)),"Blessing priority");
    yes("sovereign_second_life".equals(AbilityMath.resurrection(true,false,true)),"Second Life while Blessing cooling");
    yes("sovereign_blessing".equals(AbilityMath.resurrection(true,true,false)),"Blessing while Second Life cooling");
    yes(AbilityMath.resurrection(true,false,false)==null,"no save when both cooling");
    yes(AbilityMath.resurrection(false,true,true)==null,"both armor and shield required");
    AtomicLong time=new AtomicLong(1000);UUID id=UUID.randomUUID();Path file=Path.of(args[0]).resolve("ability-state.yml");
    try(AbilityStateStore state=new AbilityStateStore(file,time::get)){
      state.start(id,"sovereign-blessing",300);state.start(id,"totem_lock",600);state.flushSync();
      yes(!state.ready(id,"sovereign-blessing"),"Blessing starts own cooldown");yes(state.ready(id,"sovereign-second-life"),"Second Life unaffected");
      time.set(2000);state.start(id,"sovereign-second-life",300);state.flushSync();
    }
    try(AbilityStateStore state=new AbilityStateStore(file,time::get)){
      yes(!state.ready(id,"sovereign-blessing")&&!state.ready(id,"sovereign-second-life"),"cooldowns survive store restart");
      time.set(301500);yes(state.ready(id,"sovereign-blessing")&&!state.ready(id,"sovereign-second-life"),"independent expiry after restart");
      yes(!state.ready(id,"totem_lock"),"Totem curse outlasts first cooldown");
    }
    Path broken=file.resolveSibling("broken.yml");Files.writeString(broken,"players: [invalid");boolean refused=false;
    try{new AbilityStateStore(broken,time::get);}catch(Exception e){refused=true;}
    yes(refused&&Files.readString(broken).equals("players: [invalid"),"unreadable state refused without overwrite");
    System.out.println("PASS "+assertions+" deterministic ability/state assertions");
  }
}
