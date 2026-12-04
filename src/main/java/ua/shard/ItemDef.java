package ua.shard;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;

record ItemDef(String id, ItemType type, File file, YamlConfiguration yaml) {
}
