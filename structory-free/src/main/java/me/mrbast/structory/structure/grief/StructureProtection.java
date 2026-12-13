package me.mrbast.structory.structure.grief;

import me.mrbast.structory.structure.StructureInstance;
import org.bukkit.Location;
import org.bukkit.Material;


import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

public class StructureProtection {


    private static final StructureProtection INSTANCE = new StructureProtection();
    public static StructureProtection getInstance() {return INSTANCE;}

    private StructureProtection() {}


    private final Map<Location, StructureInstance> blocks = new ConcurrentHashMap<>();

    private final Map<StructureInstance,java.util.Set<Location>> reverse=new ConcurrentHashMap<>();
    public synchronized void add(Location location, StructureInstance structure) {
        Location key=location.clone();StructureInstance old=blocks.put(key,structure);
        if(old!=null&&old!=structure){var entries=reverse.get(old);if(entries!=null){entries.remove(key);if(entries.isEmpty())reverse.remove(old);}}
        reverse.computeIfAbsent(structure,k->ConcurrentHashMap.newKeySet()).add(key);
    }

    public synchronized void disable(StructureInstance instance) {
        var entries=reverse.remove(instance);if(entries!=null)for(Location key:entries)blocks.remove(key,instance);
    }

    public StructureInstance get(Location location) {
        return blocks.get(location);
    }
}
