package me.mrbast.structory.config.parser;

import me.mrbast.dadaconfig.logic.ConfigSection;
import me.mrbast.dadaconfig.logic.ConfigurationParser;
import me.mrbast.dadaconfig.logic.Parameters;
import me.mrbast.structory.structure.builder.Builder;
import me.mrbast.structory.structure.builder.StructureBuilder;

import java.util.*;

public class StructureBuilderConfigParser implements ConfigurationParser<StructureBuilder> {
    @Override
    public Optional<StructureBuilder> read(ConfigSection section, String path, Parameters parameters) {
        StructureBuilder result = new StructureBuilder();
        List<Map.Entry<Integer, Builder>> ordered = new ArrayList<>();
        java.util.concurrent.atomic.AtomicInteger next = new java.util.concurrent.atomic.AtomicInteger();
        section.getNodes().forEach(node -> {
            Optional<Builder> builder = node.readString("type")
                    .flatMap(type -> Builder.parse(type.toLowerCase(Locale.ROOT)))
                    .flatMap(parser -> parser.parse(node, ""));
            if (builder.isEmpty()) return;
            int order = node.readInt("order").orElse(next.get());
            ordered.add(new AbstractMap.SimpleImmutableEntry<>(order, builder.get()));
            next.accumulateAndGet(order == Integer.MAX_VALUE ? order : order + 1, Math::max);
        });
        // List.sort is stable: equal priorities retain declaration order.
        ordered.sort(Comparator.comparingInt(Map.Entry::getKey));
        ordered.forEach(entry -> result.getBuilders().add(entry.getValue()));
        return Optional.of(result);
    }

    @Override
    public void write(ConfigSection configuration, String path, StructureBuilder object) {
    }
}
