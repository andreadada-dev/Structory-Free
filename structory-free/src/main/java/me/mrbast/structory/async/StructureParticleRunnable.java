package me.mrbast.structory.async;

import me.mrbast.structory.particle.AltarParticle;
import me.mrbast.structory.structure.Structure;
import me.mrbast.structory.util.SchedulerUtil;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class StructureParticleRunnable implements Runnable {

    private final Map<Structure, AltarParticle> observers = new ConcurrentHashMap<>();

    protected StructureParticleRunnable() {
    }

    public void addObserver(final Structure structure, final AltarParticle particle) {
        observers.put(structure, particle);
    }

    public void removeObserver(Structure observer) {
        observers.remove(observer);
    }

    public void clear() {
        observers.clear();
    }

    public int size() {
        return observers.size();
    }

    @Override
    public void run() {
        observers.forEach((structure, particle) ->
                structure.getInstances().forEach(instance -> {
                    org.bukkit.Location center = instance.getData().getCenter();
                    if(center==null||center.getWorld()==null||me.mrbast.structory.util.ParticleVisibility.nearestStride(center,16)==0)return;
                    SchedulerUtil.region(center, () -> {
                        if(center.getWorld().isChunkLoaded(center.getBlockX()>>4,center.getBlockZ()>>4)&&
                                me.mrbast.structory.manager.StructureInstanceManager.getInstance().get(instance.getData().getUUID()).orElse(null)==instance&&me.mrbast.structory.util.ParticleVisibility.nearestStride(center,16)>0)particle.show(center);
                    });
                }));
    }
}
