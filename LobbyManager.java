package com.unstable.smp;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.FoodLevelChangeEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.*;

/** Lobby spawn, protection, menu item and the Play pad. */
class LobbyManager implements Listener {
    final UnstableSMP pl;
    final NamespacedKey kMenu;
    final Map<UUID, Long> playCd = new HashMap<>();

    LobbyManager(UnstableSMP pl) { this.pl = pl; kMenu = new NamespacedKey(pl, "menu_item"); }

    Location spawn() { return pl.getConfig().getLocation("lobby.spawn"); }

    boolean isLobby(Location l) {
        Location s = spawn();
        if (s == null || l.getWorld() == null || !s.getWorld().equals(l.getWorld())) return false;
        int r = pl.getConfig().getInt("lobby.protect-radius", 60);
        return r < 0 || s.distanceSquared(l) <= (double) r * r;
    }

    ItemStack menuItem() {
        ItemStack it = U.item(Material.NETHER_STAR, "<gradient:#8a2be2:#00e5ff><bold>Unstable Menu",
                "<gray>Right-click: Main menu", "<gray>Shift + Right-click: Settings");
        var m = it.getItemMeta();
        m.getPersistentDataContainer().set(kMenu, PersistentDataType.BYTE, (byte) 1);
        it.setItemMeta(m);
        return it;
    }

    boolean isMenuItem(ItemStack it) {
        return it != null && it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(kMenu, PersistentDataType.BYTE);
    }

    /** Generates a simple themed lobby platform with a glowing PLAY pad in the centre. */
    void build(Location c) {
        World w = c.getWorld();
        int bx = c.getBlockX(), by = c.getBlockY() - 1, bz = c.getBlockZ(), R = 12;
        for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
            double d = Math.sqrt(x * x + z * z);
            if (d > R) continue;
            Material m = d > R - 1 ? Material.SEA_LANTERN : (d < 2 ? Material.CRYING_OBSIDIAN : ((x + z) % 2 == 0 ? Material.POLISHED_BLACKSTONE : Material.DEEPSLATE_TILES));
            w.getBlockAt(bx + x, by, bz + z).setType(m, false);
        }
        int[][] pil = {{-8, -8}, {8, -8}, {-8, 8}, {8, 8}};
        for (int[] p : pil) for (int y = 1; y <= 6; y++)
            w.getBlockAt(bx + p[0], by + y, bz + p[1]).setType(y == 6 ? Material.SEA_LANTERN : Material.POLISHED_BLACKSTONE_BRICKS, false);
        pl.getConfig().set("lobby.spawn", new Location(w, bx + 0.5, by + 1, bz + 4.5, 180f, 0f));
        pl.getConfig().set("lobby.pad", new Location(w, bx, by, bz));
        pl.saveConfig();
    }

    void play(Player p) {
        World w = Bukkit.getWorld(pl.getConfig().getString("play.world", "world"));
        if (w == null) { U.msg(p, "<red>Survival world not found. Check play.world in config.yml."); return; }
        U.particle(p.getLocation().add(0, 1, 0), Particle.PORTAL, 80, 0.6);
        p.teleport(w.getSpawnLocation());
        U.sound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.8f);
        p.showTitle(net.kyori.adventure.title.Title.title(U.c("<gradient:#8a2be2:#00e5ff><bold>UNSTABLE SMP"), U.c("<gray>Good luck out there")));
    }

    void toLobby(Player p) {
        Location s = spawn();
        if (s == null) { U.msg(p, "<red>No lobby set. An admin must run /unstable lobby set."); return; }
        p.teleport(s);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (pl.getConfig().getBoolean("lobby.send-on-join", true) && spawn() != null) toLobby(p);
        if (pl.getConfig().getBoolean("lobby.give-menu-item", true)) {
            boolean has = false;
            for (ItemStack it : p.getInventory().getContents()) if (isMenuItem(it)) { has = true; break; }
            if (!has) p.getInventory().setItem(8, menuItem());
        }
        p.sendMessage(U.c("<gradient:#8a2be2:#00e5ff><bold>Welcome to Unstable SMP!</bold></gradient> <gray>Use the nether star or <white>/unstable menu<gray>."));
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        if (!isMenuItem(p.getInventory().getItemInMainHand())) return;
        e.setCancelled(true);
        if (p.isSneaking()) pl.menus.settings(p); else pl.menus.main(p);
    }

    /** Keybind substitute: Shift+F opens the main menu; F while holding the menu star opens settings. */
    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (isMenuItem(p.getInventory().getItemInMainHand()) || isMenuItem(p.getInventory().getItemInOffHand())) {
            e.setCancelled(true); pl.menus.settings(p);
        } else if (p.isSneaking()) {
            e.setCancelled(true); pl.menus.main(p);
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent e) {
        if (e.getFrom().getBlockX() == e.getTo().getBlockX() && e.getFrom().getBlockZ() == e.getTo().getBlockZ()) return;
        Location pad = pl.getConfig().getLocation("lobby.pad");
        if (pad == null || !pad.getWorld().equals(e.getTo().getWorld())) return;
        Block below = e.getTo().clone().subtract(0, 1, 0).getBlock();
        if (below.getX() != pad.getBlockX() || below.getZ() != pad.getBlockZ() || below.getY() != pad.getBlockY()) {
            // allow a 2x2 area around centre
            if (Math.abs(below.getX() - pad.getBlockX()) > 1 || Math.abs(below.getZ() - pad.getBlockZ()) > 1 || below.getY() != pad.getBlockY()) return;
        }
        Player p = e.getPlayer();
        long now = System.currentTimeMillis();
        if (playCd.getOrDefault(p.getUniqueId(), 0L) > now) return;
        playCd.put(p.getUniqueId(), now + pl.getConfig().getInt("play.cooldown-seconds", 3) * 1000L);
        play(p);
    }

    // protection
    @EventHandler
    public void onBreak(BlockBreakEvent e) { if (isLobby(e.getBlock().getLocation()) && !U.admin(e.getPlayer())) e.setCancelled(true); }
    @EventHandler
    public void onPlace(BlockPlaceEvent e) { if (isLobby(e.getBlock().getLocation()) && !U.admin(e.getPlayer())) e.setCancelled(true); }
    @EventHandler
    public void onDamage(EntityDamageEvent e) { if (e.getEntity() instanceof Player p && isLobby(p.getLocation())) e.setCancelled(true); }
    @EventHandler
    public void onFood(FoodLevelChangeEvent e) { if (e.getEntity() instanceof Player p && isLobby(p.getLocation())) e.setCancelled(true); }
    @EventHandler
    public void onDrop(PlayerDropItemEvent e) { if (isMenuItem(e.getItemDrop().getItemStack())) e.setCancelled(true); }
}
