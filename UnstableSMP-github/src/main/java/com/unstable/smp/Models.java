package com.unstable.smp;

import org.bukkit.Location;
import org.bukkit.inventory.ItemStack;

import java.util.*;

enum Rank {
    RECRUIT("Recruit"), MEMBER("Member"), OFFICER("Officer"), GENERAL("General"), CO_LEADER("Co-Leader"), LEADER("Leader");
    final String label;
    Rank(String l) { label = l; }
    Rank up() { Rank[] v = values(); return ordinal() + 1 < v.length ? v[ordinal() + 1] : this; }
    Rank down() { Rank[] v = values(); return ordinal() > 0 ? v[ordinal() - 1] : this; }
    static Rank parse(String s, Rank def) { try { return valueOf(s.toUpperCase().replace('-', '_')); } catch (Exception e) { return def; } }
}

class Kit {
    String name;
    Rank minRank = Rank.MEMBER;
    int cooldown = 3600;
    List<ItemStack> items = new ArrayList<>();
}

class Faction {
    String name, color = "white", description = "A new faction", icon = "SHIELD";
    Map<UUID, Rank> members = new LinkedHashMap<>();
    Set<String> allies = new HashSet<>();
    Set<String> wars = new HashSet<>();
    Location home;
    int level = 1, kills = 0;
    long xp = 0, created = System.currentTimeMillis();
    Map<String, Kit> kits = new LinkedHashMap<>();
    Map<String, Integer> missions = new HashMap<>();
    String tag() { return "<" + color + ">" + name + "</" + color + ">"; }
}

class PlayerData {
    String name = "?";
    double energy = 100;
    int points = 0, kills = 0, deaths = 0;
    long playSeconds = 0;
    boolean spoke = false, particles = true, sounds = true, energyBar = true, visuals = true;
    String selected = "DASH";
    Map<String, Integer> levels = new HashMap<>();
    Map<String, Long> kitUse = new HashMap<>();
    Set<String> discovered = new HashSet<>();
}
