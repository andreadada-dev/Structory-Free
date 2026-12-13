package me.mrbast.structory.util;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Region-safe viewer snapshots. Never read a foreign player or load a chunk
 * while rendering. Update only when a player's block/world changes. */
public final class ParticleVisibility implements Listener {
    private record Viewer(UUID id,UUID world,int x,int y,int z){}
    private static final Map<UUID,Viewer> viewers=new ConcurrentHashMap<>();
    private static final Map<SpatialIndex.ChunkKey,Set<Viewer>> chunks=new ConcurrentHashMap<>();
    private static volatile boolean initialized;
    private ParticleVisibility(){}
    public static void install(JavaPlugin plugin){
        plugin.getServer().getPluginManager().registerEvents(new ParticleVisibility(),plugin);
        for(Player player:plugin.getServer().getOnlinePlayers())
            SchedulerUtil.entity(player,()->update(player.getUniqueId(),player.getLocation()));
        initialized=true;
    }
    public static synchronized void clear(){initialized=false;viewers.clear();chunks.clear();}
    private static synchronized void remove(UUID id){
        Viewer v=viewers.remove(id);if(v==null)return;
        SpatialIndex.ChunkKey key=new SpatialIndex.ChunkKey(v.world,v.x>>4,v.z>>4);
        Set<Viewer> set=chunks.get(key);if(set!=null){set.remove(v);if(set.isEmpty())chunks.remove(key,set);}
    }
    private static void update(UUID id,Location location){
        if(location==null||location.getWorld()==null)return;
        Viewer v=new Viewer(id,location.getWorld().getUID(),location.getBlockX(),location.getBlockY(),location.getBlockZ());
        if(v.equals(viewers.get(id)))return;
        synchronized(ParticleVisibility.class){
            if(v.equals(viewers.get(id)))return;
            remove(id);viewers.put(id,v);
            chunks.computeIfAbsent(new SpatialIndex.ChunkKey(v.world,v.x>>4,v.z>>4),k->ConcurrentHashMap.newKeySet()).add(v);
        }
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void move(PlayerMoveEvent e){update(e.getPlayer().getUniqueId(),e.getTo());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void teleport(PlayerTeleportEvent e){update(e.getPlayer().getUniqueId(),e.getTo());}
    @EventHandler(priority=EventPriority.MONITOR) public void join(PlayerJoinEvent e){update(e.getPlayer().getUniqueId(),e.getPlayer().getLocation());}
    @EventHandler(priority=EventPriority.MONITOR) public void quit(PlayerQuitEvent e){remove(e.getPlayer().getUniqueId());}
    @EventHandler(priority=EventPriority.MONITOR) public void world(PlayerChangedWorldEvent e){update(e.getPlayer().getUniqueId(),e.getPlayer().getLocation());}
    @EventHandler(priority=EventPriority.MONITOR) public void respawn(PlayerRespawnEvent e){update(e.getPlayer().getUniqueId(),e.getRespawnLocation());}
    public static int stride(double squaredDistance){
        if(squaredDistance<=256)return 1;if(squaredDistance<=1024)return 2;
        if(squaredDistance<=2304)return 4;if(squaredDistance<=4096)return 8;return 0;
    }
    public static int nearestStride(Location origin,double extent){
        if(origin==null||origin.getWorld()==null)return 0;
        if(!initialized)return 1;
        double padding=Math.max(0,Math.min(128,extent))+2;
        double radius=64+padding,best=Double.POSITIVE_INFINITY;
        UUID world=origin.getWorld().getUID();
        int x0=(int)Math.floor((origin.getX()-radius)/16),x1=(int)Math.floor((origin.getX()+radius)/16);
        int z0=(int)Math.floor((origin.getZ()-radius)/16),z1=(int)Math.floor((origin.getZ()+radius)/16);
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
            Set<Viewer> set=chunks.get(new SpatialIndex.ChunkKey(world,x,z));if(set==null)continue;
            for(Viewer v:set){
                double dx=v.x-origin.getX(),dy=v.y-origin.getY(),dz=v.z-origin.getZ();
                double d=Math.max(0,Math.sqrt(dx*dx+dy*dy+dz*dz)-padding);
                best=Math.min(best,d*d);if(best<=256)return 1;
            }
        }
        return stride(best);
    }
    public static int viewerCount(){return viewers.size();}
}
