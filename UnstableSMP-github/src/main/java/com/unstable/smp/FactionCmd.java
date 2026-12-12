package com.unstable.smp;

import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

import java.util.*;

/** /faction (/f) */
class FactionCmd implements CommandExecutor, TabCompleter {
    final UnstableSMP pl;
    FactionCmd(UnstableSMP pl) { this.pl = pl; }

    private static final List<String> SUBS = List.of("create", "disband", "invite", "accept", "leave", "kick", "promote",
            "demote", "leader", "desc", "color", "sethome", "home", "claim", "unclaim", "ally", "war", "peace", "info",
            "list", "top", "kit", "menu");

    @Override
    public boolean onCommand(CommandSender s, Command c, String l, String[] a) {
        if (!(s instanceof Player p)) { U.msg(s, "Players only."); return true; }
        if (!p.hasPermission("unstable.faction")) { U.msg(p, "<red>No permission."); return true; }
        FactionManager fm = pl.factions;
        if (a.length == 0 || a[0].equalsIgnoreCase("menu")) { pl.menus.factions(p); return true; }
        String err = null;
        String arg1 = a.length > 1 ? a[1] : "";
        Faction f = fm.of(p.getUniqueId());
        switch (a[0].toLowerCase()) {
            case "create" -> err = a.length < 2 ? "Usage: /f create <name> [color]" : fm.create(p, a[1], a.length > 2 ? a[2].toLowerCase() : "white", "SHIELD");
            case "disband" -> err = fm.disband(p);
            case "invite" -> { Player t = Bukkit.getPlayerExact(arg1); err = t == null ? "Player not online." : fm.invite(p, t); }
            case "accept" -> err = fm.accept(p);
            case "leave" -> err = fm.leave(p);
            case "kick" -> err = fm.kick(p, arg1);
            case "promote" -> err = fm.promote(p, arg1, true);
            case "demote" -> err = fm.promote(p, arg1, false);
            case "leader" -> err = fm.transfer(p, arg1);
            case "desc" -> {
                if (f == null) err = "You are not in a faction.";
                else if (!fm.can(f, p.getUniqueId(), "description")) err = "Your rank cannot change the description.";
                else f.description = String.join(" ", Arrays.copyOfRange(a, 1, a.length));
            }
            case "color" -> {
                if (f == null || !fm.can(f, p.getUniqueId(), "description")) err = "You cannot change the color.";
                else if (!FactionManager.COLORS.contains(arg1.toLowerCase())) err = "Colors: " + FactionManager.COLORS;
                else f.color = arg1.toLowerCase();
            }
            case "sethome" -> err = fm.setHome(p);
            case "home" -> err = fm.home(p);
            case "claim" -> err = fm.claim(p);
            case "unclaim" -> err = fm.unclaim(p);
            case "ally" -> err = fm.ally(p, arg1);
            case "war" -> err = fm.war(p, arg1);
            case "peace" -> err = fm.peace(p, arg1);
            case "info" -> { Faction t = a.length > 1 ? fm.get(arg1) : f; if (t == null) err = "Faction not found."; else info(p, t); }
            case "list", "top" -> { int i = 1; for (Faction t : fm.top()) { p.sendMessage(U.c("<gray>" + i++ + ". " + t.tag() + " <gray>Lv" + t.level + " - " + t.members.size() + " members")); if (i > 10) break; } }
            case "kit" -> err = kit(p, f, a);
            default -> err = "Unknown subcommand. Try /f menu";
        }
        if (err != null) U.msg(p, "<red>" + err);
        else if (!List.of("info", "list", "top").contains(a[0].toLowerCase())) U.msg(p, "<green>Done.");
        return true;
    }

    private String kit(Player p, Faction f, String[] a) {
        if (f == null) return "You are not in a faction.";
        FactionManager fm = pl.factions;
        if (a.length < 2) return "Usage: /f kit <create|delete|list|claim|give> ...";
        switch (a[1].toLowerCase()) {
            case "create": // /f kit create <name> <rank> <cooldownSeconds>  (copies your inventory incl. enchantments)
                if (a.length < 5) return "Usage: /f kit create <name> <minRank> <cooldownSeconds>";
                int cd;
                try { cd = Integer.parseInt(a[4]); } catch (NumberFormatException e) { return "Cooldown must be a number."; }
                return fm.createKit(p, a[2], Rank.parse(a[3], Rank.MEMBER), cd);
            case "delete":
                if (a.length < 3) return "Usage: /f kit delete <name>";
                if (!fm.can(f, p.getUniqueId(), "kits")) return "Your rank cannot manage kits.";
                return f.kits.remove(a[2].toLowerCase()) == null ? "No such kit." : null;
            case "list":
                for (Kit k : f.kits.values()) p.sendMessage(U.c("<gray>- <white>" + k.name + " <gray>(" + k.minRank.label + ", " + k.cooldown + "s, " + k.items.size() + " items)"));
                return null;
            case "claim":
                if (a.length < 3) return "Usage: /f kit claim <name>";
                return fm.claimKit(p, f, a[2], false);
            case "give":
                if (a.length < 4) return "Usage: /f kit give <name> <player>";
                if (!fm.can(f, p.getUniqueId(), "kitgive")) return "Your rank cannot distribute kits.";
                Player t = Bukkit.getPlayerExact(a[3]);
                if (t == null || fm.of(t.getUniqueId()) != f) return "That player is not an online member.";
                String r = fm.claimKit(t, f, a[2], true);
                if (r == null) U.msg(t, "You received a faction kit from " + p.getName() + ".");
                return r;
            default: return "Unknown kit subcommand.";
        }
    }

    private void info(Player p, Faction f) {
        FactionManager fm = pl.factions;
        StringBuilder mem = new StringBuilder();
        for (Map.Entry<UUID, Rank> e : f.members.entrySet())
            mem.append(Bukkit.getOfflinePlayer(e.getKey()).getName()).append(" (").append(e.getValue().label).append(") ");
        p.sendMessage(U.c("<dark_gray>=== " + f.tag() + " <dark_gray>==="));
        p.sendMessage(U.c("<gray>" + U.esc(f.description)));
        p.sendMessage(U.c("<gray>Level <white>" + f.level + " <gray>XP <white>" + f.xp + "/" + fm.xpNeeded(f) + " <gray>Kills <white>" + f.kills));
        p.sendMessage(U.c("<gray>Territory <white>" + fm.claimCount(f) + "/" + fm.maxClaims(f) + " <gray>Members <white>" + f.members.size() + "/" + fm.maxMembers(f)));
        p.sendMessage(U.c("<gray>Allies <white>" + f.allies + " <gray>Wars <red>" + f.wars));
        p.sendMessage(U.c("<gray>Members: <white>" + mem));
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) { for (String x : SUBS) if (x.startsWith(a[0].toLowerCase())) out.add(x); }
        else if (a.length == 2 && List.of("invite", "kick", "promote", "demote", "leader").contains(a[0].toLowerCase()))
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        else if (a.length == 2 && List.of("ally", "war", "peace", "info").contains(a[0].toLowerCase()))
            for (Faction f : pl.factions.byName.values()) out.add(f.name);
        else if (a.length == 2 && a[0].equalsIgnoreCase("color")) out.addAll(FactionManager.COLORS);
        return out;
    }
}
