package ua.shard;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

final class Gui implements Listener {
    private static final class Menu implements InventoryHolder {
        final Map<Integer, Consumer<ClickType>> actions = new HashMap<>();
        Inventory inventory;

        Menu(String title) {
            inventory = Bukkit.createInventory(this, 54, Registry.text(title));
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        void button(int slot, ItemStack icon, Consumer<ClickType> action) {
            inventory.setItem(slot, icon);
            actions.put(slot, action);
        }

        void button(int slot, Material m, String name, Consumer<ClickType> action, String... lore) {
            ItemStack icon = new ItemStack(m);
            ItemMeta meta = icon.getItemMeta();
            meta.displayName(Registry.text(name));
            meta.lore(Arrays.stream(lore).map(Registry::text).toList());
            icon.setItemMeta(meta);
            button(slot, icon, action);
        }
    }

    private static final String[][] TUTORIAL = {
            {"Що таке Shard", "Плагін для кастомних предметів", "з ефектами та здібностями"},
            {"Що таке шард", "Предмет для другої руки", "Надягти його не можна"},
            {"Як створити шард", "/shard create my_shard", "Тип за замовчуванням: SHARD"},
            {"Друга рука", "Натисни F, щоб перекласти шард", "Забрав: бонуси зникають"},
            {"Меч або лук", "/shard -> Створити предмет", "Обери категорію"},
            {"Текстура", "PNG у plugins/Shard/textures/", "texture + model-data, /shard pack"},
            {"Ефекти", "Редактор -> Ефекти", "ЛКМ +1, ПКМ -1"},
            {"Здібності", "Редактор -> Здібності", "Нові: файли abilities/*.yml"},
            {"Атрибути", "Редактор -> Атрибути", "Shift змінює крок на 0.01"},
            {"Скрипти", "events: -> on_hit: -> список дій", "Приклад: items/fire_shard.yml"},
            {"Видача", "/shard give Нік fire_shard 1", "Потрібне право shard.give"},
            {"Перезавантаження", "/shard reload", "Помилки YAML з'являться в чаті"}};

    private final ShardPlugin plugin;
    private final Map<UUID, Consumer<String>> prompts = new ConcurrentHashMap<>();

    Gui(ShardPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean canEdit(Player p) {
        if (p.hasPermission("shard.edit")) return true;
        p.sendMessage(Registry.text("&cНемає права shard.edit"));
        return false;
    }

    void main(Player p) {
        Menu m = new Menu("Shard: головне меню");
        m.button(11, Material.ANVIL, "&aСтворити предмет", c -> {
            if (canEdit(p)) categories(p);
        });
        m.button(13, Material.CHEST, "&eУсі предмети", c -> list(p, 0),
                "&7ЛКМ: редагувати", "&7ПКМ: отримати");
        m.button(15, Material.BOOK, "&bТуторіал", c -> tutorial(p, 0));
        m.button(29, Material.PAINTING, "&dResource Pack", c -> {
            p.closeInventory();
            p.performCommand("shard pack");
        }, "&7Зібрати ZIP з текстурами");
        m.button(31, Material.COMPARATOR, "&fПерезавантажити", c -> {
            p.closeInventory();
            p.performCommand("shard reload");
        });
        m.button(49, Material.BARRIER, "&cЗакрити", c -> p.closeInventory());
        p.openInventory(m.inventory);
    }

    private void categories(Player p) {
        Menu m = new Menu("Оберіть категорію");
        int slot = 10;
        for (ItemType type : ItemType.values()) {
            m.button(slot++, type.defaultMaterial, "&a" + type.name(), c ->
                    ask(p, "Напиши ID нового предмета (a-z, 0-9, _)", id -> {
                        ItemDef def = plugin.registry.create(id, type);
                        if (def == null) p.sendMessage(Registry.text("&cНекоректний або зайнятий ID"));
                        else edit(p, def.id());
                    }));
        }
        m.button(49, Material.ARROW, "&7Назад", c -> main(p));
        p.openInventory(m.inventory);
    }

    private void list(Player p, int page) {
        Menu m = new Menu("Предмети, сторінка " + (page + 1));
        List<ItemDef> all = new ArrayList<>(plugin.registry.items.values());
        for (int i = 0; i < 45 && page * 45 + i < all.size(); i++) {
            ItemDef def = all.get(page * 45 + i);
            m.button(i, plugin.registry.build(def, 1), click -> {
                if (click.isRightClick()) {
                    if (p.hasPermission("shard.give")) p.getInventory().addItem(plugin.registry.build(def, 1));
                } else if (canEdit(p)) edit(p, def.id());
            });
        }
        if (page > 0) m.button(45, Material.ARROW, "&7Попередня", c -> list(p, page - 1));
        if ((page + 1) * 45 < all.size()) m.button(53, Material.ARROW, "&7Наступна", c -> list(p, page + 1));
        m.button(49, Material.OAK_DOOR, "&7Головне меню", c -> main(p));
        p.openInventory(m.inventory);
    }

    /** Зберігає зміну та одразу застосовує її гравцям. */
    private void commit(ItemDef def) {
        plugin.registry.save(def);
        plugin.equipment.resetAll();
    }

    void edit(Player p, String id) {
        ItemDef def = plugin.registry.items.get(id);
        if (def == null) return;
        var y = def.yaml();
        Menu m = new Menu("Редактор: " + id);
        m.button(4, plugin.registry.build(def, 1), c -> { });
        m.button(19, Material.NAME_TAG, "&eНазва", c -> ask(p, "Нова назва (кольори через &)", s -> {
            y.set("name", s);
            commit(def);
            edit(p, id);
        }));
        m.button(20, Material.WRITABLE_BOOK, "&eОпис", c -> ask(p, "Опис (рядки через |)", s -> {
            y.set("lore", List.of(s.split("\\|")));
            commit(def);
            edit(p, id);
        }));
        m.button(21, Material.CRAFTING_TABLE, "&eМатеріал", c -> ask(p, "Назва матеріалу, напр. GOLD_NUGGET", s -> {
            Material material = Material.matchMaterial(s);
            if (!def.type().validMaterial(material)) p.sendMessage(Registry.text("&cЦей матеріал не підходить"));
            else {
                y.set("material", material.name());
                commit(def);
            }
            edit(p, id);
        }));
        List<String> rarities = List.of("COMMON", "RARE", "EPIC", "LEGENDARY");
        m.button(22, Material.NETHER_STAR, "&eРідкість: " + y.getString("rarity", "COMMON"), c -> {
            y.set("rarity", rarities.get((rarities.indexOf(y.getString("rarity", "COMMON")) + 1) % rarities.size()));
            commit(def);
            edit(p, id);
        });
        m.button(23, Material.PAINTING, "&eТекстура", c -> ask(p, "Напиши: ім'я_png номер (напр. fire_shard 1001)", s -> {
            String[] parts = s.split(" ");
            if (parts.length == 2 && Registry.validId(parts[0]) && parts[1].matches("[1-9]\\d{0,6}")) {
                y.set("texture", parts[0]);
                y.set("model-data", Integer.parseInt(parts[1]));
                commit(def);
            } else p.sendMessage(Registry.text("&cНеправильний формат"));
            edit(p, id);
        }));
        m.button(29, Material.POTION, "&dЕфекти", c -> numbers(p, id, "effects",
                List.of("strength", "speed", "resistance", "regeneration", "haste", "jump_boost",
                        "fire_resistance", "absorption", "night_vision"), 1));
        m.button(31, Material.BLAZE_POWDER, "&6Здібності", c -> abilities(p, id));
        m.button(33, Material.IRON_CHESTPLATE, "&bАтрибути", c -> numbers(p, id, "attributes",
                new ArrayList<>(Equipment.ATTRIBUTES.keySet()), 0.5));
        m.button(40, Material.EMERALD, "&aОтримати", c -> {
            if (p.hasPermission("shard.give")) p.getInventory().addItem(plugin.registry.build(def, 1));
        });
        m.button(45, Material.ARROW, "&7До списку", c -> list(p, 0));
        m.button(53, Material.LAVA_BUCKET, "&cВидалити", c -> confirmDelete(p, id));
        p.openInventory(m.inventory);
    }

    private void numbers(Player p, String id, String section, List<String> keys, double step) {
        ItemDef def = plugin.registry.items.get(id);
        if (def == null) return;
        Menu m = new Menu(section + ": " + id);
        for (int i = 0; i < keys.size(); i++) {
            String path = section + "." + keys.get(i);
            double value = def.yaml().getDouble(path);
            m.button(i, value == 0 ? Material.GRAY_DYE : Material.LIME_DYE,
                    "&f" + keys.get(i) + ": &a" + value, click -> {
                        double delta = section.equals("attributes") && click.isShiftClick() ? 0.01 : step;
                        double next = Math.round((value + (click.isRightClick() ? -delta : delta)) * 100) / 100.0;
                        if (section.equals("effects")) {
                            int level = (int) Math.max(0, Math.min(10, next));
                            def.yaml().set(path, level == 0 ? null : level);
                        } else def.yaml().set(path, next == 0 ? null : next);
                        commit(def);
                        numbers(p, id, section, keys, step);
                    }, "&7ЛКМ: більше", "&7ПКМ: менше");
        }
        m.button(49, Material.ARROW, "&7Назад", c -> edit(p, id));
        p.openInventory(m.inventory);
    }

    private void abilities(Player p, String id) {
        ItemDef def = plugin.registry.items.get(id);
        if (def == null) return;
        Menu m = new Menu("Здібності: " + id);
        int slot = 0;
        for (var entry : plugin.registry.abilities.entrySet()) {
            if (slot >= 45) break;
            String key = entry.getKey();
            List<String> chosen = new ArrayList<>(def.yaml().getStringList("abilities"));
            boolean on = chosen.contains(key);
            m.button(slot++, on ? Material.LIME_DYE : Material.GRAY_DYE,
                    (on ? "&a" : "&7") + entry.getValue().getString("name", key), c -> {
                        if (on) chosen.remove(key);
                        else chosen.add(key);
                        def.yaml().set("abilities", chosen);
                        commit(def);
                        abilities(p, id);
                    }, "&7Подія: " + entry.getValue().getString("event"),
                    "&7Шанс: " + entry.getValue().getDouble("chance", 100) + "%",
                    "&7Кулдаун: " + entry.getValue().getDouble("cooldown", 0) + " с");
        }
        m.button(49, Material.ARROW, "&7Назад", c -> edit(p, id));
        p.openInventory(m.inventory);
    }

    void confirmDelete(Player p, String id) {
        Menu m = new Menu("Видалити " + id + "?");
        m.button(20, Material.RED_CONCRETE, "&cТак, видалити", c -> {
            plugin.registry.delete(id);
            plugin.equipment.resetAll();
            list(p, 0);
        });
        m.button(24, Material.LIME_CONCRETE, "&aСкасувати", c -> edit(p, id));
        p.openInventory(m.inventory);
    }

    void tutorial(Player p, int page) {
        Menu m = new Menu("Туторіал " + (page + 1) + "/" + TUTORIAL.length);
        String[] t = TUTORIAL[page];
        m.button(22, Material.BOOK, "&e" + t[0], c -> { }, "&f" + t[1], "&7" + t[2]);
        if (page > 0) m.button(45, Material.ARROW, "&7Назад", c -> tutorial(p, page - 1));
        if (page < TUTORIAL.length - 1) m.button(53, Material.ARROW, "&aДалі", c -> tutorial(p, page + 1));
        m.button(48, Material.OAK_DOOR, "&7До головного меню", c -> main(p));
        m.button(50, Material.BARRIER, "&cЗакрити", c -> p.closeInventory());
        p.openInventory(m.inventory);
    }

    private void ask(Player p, String question, Consumer<String> answer) {
        p.closeInventory();
        prompts.put(p.getUniqueId(), answer);
        p.sendMessage(Registry.text("&e" + question + " &7(або 'cancel')"));
    }

    @EventHandler
    public void onChat(AsyncChatEvent e) {
        Consumer<String> answer = prompts.remove(e.getPlayer().getUniqueId());
        if (answer == null) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!text.equalsIgnoreCase("cancel") && p.isOnline() && p.hasPermission("shard.edit"))
                answer.accept(text);
        });
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != menu.inventory || e.getClick() == ClickType.DOUBLE_CLICK) return;
        Consumer<ClickType> action = menu.actions.get(e.getSlot());
        // Відкривати інше меню всередині події кліку не можна, тому наступний тік
        if (action != null) Bukkit.getScheduler().runTask(plugin, () -> action.accept(e.getClick()));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        prompts.remove(e.getPlayer().getUniqueId());
    }
}
