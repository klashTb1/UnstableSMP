package com.unstable.smp;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;

enum NullAbility {
    DASH("NULL Dash", 15, 4, Material.FEATHER),
    TELEPORT("NULL Teleport", 25, 8, Material.ENDER_PEARL),
    EXPLOSION("NULL Explosion", 40, 15, Material.TNT),
    SHIELD("NULL Shield", 30, 20, Material.SHIELD),
    VOID_STRIKE("NULL Void Strike", 35, 12, Material.ENDER_EYE),
    TRANSFORMATION("NULL Transformation", 60, 60, Material.NETHER_STAR),
    ENERGY_BLAST("NULL Energy Blast", 30, 6, Material.BLAZE_ROD);

    final String title; final int cost, cd; final Material icon;
    NullAbility(String t, int c, int cd, Material i) { title = t; cost = c; this.cd = cd; icon = i; }
    static NullAbility of(String s) { try { return valueOf(s.toUpperCase()); } catch (Exception e) { return null; } }
}

/** NULL Power, Spoke's Power, energy, NULL Core item, kill/death stats. */
class PowerManager implements Listener {
    final UnstableSMP pl;
    final NamespacedKey kCore;
    final Map<String, Long> cooldowns = new HashMap<>();
    final Map<UUID, Long> transformed = new HashMap<>();      // Spoke transformation end time
    final Set<UUID> charging = new HashSet<>();

    PowerManager(UnstableSMP pl) {
        this.pl = pl;
        kCore = new NamespacedKey(pl, "null_core");
        // energy regen + action bar
        Bukkit.getScheduler().runTaskTimer(pl, () -> {
            double regen = pl.getConfig().getDouble("power.energy-regen-per-second", 2.0);
            double max = pl.getConfig().getDouble("power.max-energy", 100);
            for (Player p : Bukkit.getOnlinePlayers()) {
                PlayerData d = pl.data.get(p);
                d.energy = Math.min(max, d.energy + regen);
            }
        }, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(pl, () -> {
            double max = pl.getConfig().getDouble("power.max-energy", 100);
            for (Player p : Bukkit.getOnlinePlayers()) {
                PlayerData d = pl.data.get(p);
                if (!d.energyBar || (d.levels.isEmpty() && !d.spoke)) continue;
                boolean spoke = isTransformed(p);
                p.sendActionBar(U.c((spoke ? "<gold><bold>SPOKE " : "<dark_purple><bold>NULL ") + "<reset>" + U.bar(d.energy, max, 20)
                        + " <white>" + (int) d.energy + "<gray>/" + (int) max));
            }
        }, 10L, 10L);
        // Spoke aura
        Bukkit.getScheduler().runTaskTimer(pl, () -> {
            long now = System.currentTimeMillis();
            transformed.entrySet().removeIf(e -> e.getValue() < now);
            for (UUID u : transformed.keySet()) {
                Player p = Bukkit.getPlayer(u);
                if (p == null) continue;
                U.particle(p.getLocation().add(0, 1, 0), Particle.FLAME, 6, 0.4);
                U.particle(p.getLocation().add(0, 1, 0), Particle.END_ROD, 3, 0.5);
            }
        }, 5L, 5L);
    }

    boolean isTransformed(Player p) { return transformed.getOrDefault(p.getUniqueId(), 0L) > System.currentTimeMillis(); }

    ItemStack coreItem() {
        ItemStack it = U.item(Material.NETHER_STAR, "<gradient:#8a2be2:#00e5ff><bold>NULL Core",
                "<gray>Right-click: use selected ability", "<gray>Shift + Right-click: cycle ability");
        var m = it.getItemMeta();
        m.getPersistentDataContainer().set(kCore, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    boolean isCore(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(kCore, PersistentDataType.BYTE);
    }

    // ---------- cooldown / energy helpers ----------
    private boolean ready(Player p, String id, int seconds, boolean notify) {
        String k = p.getUniqueId() + id;
        long now = System.currentTimeMillis(), until = cooldowns.getOrDefault(k, 0L);
        if (until > now) {
            if (notify) p.sendActionBar(U.c("<red>On cooldown: " + ((until - now) / 1000 + 1) + "s"));
            return false;
        }
        cooldowns.put(k, now + seconds * 1000L);
        return true;
    }

    private boolean spend(Player p, double cost) {
        PlayerData d = pl.data.get(p);
        if (d.energy < cost) { p.sendActionBar(U.c("<red>Not enough energy (" + (int) cost + " needed)")); return false; }
        d.energy -= cost;
        return true;
    }

    // ---------- NULL abilities ----------
    boolean cast(Player p, NullAbility a) {
        PlayerData d = pl.data.get(p);
        int lvl = d.levels.getOrDefault(a.name(), 0);
        if (lvl <= 0) { U.msg(p, "<red>You haven't unlocked " + a.title + "."); return false; }
        int cd = pl.getConfig().getInt("power.cooldowns." + a.name().toLowerCase(), a.cd);
        if (!ready(p, a.name(), cd, true)) return false;
        if (!spend(p, a.cost)) { cooldowns.remove(p.getUniqueId() + a.name()); return false; }
        Location loc = p.getLocation();
        Vector dir = p.getEyeLocation().getDirection();
        switch (a) {
            case DASH -> {
                p.setVelocity(dir.clone().multiply(1.0 + 0.3 * lvl).setY(Math.max(0.15, dir.getY() * 0.5)));
                U.particle(loc, Particle.CLOUD, 25, 0.4);
                U.sound(loc, Sound.ENTITY_ENDER_DRAGON_FLAP, 1.4f);
            }
            case TELEPORT -> blink(p, 8 + 4 * lvl);
            case EXPLOSION -> {
                double r = 4 + lvl;
                U.particle(loc.clone().add(0, 1, 0), Particle.EXPLOSION_EMITTER, 1, 0);
                U.sound(loc, Sound.ENTITY_GENERIC_EXPLODE, 0.8f);
                for (Entity e : p.getNearbyEntities(r, r, r)) {
                    if (!(e instanceof LivingEntity le) || pl.factions.friendly(p, e)) continue;
                    le.damage(6 + 2 * lvl, p);
                    le.setVelocity(le.getLocation().toVector().subtract(loc.toVector()).normalize().multiply(1.1).setY(0.5));
                }
            }
            case SHIELD -> {
                int ticks = 20 * (5 + 2 * lvl);
                p.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, ticks, Math.min(4, lvl)));
                p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, ticks, Math.min(2, lvl / 2)));
                ring(loc.clone().add(0, 1, 0), 1.5, Particle.END_ROD);
                U.sound(loc, Sound.BLOCK_BEACON_ACTIVATE, 1.5f);
            }
            case VOID_STRIKE -> {
                RayTraceResult r = p.getWorld().rayTraceEntities(p.getEyeLocation(), dir, 20, 1.2,
                        e -> e instanceof LivingEntity && !e.equals(p) && !pl.factions.friendly(p, e));
                if (r == null || r.getHitEntity() == null) { U.msg(p, "<gray>No target in range."); cooldowns.remove(p.getUniqueId() + a.name()); d.energy += a.cost; return false; }
                LivingEntity t = (LivingEntity) r.getHitEntity();
                for (int i = 0; i < 10; i++) U.particle(t.getLocation().add(0, i * 0.5, 0), Particle.PORTAL, 20, 0.3);
                t.damage(8 + 3 * lvl, p);
                t.addPotionEffect(new PotionEffect(PotionEffectType.BLINDNESS, 40, 0));
                U.sound(t.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 1.2f);
            }
            case TRANSFORMATION -> {
                int ticks = 20 * (10 + 2 * lvl);
                p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ticks, 1));
                p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, ticks, Math.min(2, lvl / 2)));
                p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, ticks, 0));
                ring(loc.clone().add(0, 1, 0), 1.2, Particle.PORTAL);
                U.sound(loc, Sound.ENTITY_WITHER_SPAWN, 1.6f);
                p.showTitle(net.kyori.adventure.title.Title.title(U.c("<dark_purple><bold>NULL"), U.c("<gray>Transformation active")));
            }
            case ENERGY_BLAST -> beam(p, 30, 7 + 2 * lvl, Particle.END_ROD);
        }
        return true;
    }

    void blink(Player p, double dist) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection();
        RayTraceResult r = p.getWorld().rayTraceBlocks(eye, dir, dist, FluidCollisionMode.NEVER, true);
        Location dest = r == null ? eye.clone().add(dir.clone().multiply(dist))
                : r.getHitPosition().toLocation(p.getWorld()).subtract(dir.clone().multiply(0.6));
        dest.subtract(0, 1.62, 0);
        dest.setYaw(p.getLocation().getYaw());
        dest.setPitch(p.getLocation().getPitch());
        U.particle(p.getLocation().add(0, 1, 0), Particle.REVERSE_PORTAL, 40, 0.4);
        p.teleport(dest);
        U.particle(dest.clone().add(0, 1, 0), Particle.REVERSE_PORTAL, 40, 0.4);
        U.sound(dest, Sound.ENTITY_ENDERMAN_TELEPORT, 1.2f);
    }

    /** Hits every non-friendly living entity along a line once. */
    void beam(Player p, double range, double damage, Particle part) {
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        Set<UUID> hit = new HashSet<>();
        U.sound(eye, Sound.ENTITY_BLAZE_SHOOT, 0.8f);
        for (double i = 1; i <= range; i += 0.5) {
            Location pt = eye.clone().add(dir.clone().multiply(i));
            if (pt.getBlock().getType().isSolid()) break;
            U.particle(pt, part, 2, 0.05);
            for (Entity e : pt.getWorld().getNearbyEntities(pt, 1.1, 1.1, 1.1)) {
                if (e instanceof LivingEntity le && !e.equals(p) && !pl.factions.friendly(p, e) && hit.add(e.getUniqueId())) le.damage(damage, p);
            }
        }
    }

    void ring(Location c, double r, Particle part) {
        for (int i = 0; i < 24; i++) {
            double a = i * Math.PI / 12;
            U.particle(c.clone().add(Math.cos(a) * r, 0, Math.sin(a) * r), part, 1, 0);
        }
    }

    // ---------- Spoke's Power ----------
    boolean spoke(Player p, String mode) {
        PlayerData d = pl.data.get(p);
        if (!d.spoke) { U.msg(p, "<red>You do not hold Spoke's Power."); return false; }
        var cfg = pl.getConfig();
        switch (mode.toLowerCase()) {
            case "transform" -> {
                if (isTransformed(p)) { U.msg(p, "<gray>Already transformed."); return false; }
                if (!ready(p, "spoke_t", cfg.getInt("spoke.cooldown-transform", 90), true)) return false;
                if (!spend(p, cfg.getInt("spoke.energy-cost-transform", 50))) { cooldowns.remove(p.getUniqueId() + "spoke_t"); return false; }
                int secs = cfg.getInt("spoke.transform-seconds", 20);
                new BukkitRunnable() {   // custom activation animation: rising golden spiral
                    int t = 0;
                    public void run() {
                        if (!p.isOnline() || t > 30) {
                            cancel();
                            if (!p.isOnline()) return;
                            transformed.put(p.getUniqueId(), System.currentTimeMillis() + secs * 1000L);
                            int ticks = secs * 20;
                            p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ticks, 3));
                            p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, ticks, 2));
                            p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, ticks, 0));
                            p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, ticks, 1));
                            U.particle(p.getLocation().add(0, 1, 0), Particle.EXPLOSION_EMITTER, 1, 0);
                            U.sound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 1.2f);
                            p.showTitle(net.kyori.adventure.title.Title.title(U.c("<gradient:#ffd700:#ff4500><bold>SPOKE AWAKENED"), U.c("<gray>The power answers you")));
                            return;
                        }
                        double a = t * 0.6, y = t * 0.08;
                        for (int k = 0; k < 2; k++) {
                            double ang = a + k * Math.PI;
                            U.particle(p.getLocation().add(Math.cos(ang) * 1.3, y, Math.sin(ang) * 1.3), Particle.FLAME, 2, 0);
                        }
                        if (t % 6 == 0) U.sound(p.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.5f + t * 0.03f);
                        t++;
                    }
                }.runTaskTimer(pl, 0L, 1L);
            }
            case "beam" -> {
                if (!isTransformed(p)) { U.msg(p, "<red>Transform first (/spoke transform)."); return false; }
                if (!ready(p, "spoke_b", cfg.getInt("spoke.cooldown-beam", 8), true)) return false;
                if (!spend(p, cfg.getInt("spoke.energy-cost-beam", 30))) { cooldowns.remove(p.getUniqueId() + "spoke_b"); return false; }
                beam(p, 40, 16, Particle.FLAME);
                U.sound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 1.5f);
            }
            case "ultimate" -> {
                if (!isTransformed(p)) { U.msg(p, "<red>Transform first (/spoke transform)."); return false; }
                if (charging.contains(p.getUniqueId())) return false;
                if (!ready(p, "spoke_u", cfg.getInt("spoke.cooldown-ultimate", 180), true)) return false;
                if (!spend(p, cfg.getInt("spoke.energy-cost-ultimate", 100))) { cooldowns.remove(p.getUniqueId() + "spoke_u"); return false; }
                charging.add(p.getUniqueId());
                p.showTitle(net.kyori.adventure.title.Title.title(U.c("<gradient:#ffd700:#ff4500><bold>SPOKE'S ULTIMATE"), U.c("<gray>Charging...")));
                new BukkitRunnable() {
                    int t = 0;
                    public void run() {
                        if (!p.isOnline()) { charging.remove(p.getUniqueId()); cancel(); return; }
                        Location c = p.getLocation();
                        if (t < 40) {
                            ring(c.clone().add(0, 0.2 + t * 0.05, 0), 6 - t * 0.12, Particle.FLAME);
                            if (t % 8 == 0) U.sound(c, Sound.BLOCK_BEACON_AMBIENT, 0.6f + t * 0.02f);
                            t++;
                            return;
                        }
                        cancel();
                        charging.remove(p.getUniqueId());
                        c.getWorld().strikeLightningEffect(c);
                        U.particle(c.clone().add(0, 1, 0), Particle.EXPLOSION_EMITTER, 3, 1.5);
                        U.sound(c, Sound.ENTITY_GENERIC_EXPLODE, 0.6f);
                        for (Entity e : p.getNearbyEntities(12, 8, 12)) {
                            if (!(e instanceof LivingEntity le) || pl.factions.friendly(p, e)) continue;
                            le.damage(25, p);
                            le.setVelocity(new Vector(0, 1.0, 0));
                            c.getWorld().strikeLightningEffect(le.getLocation());
                        }
                    }
                }.runTaskTimer(pl, 0L, 1L);
            }
            default -> { U.msg(p, "<gray>/spoke <transform|beam|ultimate>"); return false; }
        }
        return true;
    }

    // ---------- listeners ----------
    @EventHandler
    public void onJoin(PlayerJoinEvent e) { pl.data.get(e.getPlayer()); }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!isCore(p.getInventory().getItemInMainHand())) return;
        e.setCancelled(true);
        PlayerData d = pl.data.get(p);
        if (p.isSneaking()) {
            List<String> unlocked = new ArrayList<>();
            for (NullAbility a : NullAbility.values()) if (d.levels.getOrDefault(a.name(), 0) > 0) unlocked.add(a.name());
            if (unlocked.isEmpty()) { U.msg(p, "<gray>Unlock abilities in the Powers menu first."); return; }
            int i = unlocked.indexOf(d.selected);
            d.selected = unlocked.get((i + 1) % unlocked.size());
            p.sendActionBar(U.c("<light_purple>Selected: <white>" + NullAbility.of(d.selected).title));
        } else {
            NullAbility a = NullAbility.of(d.selected);
            if (a != null) cast(p, a);
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player v = e.getEntity();
        pl.data.get(v).deaths++;
        Player k = v.getKiller();
        if (k != null && !k.equals(v)) {
            PlayerData kd = pl.data.get(k);
            kd.kills++;
            kd.points += pl.getConfig().getInt("power.points-per-kill", 1);
            pl.factions.onKill(k, v);
        }
    }
}
