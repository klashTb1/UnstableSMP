package com.unstable.smp;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

import java.util.*;

/** /unstable, /null, /spoke, /stasis, /play */
class UnstableCmd implements CommandExecutor, TabCompleter {
    final UnstableSMP pl;
    UnstableCmd(UnstableSMP pl) { this.pl = pl; }

    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        switch (c.getName().toLowerCase()) {
            case "play" -> { if (s instanceof Player p && p.hasPermission("unstable.play")) pl.lobby.play(p); }
            case "null" -> nullCmd(s, a);
            case "spoke" -> { if (s instanceof Player p) pl.powers.spoke(p, a.length > 0 ? a[0] : "transform"); }
            case "stasis" -> stasis(s, a);
            default -> unstable(s, a);
        }
        return true;
    }

    private void nullCmd(CommandSender s, String[] a) {
        if (!(s instanceof Player p)) return;
        if (a.length == 0) { pl.menus.powers(p); return; }
        switch (a[0].toLowerCase()) {
            case "core" -> p.getInventory().addItem(pl.powers.coreItem());
            case "use" -> {
                NullAbility ab = a.length > 1 ? NullAbility.of(a[1]) : null;
                if (ab == null) U.msg(p, "<red>Unknown ability. " + Arrays.toString(NullAbility.values()));
                else pl.powers.cast(p, ab);
            }
            default -> pl.menus.powers(p);
        }
    }

    private void stasis(CommandSender s, String[] a) {
        if (a.length == 0) { U.msg(s, "/stasis <enter|set|build|put <player> [sec]|release <player>>"); return; }
        StasisManager sm = pl.stasis;
        switch (a[0].toLowerCase()) {
            case "enter" -> { if (s instanceof Player p && p.hasPermission("unstable.stasis.use")) sm.enter(p, pl.getConfig().getInt("stasis.default-seconds", 60)); else U.msg(s, "<red>No permission."); }
            case "set", "build" -> {
                if (!U.admin(s) || !(s instanceof Player p)) { U.msg(s, "<red>Admin only."); return; }
                if (a[0].equalsIgnoreCase("build")) sm.build(p.getLocation()); else sm.setChamber(p.getLocation());
                U.msg(p, "<green>Stasis chamber location saved.");
            }
            case "put" -> {
                if (!U.admin(s)) { U.msg(s, "<red>Admin only."); return; }
                Player t = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : null;
                if (t == null) { U.msg(s, "<red>Player not online."); return; }
                int sec = pl.getConfig().getInt("stasis.default-seconds", 60);
                if (a.length > 2) try { sec = Integer.parseInt(a[2]); } catch (NumberFormatException ignored) {}
                sm.enter(t, sec);
            }
            case "release" -> {
                if (!U.admin(s)) { U.msg(s, "<red>Admin only."); return; }
                Player t = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : null;
                if (t == null) { U.msg(s, "<red>Player not online."); return; }
                sm.release(t);
            }
            default -> U.msg(s, "<red>Unknown subcommand.");
        }
    }

    private void unstable(CommandSender s, String[] a) {
        if (a.length == 0 || a[0].equalsIgnoreCase("menu")) { if (s instanceof Player p) pl.menus.main(p); return; }
        String sub = a[0].toLowerCase();
        if (sub.equals("settings") || sub.equals("options")) { if (s instanceof Player p) pl.menus.settings(p); return; }
        if (sub.equals("play")) { if (s instanceof Player p) pl.lobby.play(p); return; }
        if (sub.equals("lobby") && a.length == 1) { if (s instanceof Player p) pl.lobby.toLobby(p); return; }
        if (!U.admin(s)) { U.msg(s, "<red>No permission."); return; }
        switch (sub) {
            case "reload" -> { pl.reloadConfig(); U.msg(s, "<green>Config reloaded."); }
            case "save" -> { pl.saveAll(); U.msg(s, "<green>Data saved."); }
            case "lobby" -> {
                if (!(s instanceof Player p)) return;
                if (a[1].equalsIgnoreCase("set")) { pl.getConfig().set("lobby.spawn", p.getLocation()); pl.saveConfig(); U.msg(p, "<green>Lobby spawn set."); }
                else if (a[1].equalsIgnoreCase("build")) { pl.lobby.build(p.getLocation()); U.msg(p, "<green>Lobby platform built. Step on the centre pad to Play."); }
            }
            case "give" -> { // /unstable give <weapon|core> <player> <id>
                if (a.length < 3) { U.msg(s, "/unstable give <weapon|core> <player> [weapon]"); return; }
                Player t = Bukkit.getPlayerExact(a[2]);
                if (t == null) { U.msg(s, "<red>Player not online."); return; }
                if (a[1].equalsIgnoreCase("core")) t.getInventory().addItem(pl.powers.coreItem());
                else {
                    Weapon w = a.length > 3 ? Weapon.of(a[3]) : null;
                    if (w == null) { U.msg(s, "<red>Weapons: " + Arrays.toString(Weapon.values())); return; }
                    t.getInventory().addItem(pl.weapons.create(w));
                }
                U.msg(s, "<green>Given.");
            }
            case "points" -> { // /unstable points <player> <amount>
                Player t = a.length > 2 ? Bukkit.getPlayerExact(a[1]) : null;
                if (t == null) { U.msg(s, "/unstable points <player> <amount>"); return; }
                try { pl.data.get(t).points += Integer.parseInt(a[2]); U.msg(s, "<green>Done."); } catch (NumberFormatException e) { U.msg(s, "<red>Number expected."); }
            }
            case "spoke" -> { // /unstable spoke <give|take> <player>
                Player t = a.length > 2 ? Bukkit.getPlayerExact(a[2]) : null;
                if (t == null) { U.msg(s, "/unstable spoke <give|take> <player>"); return; }
                boolean give = a[1].equalsIgnoreCase("give");
                pl.data.get(t).spoke = give;
                if (give) Bukkit.broadcast(U.c("<gradient:#ffd700:#ff4500><bold>" + t.getName() + " HAS CLAIMED SPOKE'S POWER!"));
                U.msg(s, "<green>Done.");
            }
            case "bot" -> bot(s, a);
            case "building" -> building(s, a);
            default -> U.msg(s, "<red>Unknown subcommand.");
        }
    }

    private void bot(CommandSender s, String[] a) {
        if (a.length < 2) { U.msg(s, "/unstable bot <spawn <type> [faction]|clear>"); return; }
        if (a[1].equalsIgnoreCase("clear")) { U.msg(s, "<green>Removed " + pl.bots.clear() + " bots."); return; }
        if (!a[1].equalsIgnoreCase("spawn") || a.length < 3 || !(s instanceof Player p)) { U.msg(s, "Types: " + BotManager.TYPES); return; }
        String type = a[2].toLowerCase();
        if (!BotManager.TYPES.contains(type)) { U.msg(s, "<red>Types: " + BotManager.TYPES); return; }
        String fac = a.length > 3 ? a[3] : null;
        Faction f = fac == null ? null : pl.factions.get(fac);
        if (fac != null && f == null) { U.msg(s, "<red>Unknown faction."); return; }
        // friendly bots follow the spawner; faction bots belong to the named faction
        UUID owner = type.equals("friendly") ? p.getUniqueId() : null;
        pl.bots.spawn(p.getLocation(), type, f == null ? null : f.name, owner);
        U.msg(s, "<green>Spawned " + type + " bot.");
    }

    private void building(CommandSender s, String[] a) {
        if (a.length < 2) { U.msg(s, "/unstable building <set <id> <weapon|none> <radius> <name...>|remove <id>|list>"); return; }
        switch (a[1].toLowerCase()) {
            case "set" -> {
                if (!(s instanceof Player p) || a.length < 6) { U.msg(s, "/unstable building set <id> <weapon|none> <radius> <name...>"); return; }
                double r;
                try { r = Double.parseDouble(a[4]); } catch (NumberFormatException e) { U.msg(s, "<red>Radius must be a number."); return; }
                pl.buildings.set(a[2], String.join(" ", Arrays.copyOfRange(a, 5, a.length)), p.getLocation(), a[3].equalsIgnoreCase("none") ? null : a[3], r);
                U.msg(s, "<green>Building registered.");
            }
            case "remove" -> U.msg(s, a.length > 2 && pl.buildings.remove(a[2]) ? "<green>Removed." : "<red>Not found.");
            default -> { for (var b : pl.buildings.buildings.values()) U.msg(s, "<white>" + b.id + " <gray>- " + b.name); }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        List<String> out = new ArrayList<>();
        String n = c.getName().toLowerCase();
        if (n.equals("unstable") && a.length == 1) out.addAll(List.of("menu", "settings", "play", "lobby", "give", "points", "spoke", "bot", "building", "reload", "save"));
        else if (n.equals("null") && a.length == 1) out.addAll(List.of("use", "core"));
        else if (n.equals("null") && a.length == 2) for (NullAbility ab : NullAbility.values()) out.add(ab.name().toLowerCase());
        else if (n.equals("spoke") && a.length == 1) out.addAll(List.of("transform", "beam", "ultimate"));
        else if (n.equals("stasis") && a.length == 1) out.addAll(List.of("enter", "set", "build", "put", "release"));
        else if (n.equals("unstable") && a.length == 3 && a[0].equalsIgnoreCase("bot")) out.addAll(BotManager.TYPES);
        String last = a.length == 0 ? "" : a[a.length - 1].toLowerCase();
        out.removeIf(x -> !x.startsWith(last));
        return out;
    }
}
