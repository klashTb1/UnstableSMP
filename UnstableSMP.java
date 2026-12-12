package com.unstable.smp;

import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public final class UnstableSMP extends JavaPlugin {
    private static UnstableSMP inst;
    public static UnstableSMP get() { return inst; }

    DataStore data;
    FactionManager factions;
    PowerManager powers;
    WeaponManager weapons;
    MenuManager menus;
    BotManager bots;
    StasisManager stasis;
    LobbyManager lobby;
    BuildingManager buildings;

    @Override
    public void onEnable() {
        inst = this;
        saveDefaultConfig();
        data = new DataStore(this);
        data.load();
        factions = new FactionManager(this);
        factions.load();
        powers = new PowerManager(this);
        weapons = new WeaponManager(this);
        menus = new MenuManager(this);
        bots = new BotManager(this);
        stasis = new StasisManager(this);
        lobby = new LobbyManager(this);
        buildings = new BuildingManager(this);

        for (org.bukkit.event.Listener l : new org.bukkit.event.Listener[]{factions, powers, weapons, menus, bots, stasis, lobby})
            getServer().getPluginManager().registerEvents(l, this);

        reg("faction", new FactionCmd(this));
        UnstableCmd uc = new UnstableCmd(this);
        reg("unstable", uc);
        reg("null", uc);
        reg("spoke", uc);
        reg("stasis", uc);
        reg("play", uc);

        long period = 20L * 60 * Math.max(1, getConfig().getInt("autosave-minutes", 5));
        Bukkit.getScheduler().runTaskTimer(this, this::saveAll, period, period);
        getLogger().info("Unstable SMP enabled.");
    }

    private void reg(String name, Object exec) {
        PluginCommand c = getCommand(name);
        if (c == null) return;
        c.setExecutor((org.bukkit.command.CommandExecutor) exec);
        if (exec instanceof org.bukkit.command.TabCompleter t) c.setTabCompleter(t);
    }

    void saveAll() {
        data.save();
        factions.save();
        buildings.save();
    }

    @Override
    public void onDisable() {
        if (stasis != null) stasis.releaseAll();
        if (data != null) saveAll();
    }
}
