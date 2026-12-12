package com.unstable.smp;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.*;

/** Stasis Chamber: players are suspended inside a glass pod until released by timer or admin. */
class StasisManager implements Listener {
    final UnstableSMP pl;
    final Map<UUID, Location> frozen = new HashMap<>();   // player -> where to return them
    final Map<UUID, Long> until = new HashMap<>();        // 0 = manual release only

    StasisManager(UnstableSMP pl) {
        this.pl = pl;
        Bukkit.getScheduler().runTaskTimer(pl, this::tick, 10L, 10L);
    }

    Location chamber() { return pl.getConfig().getLocation("stasis.location"); }
    double radius() { return pl.getConfig().getDouble("stasis.radius", 6); }

    boolean inChamber(Location l) {
        Location c = chamber();
        return c != null && c.getWorld().equals(l.getWorld()) && c.distance(l) <= radius();
    }

    void setChamber(Location l) { pl.getConfig().set("stasis.location", l); pl.saveConfig(); }

    /** Builds a 5x5x6 glass pod with a lit floor centred on the given location. */
    void build(Location c) {
        World w = c.getWorld();
        int bx = c.getBlockX(), by = c.getBlockY(), bz = c.getBlockZ();
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = -1; y <= 5; y++) {
            boolean edge = Math.abs(x) == 2 || Math.abs(z) == 2;
            Material m = Material.AIR;
            if (y == -1) m = (x == 0 && z == 0) ? Material.CRYING_OBSIDIAN : Material.SEA_LANTERN;
            else if (y == 5) m = Material.TINTED_GLASS;
            else if (edge) m = (Math.abs(x) == 2 && Math.abs(z) == 2) ? Material.POLISHED_BLACKSTONE : Material.PURPLE_STAINED_GLASS;
            Block b = w.getBlockAt(bx + x, by + y, bz + z);
            b.setType(m, false);
        }
        w.getBlockAt(bx, by - 2, bz).setType(Material.BEACON, false);
        setChamber(new Location(w, bx + 0.5, by, bz + 0.5));
    }

    void enter(Player p, int seconds) {
        Location c = chamber();
        if (c == null) { U.msg(p, "<red>No stasis chamber is set."); return; }
        if (frozen.containsKey(p.getUniqueId())) return;
        Location back = p.getLocation();
        // activation animation
        new BukkitRunnable() {
            int t = 0;
            public void run() {
                if (!p.isOnline()) { cancel(); return; }
                if (t >= 30) {
                    cancel();
                    frozen.put(p.getUniqueId(), back);
                    until.put(p.getUniqueId(), seconds > 0 ? System.currentTimeMillis() + seconds * 1000L : 0L);
                    p.teleport(c);
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, PotionEffect.INFINITE_DURATION, 9, true, false));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, PotionEffect.INFINITE_DURATION, 4, true, false));
                    U.sound(c, Sound.BLOCK_END_PORTAL_SPAWN, 1.5f);
                    p.showTitle(net.kyori.adventure.title.Title.title(U.c("<aqua><bold>STASIS"), U.c("<gray>You are suspended in time")));
                    return;
                }
                pl.powers.ring(p.getLocation().add(0, t * 0.07, 0), 1.2, Particle.SOUL_FIRE_FLAME);
                if (t % 10 == 0) U.sound(p.getLocation(), Sound.BLOCK_BEACON_POWER_SELECT, 0.7f + t * 0.02f);
                t++;
            }
        }.runTaskTimer(pl, 0L, 2L);
    }

    void release(Player p) {
        Location back = frozen.remove(p.getUniqueId());
        until.remove(p.getUniqueId());
        if (back == null) return;
        p.removePotionEffect(PotionEffectType.SLOWNESS);
        p.removePotionEffect(PotionEffectType.RESISTANCE);
        U.particle(p.getLocation().add(0, 1, 0), Particle.END_ROD, 60, 0.6);
        U.sound(p.getLocation(), Sound.BLOCK_BEACON_DEACTIVATE, 1.2f);
        p.teleport(back);
        p.sendActionBar(U.c("<green>You have been released from stasis."));
    }

    void releaseAll() {
        for (UUID u : new ArrayList<>(frozen.keySet())) { Player p = Bukkit.getPlayer(u); if (p != null) release(p); }
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (UUID u : new ArrayList<>(frozen.keySet())) {
            Player p = Bukkit.getPlayer(u);
            if (p == null) continue;
            long end = until.getOrDefault(u, 0L);
            if (end > 0 && now >= end) { release(p); continue; }
            U.particle(p.getLocation().add(0, 1, 0), Particle.SNOWFLAKE, 6, 0.4);
            p.sendActionBar(U.c("<aqua>STASIS <gray>" + (end > 0 ? ((end - now) / 1000) + "s remaining" : "awaiting release")));
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (!frozen.containsKey(e.getPlayer().getUniqueId())) return;
        Location f = e.getFrom(), t = e.getTo();
        if (f.getX() != t.getX() || f.getY() != t.getY() || f.getZ() != t.getZ()) { t.setX(f.getX()); t.setY(f.getY()); t.setZ(f.getZ()); }
    }

    @EventHandler
    public void onTeleport(PlayerTeleportEvent e) {
        if (frozen.containsKey(e.getPlayer().getUniqueId()) && e.getCause() != PlayerTeleportEvent.TeleportCause.PLUGIN && !U.admin(e.getPlayer()))
            e.setCancelled(true);
    }

    @EventHandler
    public void onDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && frozen.containsKey(p.getUniqueId())) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { if (frozen.containsKey(e.getPlayer().getUniqueId())) release(e.getPlayer()); }

    // chamber protection
    @EventHandler
    public void onBreak(BlockBreakEvent e) { if (inChamber(e.getBlock().getLocation()) && !U.admin(e.getPlayer())) e.setCancelled(true); }
    @EventHandler
    public void onPlace(BlockPlaceEvent e) { if (inChamber(e.getBlock().getLocation()) && !U.admin(e.getPlayer())) e.setCancelled(true); }
}
