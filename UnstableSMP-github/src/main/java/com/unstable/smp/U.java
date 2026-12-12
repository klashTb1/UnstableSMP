package com.unstable.smp;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

/** Small helper methods used everywhere. */
final class U {
    static final MiniMessage MM = MiniMessage.miniMessage();
    private U() {}

    static Component c(String s) { return MM.deserialize(s).decoration(TextDecoration.ITALIC, false); }
    static String esc(String s) { return MM.escapeTags(s); }

    static void msg(CommandSender s, String m) {
        s.sendMessage(MM.deserialize("<gradient:#8a2be2:#00e5ff><bold>UNSTABLE</bold></gradient> <dark_gray>» <gray>" + m));
    }

    static ItemStack item(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta im = it.getItemMeta();
        im.displayName(c(name));
        if (lore.length > 0) {
            List<Component> l = new ArrayList<>();
            for (String s : lore) l.add(c(s));
            im.lore(l);
        }
        it.setItemMeta(im);
        return it;
    }

    /** Particles are only sent to nearby players who have them enabled. */
    static void particle(Location l, Particle p, int n, double spread) {
        UnstableSMP pl = UnstableSMP.get();
        for (Player o : l.getWorld().getPlayers()) {
            if (o.getLocation().distanceSquared(l) > 1600) continue;
            if (!pl.data.get(o.getUniqueId()).particles) continue;
            o.spawnParticle(p, l, n, spread, spread, spread, 0.02);
        }
    }

    static void sound(Location l, Sound s, float pitch) {
        UnstableSMP pl = UnstableSMP.get();
        for (Player o : l.getWorld().getPlayers()) {
            if (o.getLocation().distanceSquared(l) > 1024) continue;
            if (!pl.data.get(o.getUniqueId()).sounds) continue;
            o.playSound(l, s, 1f, pitch);
        }
    }

    static boolean admin(CommandSender s) { return s.hasPermission("unstable.admin"); }

    static String bar(double v, double max, int len) {
        int f = (int) Math.round(Math.max(0, Math.min(1, v / max)) * len);
        return "<light_purple>" + "▮".repeat(f) + "<dark_gray>" + "▮".repeat(len - f);
    }
}
