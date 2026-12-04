package ua.shard;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.util.*;

final class ShardCommand implements TabExecutor {
    private static final Map<String, String> PERMISSIONS = Map.of("create", "shard.edit", "edit", "shard.edit",
            "delete", "shard.edit", "give", "shard.give", "reload", "shard.reload", "pack", "shard.pack");
    private final ShardPlugin plugin;

    ShardCommand(ShardPlugin plugin) {
        this.plugin = plugin;
    }

    private static void say(CommandSender s, String message) {
        s.sendMessage(Registry.text(message));
    }

    @Override
    public boolean onCommand(CommandSender s, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "menu" : args[0].toLowerCase(Locale.ROOT);
        String needed = PERMISSIONS.get(sub);
        if (needed != null && !s.hasPermission(needed)) {
            say(s, "&cНемає права " + needed);
            return true;
        }
        String id = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        switch (sub) {
            case "menu" -> {
                if (s instanceof Player p) plugin.gui.main(p);
                else say(s, "Меню доступне лише гравцям");
            }
            case "tutorial" -> {
                if (s instanceof Player p) plugin.gui.tutorial(p, 0);
            }
            case "create" -> {
                // /shard create <id> [тип]
                ItemType type = ItemType.SHARD;
                if (args.length > 2) {
                    try {
                        type = ItemType.valueOf(args[2].toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException e) {
                        say(s, "&cНевідомий тип");
                        return true;
                    }
                }
                say(s, plugin.registry.create(id, type) != null ? "&aСтворено " + id : "&cНекоректний або зайнятий ID");
            }
            case "edit", "delete" -> {
                if (!(s instanceof Player p) || !plugin.registry.items.containsKey(id))
                    say(s, "&cПредмет не знайдено (команда лише для гравця)");
                else if (sub.equals("edit")) plugin.gui.edit(p, id);
                else plugin.gui.confirmDelete(p, id);
            }
            case "give" -> give(s, args);
            case "list" -> say(s, "&eПредмети: &f" + String.join(", ", plugin.registry.items.keySet()));
            case "info" -> {
                ItemDef def = plugin.registry.items.get(id);
                if (def == null) say(s, "&cПредмет не знайдено");
                else say(s, "&e" + id + "&f: " + def.type() + ", " + def.yaml().getString("material")
                        + ", здібності " + def.yaml().getStringList("abilities"));
            }
            case "reload" -> {
                plugin.reloadConfig();
                List<String> errors = plugin.registry.load();
                plugin.equipment.resetAll();
                errors.forEach(error -> say(s, "&c" + error));
                say(s, "&aЗавантажено предметів: " + plugin.registry.items.size() + ", помилок: " + errors.size());
            }
            case "pack" -> {
                try {
                    PackBuilder.build(plugin).forEach(w -> say(s, "&e" + w));
                    say(s, "&aГотово: plugins/Shard/resourcepack/Shard.zip");
                } catch (IOException e) {
                    say(s, "&cПомилка: " + e.getMessage());
                }
            }
            default -> say(s, "&e/shard [create|edit|delete|give|list|info|tutorial|reload|pack|help]");
        }
        return true;
    }

    private void give(CommandSender s, String[] args) {
        if (args.length < 3) {
            say(s, "&c/shard give <гравець> <id> [кількість]");
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        ItemDef def = plugin.registry.items.get(args[2].toLowerCase(Locale.ROOT));
        if (target == null || def == null) {
            say(s, "&cГравця або предмет не знайдено");
            return;
        }
        int amount = 1;
        if (args.length > 3 && args[3].matches("\\d{1,3}")) amount = Integer.parseInt(args[3]);
        amount = Math.max(1, Math.min(amount, 64));
        for (int i = 0; i < amount; ) {
            var stack = plugin.registry.build(def, amount - i);
            i += stack.getAmount();
            target.getInventory().addItem(stack).values()
                    .forEach(rest -> target.getWorld().dropItemNaturally(target.getLocation(), rest));
        }
        say(s, "&aВидано " + def.id() + " x" + amount);
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command command, String alias, String[] args) {
        Collection<String> options = List.of();
        if (args.length == 1)
            options = List.of("create", "edit", "delete", "give", "list", "info", "tutorial", "reload", "pack", "help");
        else if (args.length == 2 && args[0].equalsIgnoreCase("give"))
            options = Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        else if (args.length == 2 && List.of("edit", "delete", "info").contains(args[0].toLowerCase(Locale.ROOT))
                || args.length == 3 && args[0].equalsIgnoreCase("give"))
            options = plugin.registry.items.keySet();
        else if (args.length == 3 && args[0].equalsIgnoreCase("create"))
            options = Arrays.stream(ItemType.values()).map(Enum::name).toList();
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(typed)).toList();
    }
}
