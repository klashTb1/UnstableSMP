package com.unstable.smp;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;

/**
 * Bots are persistent armored Zombies controlled by a light AI loop that only runs for bots near players.
 * Types: friendly, enemy, guard, soldier, boss, training, null.
 */
class BotManager implements Listener {
    static final List<String> TYPES = List.of("friendly", "enemy", "guard", "soldier", "boss", "training", "null");
    final UnstableSMP pl;
    final NamespacedKey kType, kFac, kOwner, kHome;

    BotManager(UnstableSMP pl) {
        this.pl = pl;
        kType = new NamespacedKey(pl, "bot_type");
        kFac = new NamespacedKey(pl, "bot_faction");
        kOwner = new NamespacedKey(pl, "bot_owner");
        kHome = new NamespacedKey(pl, "bot_home");
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 20L, 10L);
    }

    boolean isBot(Entity e) { return e.getPersistentDataContainer().has(kType, PersistentDataType.STRING); }

    Zombie spawn(Location loc, String type, String faction, UUID owner) {
        ConfigurationSection s = pl.getConfig().getConfigurationSection("bots." + type);
        if (s == null) return null;
        double hp = s.getDouble("health", 20);
        Zombie z = loc.getWorld().spawn(loc, Zombie.class, e -> {
            e.setBaby(false);
            e.customName(U.c(s.getString("name", type) + (faction != null ? " <dark_gray>[<white>" + faction + "<dark_gray>]" : "")));
            e.setCustomNameVisible(true);
            e.setRemoveWhenFarAway(false);
            e.setPersistent(true);
            e.getAttribute(Attribute.MAX_HEALTH).setBaseValue(hp);
            e.setHealth(hp);
            e.getAttribute(Attribute.ATTACK_DAMAGE).setBaseValue(Math.max(0.1, s.getDouble("damage", 3)));
            e.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, PotionEffect.INFINITE_DURATION, 0, true, false));
            EntityEquipment eq = e.getEquipment();
            String armor = s.getString("armor", "IRON");
            eq.setHelmet(mat(armor + "_HELMET")); eq.setChestplate(mat(armor + "_CHESTPLATE"));
            eq.setLeggings(mat(armor + "_LEGGINGS")); eq.setBoots(mat(armor + "_BOOTS"));
            eq.setItemInMainHand(mat(s.getString("weapon", "AIR")));
            eq.setHelmetDropChance(0f); eq.setChestplateDropChance(0f); eq.setLeggingsDropChance(0f);
            eq.setBootsDropChance(0f); eq.setItemInMainHandDropChance(0f);
            if (type.equals("training")) e.setAI(false);
            var pdc = e.getPersistentDataContainer();
            pdc.set(kType, PersistentDataType.STRING, type);
            if (faction != null) pdc.set(kFac, PersistentDataType.STRING, faction);
            if (owner != null) pdc.set(kOwner, PersistentDataType.STRING, owner.toString());
            pdc.set(kHome, PersistentDataType.STRING, loc.getWorld().getName() + ";" + loc.getX() + ";" + loc.getY() + ";" + loc.getZ());
        });
        return z;
    }

    private ItemStack mat(String n) {
        Material m = Material.matchMaterial(n);
        return m == null ? new ItemStack(Material.AIR) : new ItemStack(m);
    }

    private Location home(Zombie z) {
        String h = z.getPersistentDataContainer().get(kHome, PersistentDataType.STRING);
        if (h == null) return null;
        String[] p = h.split(";");
        World w = Bukkit.getWorld(p[0]);
        return w == null ? null : new Location(w, Double.parseDouble(p[1]), Double.parseDouble(p[2]), Double.parseDouble(p[3]));
    }

    int clear() {
        int n = 0;
        for (World w : Bukkit.getWorlds()) for (Zombie z : w.getEntitiesByClass(Zombie.class)) if (isBot(z)) { z.remove(); n++; }
        return n;
    }

    // ---------- AI loop (only bots near online players are processed) ----------
    private void tick() {
        Set<UUID> seen = new HashSet<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            for (Entity e : p.getNearbyEntities(40, 20, 40)) {
                if (e instanceof Zombie z && isBot(z) && seen.add(z.getUniqueId())) think(z);
            }
        }
    }

    private void think(Zombie z) {
        var pdc = z.getPersistentDataContainer();
        String type = pdc.get(kType, PersistentDataType.STRING);
        String fac = pdc.get(kFac, PersistentDataType.STRING);
        String ownerS = pdc.get(kOwner, PersistentDataType.STRING);
        UUID owner = ownerS == null ? null : UUID.fromString(ownerS);
        switch (type) {
            case "training" -> {}
            case "friendly" -> {
                Player o = owner == null ? null : Bukkit.getPlayer(owner);
                if (o != null && o.getWorld().equals(z.getWorld())) {
                    double d = o.getLocation().distance(z.getLocation());
                    if (d > 25) z.teleport(o);
                    else if (d > 5) z.getPathfinder().moveTo(o.getLocation(), 1.2);
                }
                LivingEntity t = null; double best = 100;
                for (Entity e : z.getNearbyEntities(10, 5, 10))
                    if (e instanceof Monster m && !isBot(m) && z.getLocation().distanceSquared(m.getLocation()) < best) { t = m; best = z.getLocation().distanceSquared(m.getLocation()); }
                z.setTarget(t);
            }
            case "guard" -> {
                Player t = nearestPlayer(z, 12, type, fac, owner);
                z.setTarget(t);
                Location h = home(z);
                if (t == null && h != null && h.getWorld().equals(z.getWorld()) && h.distanceSquared(z.getLocation()) > 36)
                    z.getPathfinder().moveTo(h, 1.0);
            }
            case "soldier" -> z.setTarget(nearestPlayer(z, 24, type, fac, owner));
            case "boss" -> z.setTarget(nearestPlayer(z, 30, type, fac, owner));
            default -> z.setTarget(nearestPlayer(z, 20, type, fac, owner));   // enemy, null
        }
    }

    private Player nearestPlayer(Zombie z, double range, String type, String fac, UUID owner) {
        Player best = null; double bd = range * range;
        for (Player p : z.getWorld().getPlayers()) {
            if (p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE) continue;
            double d = p.getLocation().distanceSquared(z.getLocation());
            if (d > bd || !valid(type, fac, owner, p)) continue;
            best = p; bd = d;
        }
        return best;
    }

    private boolean valid(String type, String fac, UUID owner, Player p) {
        if (owner != null && owner.equals(p.getUniqueId())) return false;
        Faction pf = pl.factions.of(p.getUniqueId());
        if (fac != null && pf != null && (pf.name.equalsIgnoreCase(fac) || pl.factions.allied(pf.name, fac))) return false;
        if (type.equals("soldier")) return fac != null && pf != null && pl.factions.atWar(fac, pf.name);
        return true;
    }

    // ---------- events ----------
    @EventHandler
    public void onTarget(EntityTargetEvent e) {
        // vanilla zombie targeting is disabled for bots; only our AI (reason CUSTOM) may set targets
        if (isBot(e.getEntity()) && e.getReason() != EntityTargetEvent.TargetReason.CUSTOM) e.setCancelled(true);
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent e) {
        if (!isBot(e.getEntity())) return;
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity s) d = s;
        if (d instanceof Player p && pl.factions.friendly(p, e.getEntity())) { e.setCancelled(true); return; }
        String type = e.getEntity().getPersistentDataContainer().get(kType, PersistentDataType.STRING);
        if ("training".equals(type) && d instanceof Player p) {
            p.sendActionBar(U.c("<yellow>Damage: <white>" + String.format("%.1f", e.getFinalDamage())));
            e.setCancelled(true);
            U.particle(e.getEntity().getLocation().add(0, 1.5, 0), Particle.CRIT, 8, 0.3);
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof Zombie z) || !isBot(z)) return;
        var pdc = z.getPersistentDataContainer();
        String type = pdc.get(kType, PersistentDataType.STRING);
        String fac = pdc.get(kFac, PersistentDataType.STRING);
        String ownerS = pdc.get(kOwner, PersistentDataType.STRING);
        e.getDrops().clear();
        e.setDroppedExp(type.equals("boss") ? 200 : 20);
        Player k = z.getKiller();
        if (k != null) {
            Faction kf = pl.factions.of(k.getUniqueId());
            if (kf != null) { pl.factions.mission(kf, "kill_bots"); pl.factions.addXp(kf, type.equals("boss") ? 150 : 10); }
            if (type.equals("boss") || type.equals("null")) {
                pl.data.get(k).points += type.equals("boss") ? 5 : 2;
                U.msg(k, "<light_purple>+" + (type.equals("boss") ? 5 : 2) + " NULL points");
                double chance = pl.getConfig().getDouble("spoke.drop-chance-boss", 0.002);
                if (type.equals("boss") && !pl.data.get(k).spoke && Math.random() < chance) {
                    pl.data.get(k).spoke = true;
                    Bukkit.broadcast(U.c("<gradient:#ffd700:#ff4500><bold>" + k.getName() + " HAS CLAIMED SPOKE'S POWER!"));
                }
            }
        }
        int respawn = pl.getConfig().getInt("bots." + type + ".respawn-seconds", 0);
        Location h = home(z);
        if (respawn > 0 && h != null) {
            UUID owner = ownerS == null ? null : UUID.fromString(ownerS);
            Bukkit.getScheduler().runTaskLater(pl, () -> spawn(h, type, fac, owner), respawn * 20L);
        }
    }
}
