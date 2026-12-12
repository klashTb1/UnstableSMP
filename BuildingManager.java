package com.unstable.smp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * Registered "Unstable buildings" (HQ, labs, bunkers, castles, bases, black market, power facility, NULL labs...).
 * Admins build them (or paste schematics with WorldEdit) and register them with /unstable building set.
 * Players discover them by walking in, receiving rewards (NULL points + an optional weapon).
 */
class BuildingManager {
    static class Building { String id, name, reward; Location loc; double radius = 20; }

    final UnstableSMP pl;
    final File file;
    final Map<String, Building> buildings = new LinkedHashMap<>();

    BuildingManager(UnstableSMP pl) {
        this.pl = pl;
        file = new File(pl.getDataFolder(), "buildings.yml");
        load();
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 40L, 40L);
    }

    private void tick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            for (Building b : buildings.values()) {
                if (b.loc == null || !b.loc.getWorld().equals(p.getWorld()) || b.loc.distanceSquared(p.getLocation()) > b.radius * b.radius) continue;
                PlayerData d = pl.data.get(p);
                if (!d.discovered.add(b.id)) continue;
                p.showTitle(net.kyori.adventure.title.Title.title(U.c("<gradient:#8a2be2:#00e5ff><bold>DISCOVERED"), U.c("<white>" + b.name)));
                U.sound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f);
                d.points++;
                U.msg(p, "<light_purple>+1 NULL point");
                Weapon w = b.reward == null ? null : Weapon.of(b.reward);
                if (w != null) { p.getInventory().addItem(pl.weapons.create(w)); U.msg(p, "<gold>You found: " + w.name); }
            }
        }
    }

    void set(String id, String name, Location l, String reward, double radius) {
        Building b = new Building();
        b.id = id.toLowerCase(); b.name = name; b.loc = l; b.reward = reward; b.radius = radius;
        buildings.put(b.id, b);
        save();
    }

    boolean remove(String id) { boolean r = buildings.remove(id.toLowerCase()) != null; if (r) save(); return r; }

    void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String k : y.getKeys(false)) {
            ConfigurationSection s = y.getConfigurationSection(k);
            Building b = new Building();
            b.id = k; b.name = s.getString("name", k); b.loc = s.getLocation("loc");
            b.reward = s.getString("reward"); b.radius = s.getDouble("radius", 20);
            buildings.put(k, b);
        }
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Building b : buildings.values()) {
            y.set(b.id + ".name", b.name); y.set(b.id + ".loc", b.loc);
            y.set(b.id + ".reward", b.reward); y.set(b.id + ".radius", b.radius);
        }
        try { pl.getDataFolder().mkdirs(); y.save(file); } catch (IOException ex) { pl.getLogger().warning("buildings.yml: " + ex.getMessage()); }
    }
}
