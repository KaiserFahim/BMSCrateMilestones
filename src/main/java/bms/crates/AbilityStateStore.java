package bms.crates;

import org.bukkit.configuration.file.YamlConfiguration;
import java.nio.file.*;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.LongSupplier;

/** UUID deadlines are independent of inventories, death and reconnects. */
final class AbilityStateStore implements AutoCloseable {
  private final Path file;
  private final LongSupplier clock;
  private final Map<UUID,Map<String,Long>> states=new HashMap<>();
  private final ExecutorService writer=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"BMS-CrateAbility-State");t.setDaemon(true);return t;});
  private boolean dirty;
  private volatile RuntimeException lastFailure;
  AbilityStateStore(Path file,LongSupplier clock)throws Exception{
    this.file=file;this.clock=clock;
    if(Files.exists(file)){
      YamlConfiguration yaml=new YamlConfiguration();yaml.load(file.toFile());
      var players=yaml.getConfigurationSection("players");
      if(players!=null)for(String id:players.getKeys(false)){
        UUID uuid=UUID.fromString(id);var section=players.getConfigurationSection(id);Map<String,Long> values=new HashMap<>();
        for(String key:section.getKeys(false))if(section.getLong(key)>clock.getAsLong())values.put(key,section.getLong(key));
        if(!values.isEmpty())states.put(uuid,values);
      }
    }
  }
  long now(){return clock.getAsLong();}
  long until(UUID id,String key){return states.getOrDefault(id,Map.of()).getOrDefault(key,0L);}
  boolean ready(UUID id,String key){return until(id,key)<=now();}
  long remaining(UUID id,String key){return Math.max(0,until(id,key)-now());}
  void deadline(UUID id,String key,long value){states.computeIfAbsent(id,k->new HashMap<>()).put(key,value);dirty=true;}
  void start(UUID id,String key,double seconds){deadline(id,key,now()+Math.round(seconds*1000));}
  void reset(UUID id){states.remove(id);dirty=true;}
  private String snapshot(){
    long now=now();YamlConfiguration yaml=new YamlConfiguration();
    for(var player:states.entrySet())for(var value:player.getValue().entrySet())if(value.getValue()>now)yaml.set("players."+player.getKey()+"."+value.getKey(),value.getValue());
    dirty=false;return yaml.saveToString();
  }
  private void write(String text){
    try{
      Files.createDirectories(file.getParent());Path tmp=Files.createTempFile(file.getParent(),".ability-state-",".tmp");
      try{
        byte[] bytes=text.getBytes(StandardCharsets.UTF_8);
        try(var channel=FileChannel.open(tmp,StandardOpenOption.WRITE)){var buffer=java.nio.ByteBuffer.wrap(bytes);while(buffer.hasRemaining())channel.write(buffer);channel.force(true);}
        if(Files.exists(file))Files.copy(file,file.resolveSibling(file.getFileName()+".previous"),StandardCopyOption.REPLACE_EXISTING);
        try{Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);}
      }finally{Files.deleteIfExists(tmp);}
      lastFailure=null;
    }catch(Exception e){lastFailure=new IllegalStateException("Ability cooldown state could not be persisted",e);throw lastFailure;}
  }
  void flushAsync(){if(dirty){String text=snapshot();writer.submit(()->write(text));}}
  void flushSync(){
    try{String text=snapshot();writer.submit(()->write(text)).get(10,TimeUnit.SECONDS);}
    catch(Exception e){throw new IllegalStateException("Refusing an unpersisted Sovereign resurrection",e);}
  }
  RuntimeException failure(){return lastFailure;}
  @Override public void close(){flushSync();writer.shutdown();}
}
