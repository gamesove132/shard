package ua.shard;

import org.bukkit.Material;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Збирає Resource Pack для 1.21.1 (pack_format 34, CustomModelData). */
final class PackBuilder {
    static List<String> build(ShardPlugin plugin) throws IOException {
        Path data = plugin.getDataFolder().toPath();
        List<String> warnings = new ArrayList<>();
        Map<Material, TreeMap<Integer, String>> models = new TreeMap<>();
        for (ItemDef def : plugin.registry.items.values()) {
            String texture = def.yaml().getString("texture", "");
            int number = def.yaml().getInt("model-data");
            if (texture.isEmpty() || number <= 0) continue;
            Material material = Material.matchMaterial(def.yaml().getString("material"));
            if (!Registry.validId(texture) || material.isBlock()) {
                warnings.add(def.id() + ": некоректна текстура або матеріал-блок");
            } else if (!Files.isRegularFile(data.resolve("textures/" + texture + ".png"))) {
                warnings.add(def.id() + ": немає textures/" + texture + ".png");
            } else if (models.computeIfAbsent(material, k -> new TreeMap<>()).put(number, texture) != null) {
                warnings.add(def.id() + ": model-data " + number + " повторюється");
            }
        }
        Path zip = data.resolve("resourcepack/Shard.zip");
        Files.createDirectories(zip.getParent());
        try (OutputStream file = Files.newOutputStream(zip); ZipOutputStream out = new ZipOutputStream(file)) {
            write(out, "pack.mcmeta", "{\"pack\":{\"pack_format\":34,\"description\":\"Shard\"}}");
            Set<String> copied = new HashSet<>();
            for (var entry : models.entrySet()) {
                String vanilla = entry.getKey().getKey().getKey();
                List<String> overrides = new ArrayList<>();
                if (entry.getKey() == Material.BOW) {
                    overrides.add(override("\"pulling\":1", "minecraft:item/bow_pulling_0"));
                    overrides.add(override("\"pulling\":1,\"pull\":0.65", "minecraft:item/bow_pulling_1"));
                    overrides.add(override("\"pulling\":1,\"pull\":0.9", "minecraft:item/bow_pulling_2"));
                }
                for (var model : entry.getValue().entrySet()) {
                    String texture = model.getValue();
                    overrides.add(override("\"custom_model_data\":" + model.getKey(), "shard:item/" + texture));
                    if (!copied.add(texture)) continue;
                    write(out, "assets/shard/models/item/" + texture + ".json",
                            "{\"parent\":\"minecraft:item/handheld\",\"textures\":{\"layer0\":\"shard:item/" + texture + "\"}}");
                    out.putNextEntry(new ZipEntry("assets/shard/textures/item/" + texture + ".png"));
                    Files.copy(data.resolve("textures/" + texture + ".png"), out);
                    out.closeEntry();
                }
                boolean handheld = vanilla.matches(".*_(sword|axe|pickaxe|shovel|hoe)");
                String parent = vanilla.equals("bow") ? "item/bow" : handheld ? "item/handheld" : "item/generated";
                write(out, "assets/minecraft/models/item/" + vanilla + ".json",
                        "{\"parent\":\"minecraft:" + parent + "\",\"textures\":{\"layer0\":\"minecraft:item/"
                                + (vanilla.equals("crossbow") ? "crossbow_standby" : vanilla)
                                + "\"},\"overrides\":[" + String.join(",", overrides) + "]}");
            }
        }
        return warnings;
    }

    private static String override(String predicate, String model) {
        return "{\"predicate\":{" + predicate + "},\"model\":\"" + model + "\"}";
    }

    private static void write(ZipOutputStream out, String name, String content) throws IOException {
        out.putNextEntry(new ZipEntry(name));
        out.write(content.getBytes(StandardCharsets.UTF_8));
        out.closeEntry();
    }
}
