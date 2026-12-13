package me.mrbast.structory.manager;

import me.mrbast.structory.structure.Structure;
import org.bukkit.NamespacedKey;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.concurrent.ConcurrentHashMap;

public class StructureManager {


    private static final StructureManager instance = new StructureManager();
    public static StructureManager getInstance() { return instance; }

    private StructureManager() { }

    private final Map<NamespacedKey, Structure> structures = new ConcurrentHashMap<>();
    private final Map<org.bukkit.Material,Set<Structure>> activation=new ConcurrentHashMap<>();
    private final Map<String, NamespacedKey> structuresName = new ConcurrentHashMap<>();


    public synchronized void registerStructure(Structure structure) {
        if(structures.containsKey(structure.getData().getKey())) return;
        this.structures.put(structure.getData().getKey(), structure);
        if(structure.getData().getCheckBlock()!=null)activation.computeIfAbsent(structure.getData().getCheckBlock(),k->ConcurrentHashMap.newKeySet()).add(structure);
        this.structuresName.put(structure.getData().getKey().getKey(), structure.getData().getKey());


    }

    public void clear(){
        structures.clear();
        structuresName.clear();activation.clear();
    }

    public Collection<Structure> byActivation(org.bukkit.Material material){return Collections.unmodifiableSet(activation.getOrDefault(material,Set.of()));}
    public NamespacedKey getStructureUUIDByName(String name){
        return structuresName.get(name);
    }
    public Structure getStructureByUUID(NamespacedKey uuid){
        return structures.get(uuid);
    }
    public Structure getStructureByName(String name){
        NamespacedKey key = structuresName.get(name);
        return key == null ? null : structures.get(key);
    }

    public Optional<Structure> getStructureFiltered(Predicate<Structure> condition){
        return structures.values().stream().filter(condition).findAny();
    }

    public Collection<Structure> getStructuresFiltered(Predicate<Structure> condition){
        return structures.values().stream().filter(condition).collect(Collectors.toCollection(HashSet::new));
    }

}
