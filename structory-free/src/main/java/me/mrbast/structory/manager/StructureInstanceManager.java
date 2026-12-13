package me.mrbast.structory.manager;

import me.mrbast.structory.config.SingleStructureInstanceConfig;
import me.mrbast.structory.structure.StructureInstance;
import me.mrbast.structory.structure.grief.StructureProtection;
import me.mrbast.structory.util.SchedulerUtil;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

public class StructureInstanceManager {

    private static final StructureInstanceManager instance = new StructureInstanceManager();
    public static StructureInstanceManager getInstance() { return instance; }

    private final Map<UUID, StructureInstance> structureInstances = new ConcurrentHashMap<>();

    private final me.mrbast.structory.util.SpatialIndex<StructureInstance,me.mrbast.structory.structure.Structure> index=new me.mrbast.structory.util.SpatialIndex<>();
    private StructureInstanceManager() {}

    public synchronized void register(StructureInstance instance) {
        StructureInstance old=structureInstances.put(instance.getData().getUUID(), instance);
        if(old!=null)index.remove(old);
        reindex(instance);
    }

    public synchronized void clear(){
        structureInstances.values().forEach(StructureProtection.getInstance()::disable);
        structureInstances.clear();index.clear();
    }

    public synchronized void delete(StructureInstance instance) {
        if(!structureInstances.remove(instance.getData().getUUID(),instance))return;
        index.remove(instance);
        StructureProtection.getInstance().disable(instance);
        SchedulerUtil.async(() -> new SingleStructureInstanceConfig(instance).delete());
    }

    public synchronized void reindex(StructureInstance instance){
        if(structureInstances.get(instance.getData().getUUID())!=instance)return;
        var data=instance.getData();
        index.put(instance,data.getStructure(),data.getCenter(),data.getMainBlockLocation());
    }
    public Collection<StructureInstance> byTemplate(me.mrbast.structory.structure.Structure structure){return index.template(structure);}
    public Optional<StructureInstance> atMainBlock(org.bukkit.Location location){
        return index.block(location).stream().filter(i->i.getData().getMainBlockLocation().equals(location)).findAny();
    }
    public Collection<StructureInstance> nearby(org.bukkit.Location location,double radius){return index.nearby(location,radius);}
    public int indexedInstances(){return index.size();}
    public int indexedChunks(){return index.chunkCount();}
    public Collection<StructureInstance> getFiltered(Predicate<StructureInstance> filter) {
        return structureInstances.values().stream().filter(filter).collect(Collectors.toSet());
    }

    public Optional<StructureInstance> get(UUID uuid) {
        return Optional.ofNullable(structureInstances.get(uuid));
    }
}
