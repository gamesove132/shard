package ua.shard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.*;

final class Registry {
    private final ShardPlugin plugin;
    final NamespacedKey idKey;
    final Map<String, ItemDef> items = new TreeMap<>();
    final Map<String, YamlConfiguration> abilities = new TreeMap<>();

    Registry(ShardPlugin plugin) {
        this.plugin = plugin;
        this.idKey = new NamespacedKey(plugin, "item_id");
    }

    static Component text(String s) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(s)
                .decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    static boolean validId(String id) {
        return id.matches("[a-z0-9_]{1,32}");
    }

    /** Повертає список помилок. Зламаний файл пропускається і не перезаписується. */
    List<String> load() {
        items.clear();
        abilities.clear();
        List<String> errors = new ArrayList<>();
        for (File f : files("abilities")) {
            YamlConfiguration y = read(f, errors);
            if (y == null) continue;
            String event = y.getString("event", "");
            if (!Engine.EVENTS.contains(event)) errors.add(f.getName() + ": невідома подія '" + event + "'");
            else {
                Engine.validate(y.getMapList("actions"), f.getName(), errors);
                abilities.put(base(f), y);
            }
        }
        for (File f : files("items")) {
            YamlConfiguration y = read(f, errors);
            if (y == null) continue;
            String id = base(f);
            if (!validId(id)) {
                errors.add(f.getName() + ": ID лише з a-z, 0-9 та _");
                continue;
            }
            ItemType type;
            try {
                type = ItemType.valueOf(y.getString("type", "").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                errors.add(f.getName() + ": невідомий type");
                continue;
            }
            if (!type.validMaterial(Material.matchMaterial(y.getString("material", "")))) {
                errors.add(f.getName() + ": недозволений material для " + type);
                continue;
            }
            for (String a : y.getStringList("abilities"))
                if (!abilities.containsKey(a)) errors.add(f.getName() + ": немає здібності " + a);
            var events = y.getConfigurationSection("events");
            if (events != null) for (String event : events.getKeys(false)) {
                if (!Engine.EVENTS.contains(event)) errors.add(f.getName() + ": невідома подія " + event);
                else Engine.validate(events.getMapList(event), f.getName(), errors);
            }
            items.put(id, new ItemDef(id, type, f, y));
        }
        return errors;
    }

    private File[] files(String dir) {
        File[] list = new File(plugin.getDataFolder(), dir).listFiles((d, n) -> n.endsWith(".yml"));
        return list == null ? new File[0] : list;
    }

    private static String base(File f) {
        return f.getName().substring(0, f.getName().length() - 4);
    }

    private static YamlConfiguration read(File f, List<String> errors) {
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.load(f);
            return y;
        } catch (Exception e) {
            errors.add(f.getName() + ": " + e.getMessage());
            return null;
        }
    }

    ItemDef create(String id, ItemType type) {
        if (!validId(id) || items.containsKey(id)) return null;
        File f = new File(plugin.getDataFolder(), "items/" + id + ".yml");
        if (f.exists()) return null;
        YamlConfiguration y = new YamlConfiguration();
        y.set("type", type.name());
        y.set("name", "&f" + id);
        y.set("material", type.defaultMaterial.name());
        y.set("rarity", "COMMON");
        ItemDef def = new ItemDef(id, type, f, y);
        items.put(id, def);
        save(def);
        return def;
    }

    void save(ItemDef def) {
        try {
            def.yaml().save(def.file());
        } catch (IOException e) {
            plugin.getLogger().severe("Не вдалося зберегти " + def.id() + ": " + e.getMessage());
        }
    }

    boolean delete(String id) {
        ItemDef def = items.get(id);
        if (def == null || !def.file().delete()) return false;
        items.remove(id);
        return true;
    }

    ItemDef of(ItemStack stack) {
        if (stack == null || !stack.hasItemMeta()) return null;
        String id = stack.getItemMeta().getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
        return id == null ? null : items.get(id);
    }

    ItemStack build(ItemDef def, int amount) {
        YamlConfiguration y = def.yaml();
        ItemStack stack = new ItemStack(Material.matchMaterial(y.getString("material")));
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(text(y.getString("name", def.id())));
        List<Component> lore = new ArrayList<>();
        y.getStringList("lore").forEach(line -> lore.add(text(line)));
        lore.add(text("&8Рідкість: " + y.getString("rarity", "COMMON")));
        meta.lore(lore);
        if (y.getInt("model-data") > 0) meta.setCustomModelData(y.getInt("model-data"));
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, def.id());
        stack.setItemMeta(meta);
        stack.setAmount(Math.max(1, Math.min(amount, stack.getMaxStackSize())));
        return stack;
    }
}
