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
    private static final class Viewer {
        private final UUID id;
        private final UUID world;
        private final int x;
        private final int y;
        private final int z;
        private final Player player;
        Viewer(UUID id, UUID world, int x, int y, int z, Player player) {
            this.id = id;
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.player = player;
        }
        public UUID id() { return id; }
        public UUID world() { return world; }
        public int x() { return x; }
        public int y() { return y; }
        public int z() { return z; }
        public Player player() { return player; }
        @Override public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Viewer)) return false;
            Viewer that = (Viewer) other;
            return Objects.equals(id, that.id) && Objects.equals(world, that.world) && x == that.x && y == that.y && z == that.z && Objects.equals(player, that.player);
        }
        @Override public int hashCode() { return 31 * (31 * (31 * (31 * (31 * (Objects.hashCode(id)) + Objects.hashCode(world)) + x) + y) + z) + Objects.hashCode(player); }
        @Override public String toString() { return "Viewer[" + "id=" + id + ", " + "world=" + world + ", " + "x=" + x + ", " + "y=" + y + ", " + "z=" + z + ", " + "player=" + player + "]"; }
    }
    public static final class Audience {
        private final UUID id;
        private final Player player;
        private final int stride;
        public Audience(UUID id, Player player, int stride) {
            this.id = id;
            this.player = player;
            this.stride = stride;
        }
        public UUID id() { return id; }
        public Player player() { return player; }
        public int stride() { return stride; }
        @Override public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Audience)) return false;
            Audience that = (Audience) other;
            return Objects.equals(id, that.id) && Objects.equals(player, that.player) && stride == that.stride;
        }
        @Override public int hashCode() { return 31 * (31 * (Objects.hashCode(id)) + Objects.hashCode(player)) + stride; }
        @Override public String toString() { return "Audience[" + "id=" + id + ", " + "player=" + player + ", " + "stride=" + stride + "]"; }
    }
    private static final Map<UUID,Viewer> viewers=new ConcurrentHashMap<>();
    private static final Map<UUID,Set<Viewer>> worlds=new ConcurrentHashMap<>();
    private static final Map<SpatialIndex.ChunkKey,Set<Viewer>> chunks=new ConcurrentHashMap<>();
    private static volatile boolean initialized;
    private ParticleVisibility(){}
    public static void install(JavaPlugin plugin){
        plugin.getServer().getPluginManager().registerEvents(new ParticleVisibility(),plugin);
        for(Player player:plugin.getServer().getOnlinePlayers())
            SchedulerUtil.entity(player,()->update(player,player.getLocation()));
        initialized=true;
    }
    public static synchronized void clear(){initialized=false;viewers.clear();chunks.clear();worlds.clear();}
    private static synchronized void remove(UUID id){
        Viewer v=viewers.remove(id);if(v==null)return;
        SpatialIndex.ChunkKey key=new SpatialIndex.ChunkKey(v.world,v.x>>4,v.z>>4);
        Set<Viewer> set=chunks.get(key);if(set!=null){set.remove(v);if(set.isEmpty())chunks.remove(key,set);}
        Set<Viewer> world=worlds.get(v.world);if(world!=null){world.remove(v);if(world.isEmpty())worlds.remove(v.world,world);}
    }
    private static void update(Player player,Location location){
        if(location==null||location.getWorld()==null)return;
        UUID id=player.getUniqueId();
        Viewer v=new Viewer(id,location.getWorld().getUID(),location.getBlockX(),location.getBlockY(),location.getBlockZ(),player);
        if(v.equals(viewers.get(id)))return;
        synchronized(ParticleVisibility.class){
            if(v.equals(viewers.get(id)))return;
            remove(id);viewers.put(id,v);
            chunks.computeIfAbsent(new SpatialIndex.ChunkKey(v.world,v.x>>4,v.z>>4),k->ConcurrentHashMap.newKeySet()).add(v);
            worlds.computeIfAbsent(v.world,k->ConcurrentHashMap.newKeySet()).add(v);
        }
    }
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void move(PlayerMoveEvent e){update(e.getPlayer(),e.getTo());}
    @EventHandler(priority=EventPriority.MONITOR,ignoreCancelled=true) public void teleport(PlayerTeleportEvent e){update(e.getPlayer(),e.getTo());}
    @EventHandler(priority=EventPriority.MONITOR) public void join(PlayerJoinEvent e){update(e.getPlayer(),e.getPlayer().getLocation());}
    @EventHandler(priority=EventPriority.MONITOR) public void quit(PlayerQuitEvent e){remove(e.getPlayer().getUniqueId());}
    @EventHandler(priority=EventPriority.MONITOR) public void world(PlayerChangedWorldEvent e){update(e.getPlayer(),e.getPlayer().getLocation());}
    @EventHandler(priority=EventPriority.MONITOR) public void respawn(PlayerRespawnEvent e){update(e.getPlayer(),e.getRespawnLocation());}
    public static int stride(double squaredDistance){
        if(squaredDistance<=256)return 1;if(squaredDistance<=1024)return 2;
        if(squaredDistance<=2304)return 4;if(squaredDistance<=4096)return 8;return 0;
    }
    private static int viewerStride(Viewer v,Location origin,double padding){
        double dx=v.x-origin.getX(),dy=v.y-origin.getY(),dz=v.z-origin.getZ();
        double d=Math.max(0,Math.sqrt(dx*dx+dy*dy+dz*dz)-padding);return stride(d*d);
    }
    private static Collection<Viewer> candidates(Location origin,double radius){
        UUID world=origin.getWorld().getUID();Set<Viewer> all=worlds.get(world);
        if(all==null||all.isEmpty())return Collections.emptyList();
        int x0=(int)Math.floor((origin.getX()-radius)/16),x1=(int)Math.floor((origin.getX()+radius)/16);
        int z0=(int)Math.floor((origin.getZ()-radius)/16),z1=(int)Math.floor((origin.getZ()+radius)/16);
        long area=((long)x1-x0+1)*((long)z1-z0+1);
        // In sparse worlds, examining a handful of viewers is cheaper than
        // allocating and probing a hundred empty chunk keys.
        if(all.size()<=area)return all;
        List<Viewer> result=new ArrayList<>();
        for(int x=x0;x<=x1;x++)for(int z=z0;z<=z1;z++){
            Set<Viewer> set=chunks.get(new SpatialIndex.ChunkKey(world,x,z));if(set!=null)result.addAll(set);
        }
        return result;
    }
    public static int nearestStride(Location origin,double extent){
        if(origin==null||origin.getWorld()==null)return 0;if(!initialized)return 1;
        double padding=Math.max(0,Math.min(128,extent))+2;
        int best=0;
        for(Viewer v:candidates(origin,64+padding)){
            int step=viewerStride(v,origin,padding);
            if(step==1)return 1;if(step>0&&(best==0||step<best))best=step;
        }
        return best;
    }
    /** The returned entity is only a scheduler handle; callers must not read
     * its live world/location until executing on its owning entity scheduler. */
    public static List<Audience> audience(Location origin,double extent){
        if(origin==null||origin.getWorld()==null)return Collections.emptyList();
        double padding=Math.max(0,Math.min(128,extent))+2;
        List<Audience> result=new ArrayList<>();
        for(Viewer v:candidates(origin,64+padding)){
            int step=viewerStride(v,origin,padding);
            if(step>0)result.add(new Audience(v.id,v.player,step));
        }
        return Collections.unmodifiableList(new ArrayList<>(result));
    }
    public static int viewerCount(){return viewers.size();}
}
