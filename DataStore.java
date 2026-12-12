package com.unstable.smp;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.*;

/** Persistent player data (players.yml). */
class DataStore {
    final UnstableSMP pl;
    final File file;
    final Map<UUID, PlayerData> players = new HashMap<>();

    DataStore(UnstableSMP pl) {
        this.pl = pl;
        file = new File(pl.getDataFolder(), "players.yml");
        Bukkit.getScheduler().runTaskTimer(pl, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) get(p).playSeconds += 60;
        }, 1200L, 1200L);
    }

    PlayerData get(UUID id) { return players.computeIfAbsent(id, k -> new PlayerData()); }
    PlayerData get(Player p) { PlayerData d = get(p.getUniqueId()); d.name = p.getName(); return d; }

    void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        for (String k : y.getKeys(false)) {
            ConfigurationSection s = y.getConfigurationSection(k);
            if (s == null) continue;
            PlayerData d = new PlayerData();
            d.name = s.getString("name", "?");
            d.energy = s.getDouble("energy", 100);
            d.points = s.getInt("points");
            d.kills = s.getInt("kills");
            d.deaths = s.getInt("deaths");
            d.playSeconds = s.getLong("playSeconds");
            d.spoke = s.getBoolean("spoke");
            d.particles = s.getBoolean("particles", true);
            d.sounds = s.getBoolean("sounds", true);
            d.energyBar = s.getBoolean("energyBar", true);
            d.visuals = s.getBoolean("visuals", true);
            d.selected = s.getString("selected", "DASH");
            ConfigurationSection lv = s.getConfigurationSection("levels");
            if (lv != null) for (String a : lv.getKeys(false)) d.levels.put(a, lv.getInt(a));
            ConfigurationSection ku = s.getConfigurationSection("kitUse");
            if (ku != null) for (String a : ku.getKeys(false)) d.kitUse.put(a, ku.getLong(a));
            d.discovered.addAll(s.getStringList("discovered"));
            try { players.put(UUID.fromString(k), d); } catch (IllegalArgumentException ignored) {}
        }
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, PlayerData> e : players.entrySet()) {
            PlayerData d = e.getValue();
            String k = e.getKey().toString();
            y.set(k + ".name", d.name);
            y.set(k + ".energy", d.energy);
            y.set(k + ".points", d.points);
            y.set(k + ".kills", d.kills);
            y.set(k + ".deaths", d.deaths);
            y.set(k + ".playSeconds", d.playSeconds);
            y.set(k + ".spoke", d.spoke);
            y.set(k + ".particles", d.particles);
            y.set(k + ".sounds", d.sounds);
            y.set(k + ".energyBar", d.energyBar);
            y.set(k + ".visuals", d.visuals);
            y.set(k + ".selected", d.selected);
            for (Map.Entry<String, Integer> a : d.levels.entrySet()) y.set(k + ".levels." + a.getKey(), a.getValue());
            for (Map.Entry<String, Long> a : d.kitUse.entrySet()) y.set(k + ".kitUse." + a.getKey(), a.getValue());
            y.set(k + ".discovered", new ArrayList<>(d.discovered));
        }
        try {
            pl.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            pl.getLogger().warning("Could not save players.yml: " + ex.getMessage());
        }
    }
}
