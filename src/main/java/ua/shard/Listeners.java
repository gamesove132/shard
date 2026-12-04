package ua.shard;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.*;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

final class Listeners implements Listener {
    private final ShardPlugin plugin;
    private final NamespacedKey arrowKey;

    Listeners(ShardPlugin plugin) {
        this.plugin = plugin;
        this.arrowKey = new NamespacedKey(plugin, "arrow_item");
    }

    private boolean isShard(ItemStack stack) {
        ItemDef def = plugin.registry.of(stack);
        return def != null && def.type() == ItemType.SHARD;
    }

    /** Луки спрацьовують лише через on_shoot / on_arrow_hit, не в ближньому бою. */
    private void fireAll(Player p, String event, LivingEntity enemy, EntityDamageEvent damage) {
        plugin.equipment.active(p).forEach((slot, def) -> {
            boolean bow = def.type() == ItemType.BOW || def.type() == ItemType.CROSSBOW;
            if (bow && (event.equals("on_hit") || slot == EquipmentSlot.OFF_HAND)) return;
            plugin.engine.fire(p, def, event, enemy, damage);
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (plugin.engine.running) return;
        if (e instanceof EntityDamageByEntityEvent by && e.getEntity() instanceof LivingEntity victim) {
            if (by.getDamager() instanceof Player p && p != victim
                    && e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK) {
                fireAll(p, "on_hit", victim, e);
            } else if (by.getDamager() instanceof Projectile arrow && arrow.getShooter() instanceof Player p) {
                String id = arrow.getPersistentDataContainer().get(arrowKey, PersistentDataType.STRING);
                ItemDef bow = id == null ? null : plugin.registry.items.get(id);
                if (bow != null) {
                    e.setDamage(e.getDamage() + bow.yaml().getDouble("arrow-damage", 0));
                    plugin.engine.fire(p, bow, "on_arrow_hit", victim, e);
                }
                // Шард у другій руці діє і на влучання стрілою
                ItemDef off = plugin.equipment.active(p).get(EquipmentSlot.OFF_HAND);
                if (off != null && off.type() == ItemType.SHARD)
                    plugin.engine.fire(p, off, "on_arrow_hit", victim, e);
            }
        }
        if (e.getEntity() instanceof Player p) {
            LivingEntity attacker = e instanceof EntityDamageByEntityEvent by
                    && by.getDamager() instanceof LivingEntity l ? l : null;
            fireAll(p, "on_take_damage", attacker, e);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        ItemDef bow = plugin.registry.of(e.getBow());
        if (bow == null || (bow.type() != ItemType.BOW && bow.type() != ItemType.CROSSBOW)) return;
        e.getProjectile().getPersistentDataContainer().set(arrowKey, PersistentDataType.STRING, bow.id());
        plugin.engine.fire(p, bow, "on_shoot", null, null);
    }

    @EventHandler
    public void onKill(EntityDeathEvent e) {
        Player killer = e.getEntity().getKiller();
        if (killer != null && killer != e.getEntity()) fireAll(killer, "on_kill", e.getEntity(), null);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        boolean right = e.getAction() == Action.RIGHT_CLICK_AIR || e.getAction() == Action.RIGHT_CLICK_BLOCK;
        boolean left = e.getAction() == Action.LEFT_CLICK_AIR || e.getAction() == Action.LEFT_CLICK_BLOCK;
        // Забороняємо будь-яке використання самого шарда
        if (right && isShard(e.getItem())) e.setUseItemInHand(Event.Result.DENY);
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (right) fireAll(e.getPlayer(), "on_right_click", null, null);
        if (left) fireAll(e.getPlayer(), "on_left_click", null, null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityUse(PlayerInteractEntityEvent e) {
        if (isShard(e.getPlayer().getInventory().getItem(e.getHand()))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (isShard(e.getItemInHand())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDispense(BlockDispenseArmorEvent e) {
        if (isShard(e.getItem())) e.setCancelled(true);
    }

    @EventHandler
    public void onCraft(PrepareItemCraftEvent e) {
        for (ItemStack stack : e.getInventory().getMatrix())
            if (plugin.registry.of(stack) != null) {
                // Ремонт ванільних речей і крафт не повинні "з'їдати" кастомні предмети
                e.getInventory().setResult(null);
                return;
            }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        fireAll(e.getPlayer(), "on_block_break", null, null);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSneak(PlayerToggleSneakEvent e) {
        if (e.isSneaking()) fireAll(e.getPlayer(), "on_sneak", null, null);
    }

    private void later(Player p) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) plugin.equipment.update(p);
        });
    }

    @EventHandler(ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent e) {
        later(e.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        plugin.equipment.clear(e.getPlayer()); // прибирає залишки після аварійного вимкнення
        later(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        plugin.equipment.clear(e.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        plugin.equipment.clear(e.getEntity());
    }
}
