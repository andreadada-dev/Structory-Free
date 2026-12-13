package me.mrbast.structory.util;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import java.util.Collection;

/** Cosmetic distance policy; no effect on production, permissions or items.
 * Query nearby players on the owning region. Never enumerate all server players. */
public final class ParticleVisibility {
    private ParticleVisibility(){}
    public static int stride(double squaredDistance){
        if(squaredDistance<=16*16)return 1;
        if(squaredDistance<=32*32)return 2;
        if(squaredDistance<=48*48)return 4;
        if(squaredDistance<=64*64)return 8;
        return 0;
    }
    public static int nearestStride(Location origin,double extent){
        if(origin==null||origin.getWorld()==null)return 0;
        // Nearby entity queries may touch foreign Folia regions. Preserve
        // existing rendering on Folia until a region-safe viewer index exists.
        if(SchedulerUtil.isFolia())return 1;
        double radius=64+Math.max(0,Math.min(128,extent));
        double best=Double.POSITIVE_INFINITY;
        for(var entity:origin.getWorld().getNearbyEntities(origin,radius,radius,radius,e->e instanceof Player)){
            double distance=Math.max(0,Math.sqrt(entity.getLocation().distanceSquared(origin))-Math.max(0,extent));
            best=Math.min(best,distance*distance);
        }
        return stride(best);
    }
}
