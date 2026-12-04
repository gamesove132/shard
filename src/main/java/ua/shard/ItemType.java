package ua.shard;

import org.bukkit.Material;
import org.bukkit.inventory.EquipmentSlot;

import java.util.List;

enum ItemType {
    SHARD(Material.AMETHYST_SHARD, EquipmentSlot.OFF_HAND),
    SWORD(Material.IRON_SWORD, EquipmentSlot.HAND),
    AXE(Material.IRON_AXE, EquipmentSlot.HAND),
    BOW(Material.BOW, EquipmentSlot.HAND, EquipmentSlot.OFF_HAND),
    CROSSBOW(Material.CROSSBOW, EquipmentSlot.HAND, EquipmentSlot.OFF_HAND),
    ARMOR(Material.IRON_CHESTPLATE, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET),
    HELMET(Material.IRON_HELMET, EquipmentSlot.HEAD),
    TOOL(Material.IRON_PICKAXE, EquipmentSlot.HAND),
    CUSTOM(Material.PAPER, EquipmentSlot.HAND);

    final Material defaultMaterial;
    final List<EquipmentSlot> slots;

    ItemType(Material material, EquipmentSlot... slots) {
        this.defaultMaterial = material;
        this.slots = List.of(slots);
    }

    boolean allows(Material material, EquipmentSlot slot) {
        if (!slots.contains(slot)) return false;
        // Нагрудник діє лише на грудях, штани лише на ногах тощо
        return this != ARMOR || material.getEquipmentSlot() == slot;
    }

    /** Шард не може бути блоком чи предметом, який можна надягти. */
    boolean validMaterial(Material m) {
        if (m == null || !m.isItem() || m.isAir()) return false;
        if (this != SHARD) return true;
        return !m.isBlock() && m.getEquipmentSlot() == EquipmentSlot.HAND && !m.isEdible();
    }
}
