package me.mrbast.structory.util;

import org.bukkit.Location;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** World-aware index with reverse membership. Updates are serialized; reads
 * use concurrent maps. No world/chunk loading or mutable Location keys. */
public final class SpatialIndex<T,K> {
    public record BlockKey(UUID world,int x,int y,int z) {
        public static BlockKey of(Location l){return new BlockKey(l.getWorld().getUID(),l.getBlockX(),l.getBlockY(),l.getBlockZ());}
    }
    public record ChunkKey(UUID world,int x,int z) {
        public static ChunkKey of(Location l){return new ChunkKey(l.getWorld().getUID(),l.getBlockX()>>4,l.getBlockZ()>>4);}
    }
    private record Entry<K>(K template,BlockKey block,ChunkKey chunk){}
    private final Map<T,Entry<K>> reverse=new ConcurrentHashMap<>();
    private final Map<K,Set<T>> templates=new ConcurrentHashMap<>();
    private final Map<BlockKey,Set<T>> blocks=new ConcurrentHashMap<>();
    private final Map<ChunkKey,Set<T>> chunks=new ConcurrentHashMap<>();
    public synchronized void put(T value,K template,Location center,Location main){
        remove(value);
        if(template==null||center==null||center.getWorld()==null||main==null||main.getWorld()==null)return;
        put(value,template,BlockKey.of(main),ChunkKey.of(center));
    }
    public synchronized void put(T value,K template,BlockKey block,ChunkKey chunk){
        remove(value);
        if(template==null||block==null||chunk==null)return;
        Entry<K> entry=new Entry<>(template,block,chunk);
        reverse.put(value,entry);
        templates.computeIfAbsent(template,k->ConcurrentHashMap.newKeySet()).add(value);
        blocks.computeIfAbsent(entry.block,k->ConcurrentHashMap.newKeySet()).add(value);
        chunks.computeIfAbsent(entry.chunk,k->ConcurrentHashMap.newKeySet()).add(value);
    }
    public synchronized void remove(T value){
        Entry<K> e=reverse.remove(value);if(e==null)return;
        removeFrom(templates,e.template,value);removeFrom(blocks,e.block,value);removeFrom(chunks,e.chunk,value);
    }
    private static <K,T> void removeFrom(Map<K,Set<T>> map,K key,T value){
        Set<T> values=map.get(key);if(values!=null){values.remove(value);if(values.isEmpty())map.remove(key,values);}
    }
    public Collection<T> template(K key){return view(templates.get(key));}
    public Collection<T> block(Location loc){return loc==null||loc.getWorld()==null?List.of():block(BlockKey.of(loc));}
    public Collection<T> block(BlockKey key){return view(blocks.get(key));}
    private static <T> Collection<T> view(Set<T> s){return s==null?List.of():Collections.unmodifiableSet(s);}
    public Collection<T> nearby(Location loc,double radius){
        if(loc==null||loc.getWorld()==null||!Double.isFinite(radius)||radius<0)return List.of();
        UUID world=loc.getWorld().getUID();
        int x0=(int)Math.floor((loc.getX()-radius)/16),x1=(int)Math.floor((loc.getX()+radius)/16);
        int z0=(int)Math.floor((loc.getZ()-radius)/16),z1=(int)Math.floor((loc.getZ()+radius)/16);
        long area=((long)x1-x0+1)*((long)z1-z0+1);
        List<T> result=new ArrayList<>();
        if(area>4096||area<0){
            chunks.forEach((k,v)->{if(k.world.equals(world)&&k.x>=x0&&k.x<=x1&&k.z>=z0&&k.z<=z1)result.addAll(v);});
        }else for(long x=x0;x<=x1;x++)for(long z=z0;z<=z1;z++){
            Set<T> values=chunks.get(new ChunkKey(world,(int)x,(int)z));if(values!=null)result.addAll(values);
        }
        return result;
    }
    public synchronized void clear(){reverse.clear();templates.clear();blocks.clear();chunks.clear();}
    public int size(){return reverse.size();}
    public int chunkCount(){return chunks.size();}
}
