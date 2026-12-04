package ua.shard;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Виконує лише фіксований набір дій з YAML. Довільний код неможливий. */
final class Engine {
    static final Set<String> EVENTS = Set.of("on_equip", "on_unequip", "on_hit", "on_kill",
            "on_right_click", "on_left_click", "on_shoot", "on_arrow_hit", "on_block_break",
            "on_take_damage", "on_sneak", "on_low_health");
    private static final Set<String> ACTIONS = Set.of("potion_effect", "remove_owned_effects", "damage",
            "particle", "sound", "ignite", "lightning", "lifesteal", "heal", "damage_multiplier",
            "knockback", "revive", "message");

    private final ShardPlugin plugin;
    private final Map<String, Long> cooldowns = new HashMap<>();
    /** true, поки виконуються дії: власна шкода не запускає здібності повторно. */
    boolean running;

    Engine(ShardPlugin plugin) {
        this.plugin = plugin;
    }

    static PotionEffectType effect(String name) {
        NamespacedKey key = NamespacedKey.fromString(String.valueOf(name).toLowerCase(Locale.ROOT));
        return key == null ? null : org.bukkit.Registry.EFFECT.get(key);
    }

    static void validate(List<Map<?, ?>> actions, String file, List<String> errors) {
        for (Map<?, ?> a : actions) {
            String type = String.valueOf(a.get("type"));
            if (!ACTIONS.contains(type)) errors.add(file + ": невідома дія " + type);
            if (type.equals("potion_effect") && effect(String.valueOf(a.get("effect"))) == null)
                errors.add(file + ": невідомий ефект " + a.get("effect"));
            try {
                if (type.equals("sound")) Sound.valueOf(String.valueOf(a.get("sound")));
                if (type.equals("particle")) Particle.valueOf(String.valueOf(a.get("particle")));
            } catch (IllegalArgumentException e) {
                errors.add(file + ": невідомий звук або частинка в дії " + type);
            }
        }
    }

    void fire(Player p, ItemDef def, String event, LivingEntity enemy, EntityDamageEvent damage) {
        if (running) return;
        ConfigurationSection events = def.yaml().getConfigurationSection("events");
        if (events != null && events.contains(event)) {
            // Скрипт предмета: пауза за потреби задається в item-cooldown
            if (ready(p, def.id() + ":" + event, def.yaml().getDouble("item-cooldown", 0)))
                run(p, enemy, damage, events.getMapList(event));
        }
        for (String id : def.yaml().getStringList("abilities")) {
            var a = plugin.registry.abilities.get(id);
            if (a == null || !event.equals(a.getString("event"))) continue;
            if (a.contains("below-health") && p.getHealth() > a.getDouble("below-health")) continue;
            if (a.getBoolean("lethal-only")
                    && (damage == null || damage.getFinalDamage() < p.getHealth())) continue;
            if (ThreadLocalRandom.current().nextDouble(100) >= a.getDouble("chance", 100)) continue;
            if (!ready(p, "ability:" + id, a.getDouble("cooldown", 0))) continue;
            run(p, enemy, damage, a.getMapList("actions"));
        }
    }

    private boolean ready(Player p, String key, double seconds) {
        if (seconds <= 0) return true;
        String full = p.getUniqueId() + ":" + key;
        long now = System.currentTimeMillis();
        if (cooldowns.getOrDefault(full, 0L) > now) return false;
        cooldowns.values().removeIf(end -> end <= now);
        cooldowns.put(full, now + (long) (seconds * 1000));
        return true;
    }

    private static double num(Map<?, ?> a, String key, double fallback) {
        return a.get(key) instanceof Number n ? n.doubleValue() : fallback;
    }

    private void heal(Player p, double amount) {
        if (p.isDead() || amount <= 0) return;
        double max = p.getAttribute(Attribute.GENERIC_MAX_HEALTH).getValue();
        p.setHealth(Math.min(max, p.getHealth() + amount));
    }

    private void run(Player p, LivingEntity enemy, EntityDamageEvent damage, List<Map<?, ?>> actions) {
        running = true;
        try {
            int limit = plugin.getConfig().getInt("max-actions", 20);
            for (Map<?, ?> a : actions.subList(0, Math.min(limit, actions.size())))
                action(p, enemy, damage, a);
        } finally {
            running = false;
        }
    }

    private void action(Player p, LivingEntity enemy, EntityDamageEvent damage, Map<?, ?> a) {
        boolean self = "self".equals(a.get("target"));
        LivingEntity target = self || enemy == null ? p : enemy;
        // Урон по противнику під час його удару додається до самої події
        boolean attacking = damage != null && damage.getEntity() != p;
        switch (String.valueOf(a.get("type"))) {
            case "potion_effect" -> {
                PotionEffectType type = effect(String.valueOf(a.get("effect")));
                if (type == null || ("enemy".equals(a.get("target")) && enemy == null)) return;
                int ticks = (int) (Math.min(num(a, "duration", 5), 600) * 20);
                int level = (int) Math.max(1, Math.min(num(a, "amplifier", 1), 10));
                target.addPotionEffect(new PotionEffect(type, ticks, level - 1));
            }
            case "damage" -> {
                if (attacking) damage.setDamage(damage.getDamage() + num(a, "amount", 1));
            }
            case "damage_multiplier" -> {
                if (attacking) damage.setDamage(damage.getDamage() * num(a, "value", 1));
            }
            case "lightning" -> {
                if (!attacking || enemy == null) return;
                enemy.getWorld().strikeLightningEffect(enemy.getLocation());
                damage.setDamage(damage.getDamage() + num(a, "amount", 4));
            }
            case "lifesteal" -> {
                if (attacking) heal(p, damage.getFinalDamage() * num(a, "percent", 10) / 100);
            }
            case "heal" -> heal(p, num(a, "amount", 2));
            case "ignite" -> {
                if (enemy != null) enemy.setFireTicks((int) num(a, "ticks", 40));
            }
            case "knockback" -> {
                if (enemy == null) return;
                var push = enemy.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
                if (push.lengthSquared() > 0)
                    enemy.setVelocity(push.normalize().multiply(num(a, "power", 1)).setY(0.4));
            }
            case "revive" -> {
                if (damage == null || damage.getEntity() != p) return;
                damage.setCancelled(true);
                p.setHealth(1);
                heal(p, num(a, "health", 8) - 1);
            }
            case "particle" -> {
                Particle particle = Particle.valueOf(String.valueOf(a.get("particle")));
                if (particle.getDataType() != Void.class) return;
                target.getWorld().spawnParticle(particle, target.getLocation().add(0, 1, 0),
                        (int) Math.min(num(a, "amount", 10), 100), 0.4, 0.6, 0.4, 0.02);
            }
            case "sound" -> p.getWorld().playSound(p.getLocation(),
                    Sound.valueOf(String.valueOf(a.get("sound"))), 1f, 1f);
            case "message" -> p.sendMessage(Registry.text(String.valueOf(a.get("text"))));
            // Постійні ефекти предмета знімаються автоматично класом Equipment
            case "remove_owned_effects" -> { }
            default -> { }
        }
    }
}
