package com.unstable.smp;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.regex.Pattern;

/** Factions, claims, diplomacy, kits, progression and missions. */
class FactionManager implements Listener {
    static final List<String> COLORS = List.of("red", "gold", "yellow", "green", "aqua", "blue", "light_purple",
            "dark_purple", "dark_red", "dark_green", "dark_aqua", "white", "gray", "dark_gray");
    static final Pattern NAME = Pattern.compile("^[A-Za-z0-9]{3,16}$");

    final UnstableSMP pl;
    final File file;
    final Map<String, Faction> byName = new LinkedHashMap<>();
    final Map<UUID, String> byPlayer = new HashMap<>();
    final Map<String, String> claims = new HashMap<>();           // "world;cx;cz" -> faction (lowercase)
    final Map<UUID, String> invites = new HashMap<>();
    final Map<String, Set<String>> allyRequests = new HashMap<>();

    FactionManager(UnstableSMP pl) {
        this.pl = pl;
        file = new File(pl.getDataFolder(), "factions.yml");
        // Faction powers: perks while standing in your own territory
        Bukkit.getScheduler().runTaskTimer(pl, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) {
                Faction f = of(p.getUniqueId());
                if (f == null) continue;
                String owner = claims.get(key(p.getLocation()));
                if (owner == null || !owner.equalsIgnoreCase(f.name)) continue;
                if (f.level >= 3) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 140, 0, true, false));
                if (f.level >= 5) p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 140, 0, true, false));
                if (f.level >= 8) p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 140, 0, true, false));
            }
        }, 100L, 100L);
    }

    // ---------- lookup ----------
    Faction of(UUID u) { String n = byPlayer.get(u); return n == null ? null : byName.get(n.toLowerCase()); }
    Faction get(String n) { return n == null ? null : byName.get(n.toLowerCase()); }
    static String key(Location l) { return l.getWorld().getName() + ";" + (l.getBlockX() >> 4) + ";" + (l.getBlockZ() >> 4); }

    boolean can(Faction f, UUID u, String perm) {
        Rank r = f.members.get(u);
        if (r == null) return false;
        Rank need = Rank.parse(pl.getConfig().getString("factions.permissions." + perm, "LEADER"), Rank.LEADER);
        return r.ordinal() >= need.ordinal();
    }

    int maxMembers(Faction f) {
        return pl.getConfig().getInt("factions.max-members-base", 10) + (f.level - 1) * pl.getConfig().getInt("factions.max-members-per-level", 5);
    }
    int maxClaims(Faction f) {
        return pl.getConfig().getInt("factions.max-claims-base", 5) + (f.level - 1) * pl.getConfig().getInt("factions.max-claims-per-level", 3);
    }
    int claimCount(Faction f) { int n = 0; for (String v : claims.values()) if (v.equalsIgnoreCase(f.name)) n++; return n; }
    long xpNeeded(Faction f) { return (long) f.level * pl.getConfig().getInt("factions.xp-per-level", 500); }

    boolean allied(String a, String b) { Faction f = get(a); return f != null && f.allies.contains(b.toLowerCase()); }
    boolean atWar(String a, String b) { Faction f = get(a); return f != null && f.wars.contains(b.toLowerCase()); }

    /** True when the entity should never be harmed by / target the player (same faction, allies, own bots). */
    boolean friendly(Player p, Entity e) {
        Faction pf = of(p.getUniqueId());
        if (e instanceof Player q) {
            if (p.equals(q)) return true;
            Faction qf = of(q.getUniqueId());
            return pf != null && qf != null && (pf == qf || pf.allies.contains(qf.name.toLowerCase()));
        }
        String bf = e.getPersistentDataContainer().get(pl.bots.kFac, PersistentDataType.STRING);
        String bo = e.getPersistentDataContainer().get(pl.bots.kOwner, PersistentDataType.STRING);
        if (bo != null && bo.equals(p.getUniqueId().toString())) return true;
        return bf != null && pf != null && (pf.name.equalsIgnoreCase(bf) || pf.allies.contains(bf.toLowerCase()));
    }

    // ---------- actions (return an error message or null) ----------
    String create(Player p, String name, String color, String icon) {
        if (of(p.getUniqueId()) != null) return "You are already in a faction.";
        if (!NAME.matcher(name).matches()) return "Name must be 3-16 letters/numbers.";
        if (get(name) != null) return "That faction name is taken.";
        if (!COLORS.contains(color)) color = "white";
        Faction f = new Faction();
        f.name = name; f.color = color; f.icon = icon;
        f.members.put(p.getUniqueId(), Rank.LEADER);
        byName.put(name.toLowerCase(), f);
        byPlayer.put(p.getUniqueId(), name);
        Bukkit.broadcast(U.c("<gray>The faction " + f.tag() + " <gray>has been founded by <white>" + p.getName() + "<gray>!"));
        return null;
    }

    String disband(Player p) {
        Faction f = of(p.getUniqueId());
        if (f == null) return "You are not in a faction.";
        if (f.members.get(p.getUniqueId()) != Rank.LEADER) return "Only the leader can disband.";
        for (UUID u : f.members.keySet()) byPlayer.remove(u);
        claims.values().removeIf(v -> v.equalsIgnoreCase(f.name));
        for (Faction o : byName.values()) { o.allies.remove(f.name.toLowerCase()); o.wars.remove(f.name.toLowerCase()); }
        byName.remove(f.name.toLowerCase());
        Bukkit.broadcast(U.c("<gray>The faction " + f.tag() + " <gray>has been disbanded."));
        return null;
    }

    String invite(Player p, Player t) {
        Faction f = of(p.getUniqueId());
        if (f == null) return "You are not in a faction.";
        if (!can(f, p.getUniqueId(), "invite")) return "Your rank cannot invite.";
        if (of(t.getUniqueId()) != null) return "That player is already in a faction.";
        if (f.members.size() >= maxMembers(f)) return "Faction is full. Level up for more slots.";
        invites.put(t.getUniqueId(), f.name);
        U.msg(t, "You were invited to " + f.tag() + "<gray>. Type <white>/f accept</white> within "
                + pl.getConfig().getInt("factions.invite-expire-seconds", 60) + "s.");
        UUID id = t.getUniqueId();
        Bukkit.getScheduler().runTaskLater(pl, () -> invites.remove(id, f.name),
                20L * pl.getConfig().getInt("factions.invite-expire-seconds", 60));
        return null;
    }

    String accept(Player p) {
        String n = invites.remove(p.getUniqueId());
        Faction f = get(n);
        if (f == null) return "You have no pending invite.";
        if (of(p.getUniqueId()) != null) return "You are already in a faction.";
        if (f.members.size() >= maxMembers(f)) return "That faction is full.";
        f.members.put(p.getUniqueId(), Rank.RECRUIT);
        byPlayer.put(p.getUniqueId(), f.name);
        broadcast(f, "<white>" + p.getName() + " <gray>joined the faction!");
        return null;
    }

    String leave(Player p) {
        Faction f = of(p.getUniqueId());
        if (f == null) return "You are not in a faction.";
        if (f.members.get(p.getUniqueId()) == Rank.LEADER) return "Leaders must transfer leadership or disband.";
        f.members.remove(p.getUniqueId());
        byPlayer.remove(p.getUniqueId());
        broadcast(f, "<white>" + p.getName() + " <gray>left the faction.");
        return null;
    }

    String kick(Player p, String targetName) {
        Faction f = of(p.getUniqueId());
        if (f == null) return "You are not in a faction.";
        if (!can(f, p.getUniqueId(), "kick")) return "Your rank cannot kick.";
        UUID t = findMember(f, targetName);
        if (t == null) return "No such member.";
        if (f.members.get(t).ordinal() >= f.members.get(p.getUniqueId()).ordinal()) return "You can only kick lower ranks.";
        f.members.remove(t);
        byPlayer.remove(t);
        broadcast(f, "<white>" + targetName + " <gray>was kicked by " + p.getName() + ".");
        return null;
    }

    String promote(Player p, String targetName, boolean up) {
        Faction f = of(p.getUniqueId());
        if (f == null) return "You are not in a faction.";
        if (!can(f, p.getUniqueId(), "promote")) return "Your rank cannot change ranks.";
        UUID t = findMember(f, targetName);
        if (t == null) return "No such member.";
        Rank mine = f.members.get(p.getUniqueId()), cur = f.members.get(t);
        Rank next = up ? cur.up() : cur.down();
        if (next == Rank.LEADER) return "Use /f leader <player> to hand over leadership.";
        if (cur.ordinal() >= mine.ordinal() || next.ordinal() >= mine.ordinal()) return "You can only manage ranks below your own.";
        f.members.put(t, next);
        broadcast(f, "<white>" + targetName + " <gray>is now <white>" + next.label + "<gray>.");
        return null;
    }

    String transfer(Player p, String targetName) {
        Faction f = of(p.getUniqueId());
        if (f == null || f.members.get(p.getUniqueId()) != Rank.LEADER) return "Only the leader can do that.";
        UUID t = findMember(f, targetName);
        if (t == null || t.equals(p.getUniqueId())) return "No such member.";
        f.members.put(t, Rank.LEADER);
        f.members.put(p.getUniqueId(), Rank.CO_LEADER);
        broadcast(f, "<white>" + targetName + " <gray>is the new leader.");
        return null;
    }

    String setHome(Player p) {
        Faction f = of(p.getUniqueId());
        if (f == null) return "You are not in a faction.";
        if (!can(f, p.getUniqueId(), "sethome")) return "Your rank cannot set the home.";
        f.home = p.getLocation();
        broadcast(f, "<gray>Faction home updated.");
        return null;
    }

    String home(Player p) {
        Faction f = of(p.getUniqueId());
        if (f == null) return "You are not in a faction.";
        if (f.home == null) return "No faction home is set.";
        p.teleport(f.home);
        U.sound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1f);
        return null;
    }

    String claim(Player p) {
        Faction f = of(p.getUniqueId());
        if (f == null) return "You are not in a faction.";
        if (!can(f, p.getUniqueId(), "claim")) return "Your rank cannot claim land.";
        if (pl.lobby.isLobby(p.getLocation())) return "You cannot claim the lobby.";
        String k = key(p.getLocation());
        if (claims.containsKey(k)) return "This chunk is already claimed.";
        if (claimCount(f) >= maxClaims(f)) return "Claim limit reached (" + maxClaims(f) + "). Level up for more.";
        claims.put(k, f.name.toLowerCase());
        broadcast(f, "<gray>Chunk claimed by <white>" + p.getName() + "<gray> (" + claimCount(f) + "/" + maxClaims(f) + ").");
        return null;
    }

    String unclaim(Player p) {
        Faction f = of(p.getUniqueId());
        if (f == null) return "You are not in a faction.";
        if (!can(f, p.getUniqueId(), "unclaim")) return "Your rank cannot unclaim.";
        String k = key(p.getLocation());
        if (!f.name.equalsIgnoreCase(claims.get(k))) return "Your faction does not own this chunk.";
        claims.remove(k);
        return null;
    }

    String ally(Player p, String other) {
        Faction f = of(p.getUniqueId()), o = get(other);
        if (f == null) return "You are not in a faction.";
        if (!can(f, p.getUniqueId(), "diplomacy")) return "Your rank cannot manage diplomacy.";
        if (o == null || o == f) return "Unknown faction.";
        if (f.wars.contains(o.name.toLowerCase())) return "End the war first (/f peace).";
        if (allyRequests.getOrDefault(o.name.toLowerCase(), Set.of()).contains(f.name.toLowerCase())) {
            f.allies.add(o.name.toLowerCase()); o.allies.add(f.name.toLowerCase());
            allyRequests.get(o.name.toLowerCase()).remove(f.name.toLowerCase());
            broadcast(f, "<gray>You are now allied with " + o.tag());
            broadcast(o, "<gray>You are now allied with " + f.tag());
        } else {
            allyRequests.computeIfAbsent(f.name.toLowerCase(), k -> new HashSet<>()).add(o.name.toLowerCase());
            broadcast(o, f.tag() + " <gray>wants an alliance. Leaders: <white>/f ally " + f.name);
            U.msg(p, "Alliance request sent.");
        }
        return null;
    }

    String war(Player p, String other) {
        Faction f = of(p.getUniqueId()), o = get(other);
        if (f == null) return "You are not in a faction.";
        if (!can(f, p.getUniqueId(), "diplomacy")) return "Your rank cannot manage diplomacy.";
        if (o == null || o == f) return "Unknown faction.";
        f.allies.remove(o.name.toLowerCase()); o.allies.remove(f.name.toLowerCase());
        f.wars.add(o.name.toLowerCase()); o.wars.add(f.name.toLowerCase());
        Bukkit.broadcast(U.c(f.tag() + " <red>declared WAR on " + o.tag() + "<red>!"));
        return null;
    }

    String peace(Player p, String other) {
        Faction f = of(p.getUniqueId()), o = get(other);
        if (f == null) return "You are not in a faction.";
        if (!can(f, p.getUniqueId(), "diplomacy")) return "Your rank cannot manage diplomacy.";
        if (o == null) return "Unknown faction.";
        f.wars.remove(o.name.toLowerCase()); o.wars.remove(f.name.toLowerCase());
        broadcast(f, "<gray>Peace with " + o.tag()); broadcast(o, "<gray>Peace with " + f.tag());
        return null;
    }

    // ---------- kits ----------
    String createKit(Player p, String name, Rank min, int cooldown) {
        Faction f = of(p.getUniqueId());
        if (f == null) return "You are not in a faction.";
        if (!can(f, p.getUniqueId(), "kits")) return "Your rank cannot manage kits.";
        if (!name.matches("[A-Za-z0-9]{2,16}")) return "Kit name: 2-16 letters/numbers.";
        Kit k = new Kit();
        k.name = name; k.minRank = min; k.cooldown = Math.max(0, cooldown);
        PlayerInventory inv = p.getInventory();
        for (ItemStack it : inv.getContents()) if (it != null && it.getType() != Material.AIR) k.items.add(it.clone());
        if (k.items.isEmpty()) return "Put the items (with your enchantments) in your inventory first.";
        f.kits.put(name.toLowerCase(), k);
        return null;
    }

    String claimKit(Player p, Faction f, String name, boolean bypass) {
        Kit k = f.kits.get(name.toLowerCase());
        if (k == null) return "No such kit.";
        Rank r = f.members.get(p.getUniqueId());
        if (r == null) return "You are not in that faction.";
        if (!bypass && r.ordinal() < k.minRank.ordinal()) return "Requires rank " + k.minRank.label + ".";
        PlayerData d = pl.data.get(p);
        String ck = f.name.toLowerCase() + "_" + k.name.toLowerCase();
        long now = System.currentTimeMillis();
        long last = d.kitUse.getOrDefault(ck, 0L);
        if (!bypass && now - last < k.cooldown * 1000L)
            return "Kit on cooldown for " + ((k.cooldown * 1000L - (now - last)) / 1000) + "s.";
        if (!bypass) d.kitUse.put(ck, now);                    // set BEFORE giving (anti-dupe)
        for (ItemStack it : k.items) {
            Map<Integer, ItemStack> left = p.getInventory().addItem(it.clone());
            for (ItemStack l : left.values()) p.getWorld().dropItemNaturally(p.getLocation(), l);
        }
        return null;
    }

    // ---------- progression ----------
    void addXp(Faction f, long amt) {
        f.xp += amt;
        while (f.xp >= xpNeeded(f)) {
            f.xp -= xpNeeded(f);
            f.level++;
            broadcast(f, "<gold><bold>LEVEL UP! <gray>Your faction is now level <white>" + f.level
                    + "<gray>. New member and claim slots unlocked!");
        }
    }

    void mission(Faction f, String id) {
        ConfigurationSection s = pl.getConfig().getConfigurationSection("factions.missions." + id);
        if (s == null) return;
        int n = f.missions.merge(id, 1, Integer::sum);
        if (n >= s.getInt("amount", 10)) {
            f.missions.put(id, 0);
            addXp(f, s.getInt("xp", 100));
            broadcast(f, "<green>Mission complete: <white>" + s.getString("description", id) + " <gray>(+" + s.getInt("xp") + " XP)");
        }
    }

    void broadcast(Faction f, String m) {
        for (UUID u : f.members.keySet()) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) p.sendMessage(U.c(f.tag() + " <dark_gray>» <gray>" + m));
        }
    }

    UUID findMember(Faction f, String name) {
        for (UUID u : f.members.keySet()) {
            OfflinePlayer op = Bukkit.getOfflinePlayer(u);
            if (name.equalsIgnoreCase(op.getName())) return u;
        }
        return null;
    }

    /** Called from PowerManager when a player kills a player. */
    void onKill(Player killer, Player victim) {
        Faction kf = of(killer.getUniqueId()), vf = of(victim.getUniqueId());
        if (kf == null) return;
        kf.kills++;
        addXp(kf, pl.getConfig().getInt("factions.xp-per-kill", 25));
        mission(kf, "kill_players");
        if (vf != null && kf.wars.contains(vf.name.toLowerCase())) addXp(kf, 50);
    }

    // ---------- protection ----------
    private boolean denied(Player p, Location l) {
        if (p.hasPermission("unstable.admin")) return false;
        String owner = claims.get(key(l));
        if (owner == null) return false;
        Faction f = of(p.getUniqueId());
        return f == null || !f.name.equalsIgnoreCase(owner);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (denied(e.getPlayer(), e.getBlock().getLocation())) { e.setCancelled(true); U.msg(e.getPlayer(), "<red>This land is claimed."); }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (denied(e.getPlayer(), e.getBlock().getLocation())) { e.setCancelled(true); U.msg(e.getPlayer(), "<red>This land is claimed."); }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null || !(b.getState() instanceof org.bukkit.block.Container)) return;
        if (denied(e.getPlayer(), b.getLocation())) { e.setCancelled(true); U.msg(e.getPlayer(), "<red>This container is protected."); }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent e) {
        if (pl.getConfig().getBoolean("factions.friendly-fire", false)) return;
        if (!(e.getEntity() instanceof Player victim)) return;
        Entity d = e.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity s) d = s;
        if (d instanceof Player attacker && !attacker.equals(victim) && friendly(attacker, victim)) e.setCancelled(true);
    }

    // ---------- persistence ----------
    void load() {
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = y.getConfigurationSection("factions");
        if (root != null) for (String k : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(k);
            Faction f = new Faction();
            f.name = s.getString("name", k);
            f.color = s.getString("color", "white");
            f.description = s.getString("description", "");
            f.icon = s.getString("icon", "SHIELD");
            f.level = s.getInt("level", 1);
            f.xp = s.getLong("xp");
            f.kills = s.getInt("kills");
            f.created = s.getLong("created");
            f.home = s.getLocation("home");
            f.allies.addAll(s.getStringList("allies"));
            f.wars.addAll(s.getStringList("wars"));
            ConfigurationSection m = s.getConfigurationSection("members");
            if (m != null) for (String u : m.getKeys(false)) {
                UUID id = UUID.fromString(u);
                f.members.put(id, Rank.parse(m.getString(u, "RECRUIT"), Rank.RECRUIT));
                byPlayer.put(id, f.name);
            }
            ConfigurationSection ms = s.getConfigurationSection("missions");
            if (ms != null) for (String a : ms.getKeys(false)) f.missions.put(a, ms.getInt(a));
            ConfigurationSection ks = s.getConfigurationSection("kits");
            if (ks != null) for (String a : ks.getKeys(false)) {
                ConfigurationSection kk = ks.getConfigurationSection(a);
                Kit kit = new Kit();
                kit.name = kk.getString("name", a);
                kit.minRank = Rank.parse(kk.getString("rank", "MEMBER"), Rank.MEMBER);
                kit.cooldown = kk.getInt("cooldown", 3600);
                for (Object o : kk.getList("items", List.of())) if (o instanceof ItemStack it) kit.items.add(it);
                f.kits.put(a, kit);
            }
            byName.put(f.name.toLowerCase(), f);
        }
        ConfigurationSection cl = y.getConfigurationSection("claims");
        if (cl != null) for (String k : cl.getKeys(false)) claims.put(k.replace('|', ';'), cl.getString(k));
    }

    void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Faction f : byName.values()) {
            String p = "factions." + f.name.toLowerCase();
            y.set(p + ".name", f.name); y.set(p + ".color", f.color); y.set(p + ".description", f.description);
            y.set(p + ".icon", f.icon); y.set(p + ".level", f.level); y.set(p + ".xp", f.xp);
            y.set(p + ".kills", f.kills); y.set(p + ".created", f.created); y.set(p + ".home", f.home);
            y.set(p + ".allies", new ArrayList<>(f.allies)); y.set(p + ".wars", new ArrayList<>(f.wars));
            for (Map.Entry<UUID, Rank> e : f.members.entrySet()) y.set(p + ".members." + e.getKey(), e.getValue().name());
            for (Map.Entry<String, Integer> e : f.missions.entrySet()) y.set(p + ".missions." + e.getKey(), e.getValue());
            for (Map.Entry<String, Kit> e : f.kits.entrySet()) {
                String kp = p + ".kits." + e.getKey();
                y.set(kp + ".name", e.getValue().name); y.set(kp + ".rank", e.getValue().minRank.name());
                y.set(kp + ".cooldown", e.getValue().cooldown); y.set(kp + ".items", e.getValue().items);
            }
        }
        for (Map.Entry<String, String> e : claims.entrySet()) y.set("claims." + e.getKey().replace(';', '|'), e.getValue());
        try { pl.getDataFolder().mkdirs(); y.save(file); }
        catch (IOException ex) { pl.getLogger().warning("Could not save factions.yml: " + ex.getMessage()); }
    }

    List<Faction> top() {
        List<Faction> l = new ArrayList<>(byName.values());
        l.sort((a, b) -> a.level != b.level ? b.level - a.level : Long.compare(b.xp, a.xp));
        return l;
    }
}
