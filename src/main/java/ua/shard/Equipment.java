package ua.shard;

import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;

/** Стежить, які предмети зараз активні, і видає/забирає бонуси. */
final class Equipment {
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HAND, EquipmentSlot.OFF_HAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    static final Map<String, Attribute> ATTRIBUTES = new LinkedHashMap<>();

    static {
        ATTRIBUTES.put("armor", Attribute.GENERIC_ARMOR);
        ATTRIBUTES.put("armor_toughness", Attribute.GENERIC_ARMOR_TOUGHNESS);
        ATTRIBUTES.put("max_health", Attribute.GENERIC_MAX_HEALTH);
        ATTRIBUTES.put("knockback_resistance", Attribute.GENERIC_KNOCKBACK_RESISTANCE);
        ATTRIBUTES.put("movement_speed", Attribute.GENERIC_MOVEMENT_SPEED);
        ATTRIBUTES.put("attack_damage", Attribute.GENERIC_ATTACK_DAMAGE);
        ATTRIBUTES.put("attack_speed", Attribute.GENERIC_ATTACK_SPEED);
        ATTRIBUTES.put("mining_speed", Attribute.PLAYER_BLOCK_BREAK_SPEED);
    }

    private final ShardPlugin plugin;
    private final Map<UUID, Map<EquipmentSlot, ItemDef>> state = new HashMap<>();
    private final Map<UUID, Map<PotionEffectType, Integer>> owned = new HashMap<>();

    Equipment(ShardPlugin plugin) {
        this.plugin = plugin;
    }

    /** Лише предмети, що лежать у дозволеному для них слоті. */
    Map<EquipmentSlot, ItemDef> active(Player p) {
        Map<EquipmentSlot, ItemDef> result = new EnumMap<>(EquipmentSlot.class);
        if (p.isDead() || !p.hasPermission("shard.use")) return result;
        for (EquipmentSlot slot : SLOTS) {
            ItemStack stack = p.getInventory().getItem(slot);
            ItemDef def = plugin.registry.of(stack);
            if (def != null && def.type().allows(stack.getType(), slot)) result.put(slot, def);
        }
        return result;
    }

    void update(Player p) {
        // Захист від сторонніх команд на кшталт /hat
        ItemStack helmet = p.getInventory().getHelmet();
        ItemDef worn = plugin.registry.of(helmet);
        if (worn != null && worn.type() == ItemType.SHARD) {
            p.getInventory().setHelmet(null);
            p.getInventory().addItem(helmet).values()
                    .forEach(rest -> p.getWorld().dropItemNaturally(p.getLocation(), rest));
        }

        Map<EquipmentSlot, ItemDef> now = active(p);
        Map<EquipmentSlot, ItemDef> before = state.getOrDefault(p.getUniqueId(), Map.of());
        if (!now.equals(before)) {
            state.put(p.getUniqueId(), now);
            before.forEach((slot, def) -> {
                if (now.get(slot) != def) plugin.engine.fire(p, def, "on_unequip", null, null);
            });
            applyAttributes(p, now);
            now.forEach((slot, def) -> {
                if (before.get(slot) != def) plugin.engine.fire(p, def, "on_equip", null, null);
            });
        }
        applyEffects(p, now);
        if (!p.isDead() && p.getHealth() <= 6)
            now.values().forEach(def -> plugin.engine.fire(p, def, "on_low_health", null, null));
    }

    private void applyAttributes(Player p, Map<EquipmentSlot, ItemDef> now) {
        removeAttributes(p);
        now.forEach((slot, def) -> {
            ConfigurationSection s = def.yaml().getConfigurationSection("attributes");
            if (s == null) return;
            ATTRIBUTES.forEach((name, attribute) -> {
                double value = s.getDouble(name, 0);
                AttributeInstance instance = p.getAttribute(attribute);
                if (value == 0 || instance == null) return;
                NamespacedKey key = new NamespacedKey(plugin,
                        slot.name().toLowerCase(Locale.ROOT) + "_" + name);
                instance.addModifier(new AttributeModifier(key, value,
                        AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
            });
        });
    }

    private void removeAttributes(Player p) {
        String namespace = new NamespacedKey(plugin, "x").getNamespace();
        for (Attribute attribute : ATTRIBUTES.values()) {
            AttributeInstance instance = p.getAttribute(attribute);
            if (instance == null) continue;
            for (AttributeModifier m : new ArrayList<>(instance.getModifiers()))
                if (m.getKey().getNamespace().equals(namespace)) instance.removeModifier(m);
        }
    }

    private static int duration(PotionEffectType type) {
        return type.equals(PotionEffectType.NIGHT_VISION) ? 260 : 60;
    }

    private void applyEffects(Player p, Map<EquipmentSlot, ItemDef> now) {
        Map<PotionEffectType, Integer> wanted = new HashMap<>();
        for (ItemDef def : now.values()) {
            ConfigurationSection s = def.yaml().getConfigurationSection("effects");
            if (s == null) continue;
            for (String name : s.getKeys(false)) {
                PotionEffectType type = Engine.effect(name);
                if (type != null && s.getInt(name) > 0)
                    wanted.merge(type, Math.min(s.getInt(name), 10) - 1, Math::max);
            }
        }
        Map<PotionEffectType, Integer> old = owned.getOrDefault(p.getUniqueId(), Map.of());
        old.forEach((type, level) -> {
            if (!level.equals(wanted.get(type))) removeOwn(p, type, level);
        });
        // Тривалість коротка й постійно оновлюється, тому нічого не "залипає"
        long refresh = plugin.getConfig().getLong("check-period", 10);
        wanted.forEach((type, level) -> {
            PotionEffect current = p.getPotionEffect(type);
            if (current == null || current.getAmplifier() < level
                    || (current.getAmplifier() == level && current.getDuration() >= 0
                    && current.getDuration() < duration(type) - refresh))
                p.addPotionEffect(new PotionEffect(type, duration(type), level, true, false, true));
        });
        owned.put(p.getUniqueId(), wanted);
    }

    /** Знімає ефект, лише якщо він схожий на наш (чужі зілля не чіпаємо). */
    private void removeOwn(Player p, PotionEffectType type, int level) {
        PotionEffect current = p.getPotionEffect(type);
        if (current != null && current.isAmbient() && current.getAmplifier() == level
                && current.getDuration() >= 0 && current.getDuration() <= duration(type))
            p.removePotionEffect(type);
    }

    void clear(Player p) {
        Map<EquipmentSlot, ItemDef> before = state.remove(p.getUniqueId());
        if (before != null) before.values()
                .forEach(def -> plugin.engine.fire(p, def, "on_unequip", null, null));
        Map<PotionEffectType, Integer> effects = owned.remove(p.getUniqueId());
        if (effects != null) effects.forEach((type, level) -> removeOwn(p, type, level));
        removeAttributes(p);
    }

    void resetAll() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            clear(p);
            update(p);
        }
    }
}
