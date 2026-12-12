package me.mrbast.structory.structure.builder;

import me.mrbast.structory.structure.orientation.LevelOrientation;
import org.bukkit.Location;
import me.mrbast.structory.util.SchedulerUtil;

import java.util.LinkedHashSet;
import java.util.Set;

public class StructureBuilder implements Cloneable {


    private Set<Builder> builders = new LinkedHashSet<>();




    public void build(LevelOrientation orientation, Location location){
        builders.forEach(builder -> builder.build(orientation, location));
    }

    public void buildRegionAware(LevelOrientation orientation, Location location) {
        builders.forEach(builder -> {
            Location target = builder instanceof Offset
                    ? ((Offset) builder).getOffsetLocation(orientation, location) : location;
            SchedulerUtil.region(target, () -> builder.build(orientation, location));
        });
    }

    public Set<Builder> getBuilders() {
        return builders;
    }



    @Override
    public StructureBuilder clone() throws CloneNotSupportedException {
        return (StructureBuilder) super.clone();
    }

    @Override
    public String toString() {
        return "StructureBuilder{" +
                "builders=" + builders +
                '}';
    }
}
