package ua.shard;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

public final class ShardPlugin extends JavaPlugin {
    Registry registry;
    Equipment equipment;
    Engine engine;
    Gui gui;

    @Override
    public void onEnable() {
        boolean firstRun = !new File(getDataFolder(), "config.yml").exists();
        saveDefaultConfig();
        for (String dir : new String[]{"items", "abilities", "effects", "scripts", "textures", "resourcepack", "data"})
            new File(getDataFolder(), dir).mkdirs();
        if (firstRun) {
            for (String n : new String[]{"fire_shard", "ice_shard", "thunder_shard", "vampire_sword", "phoenix_helmet"})
                saveResource("items/" + n + ".yml", false);
            for (String n : new String[]{"frost", "thunder", "vampire", "phoenix", "berserk", "critical", "poison_touch", "wind", "shield"})
                saveResource("abilities/" + n + ".yml", false);
        }
        registry = new Registry(this);
        equipment = new Equipment(this);
        engine = new Engine(this);
        gui = new Gui(this);
        registry.load().forEach(getLogger()::warning);

        getServer().getPluginManager().registerEvents(new Listeners(this), this);
        getServer().getPluginManager().registerEvents(gui, this);
        ShardCommand command = new ShardCommand(this);
        getCommand("shard").setExecutor(command);
        getCommand("shard").setTabCompleter(command);

        long period = Math.max(5, getConfig().getLong("check-period", 10));
        Bukkit.getScheduler().runTaskTimer(this,
                () -> Bukkit.getOnlinePlayers().forEach(equipment::update), 1L, period);
    }

    @Override
    public void onDisable() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            equipment.clear(p);
            p.closeInventory();
        }
    }
}
