package com.unstable.smp;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.*;
import java.util.function.Consumer;

class UMenu implements InventoryHolder {
    final Inventory inv;
    final Map<Integer, Consumer<InventoryClickEvent>> actions = new HashMap<>();
    UMenu(int rows, String title) { inv = Bukkit.createInventory(this, rows * 9, U.c(title)); }
    UMenu set(int slot, ItemStack it, Consumer<InventoryClickEvent> a) {
        inv.setItem(slot, it);
        if (a != null) actions.put(slot, a);
        return this;
    }
    UMenu fill() {
        ItemStack g = U.item(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inv.getSize(); i++) if (inv.getItem(i) == null) inv.setItem(i, g);
        return this;
    }
    @Override public Inventory getInventory() { return inv; }
}

/** All GUIs. Every click inside a plugin menu is cancelled, so menu items can never be taken (anti-dupe). */
class MenuManager implements Listener {
    static class Draft { String name = null, color = "white", icon = "SHIELD"; }
    static final Map<String, Material> COLOR_MAT = new LinkedHashMap<>();
    static {
        COLOR_MAT.put("red", Material.RED_WOOL); COLOR_MAT.put("gold", Material.ORANGE_WOOL);
        COLOR_MAT.put("yellow", Material.YELLOW_WOOL); COLOR_MAT.put("green", Material.LIME_WOOL);
        COLOR_MAT.put("aqua", Material.LIGHT_BLUE_WOOL); COLOR_MAT.put("blue", Material.BLUE_WOOL);
        COLOR_MAT.put("light_purple", Material.PINK_WOOL); COLOR_MAT.put("dark_purple", Material.PURPLE_WOOL);
        COLOR_MAT.put("dark_red", Material.BROWN_WOOL); COLOR_MAT.put("dark_green", Material.GREEN_WOOL);
        COLOR_MAT.put("dark_aqua", Material.CYAN_WOOL); COLOR_MAT.put("white", Material.WHITE_WOOL);
        COLOR_MAT.put("gray", Material.LIGHT_GRAY_WOOL); COLOR_MAT.put("dark_gray", Material.GRAY_WOOL);
    }
    static final List<Material> ICONS = List.of(Material.SHIELD, Material.DIAMOND_SWORD, Material.NETHER_STAR,
            Material.BEACON, Material.TOTEM_OF_UNDYING, Material.ENDER_EYE, Material.GOLDEN_HELMET);

    final UnstableSMP pl;
    final Map<UUID, Draft> drafts = new HashMap<>();
    final Set<UUID> awaitingName = new HashSet<>();

    MenuManager(UnstableSMP pl) { this.pl = pl; }

    private void click(Player p) { if (pl.data.get(p).sounds) p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f); }
    private void back(UMenu m, int slot, Consumer<Player> to) {
        m.set(slot, U.item(Material.ARROW, "<yellow>Back"), e -> { click((Player) e.getWhoClicked()); to.accept((Player) e.getWhoClicked()); });
    }

    // ------------------------------------------------------------ main
    void main(Player p) {
        UMenu m = new UMenu(3, "<gradient:#8a2be2:#00e5ff><bold>Unstable Menu");
        m.set(10, U.item(Material.PLAYER_HEAD, "<aqua>Unstable Profile", "<gray>Your level, faction and power"), e -> { click(p); profile(p); });
        m.set(11, U.item(Material.WHITE_BANNER, "<gold>Factions", "<gray>Create, manage and browse"), e -> { click(p); factions(p); });
        m.set(12, U.item(Material.NETHERITE_SWORD, "<red>Weapons", "<gray>Unstable weapon catalog"), e -> { click(p); weapons(p); });
        m.set(13, U.item(Material.NETHER_STAR, "<light_purple>Powers", "<gray>NULL Power & Spoke's Power"), e -> { click(p); powers(p); });
        m.set(14, U.item(Material.CHEST, "<green>Kits", "<gray>Faction kits"), e -> { click(p); kits(p); });
        m.set(15, U.item(Material.BOOK, "<yellow>Statistics", "<gray>Stats and leaderboards"), e -> { click(p); stats(p); });
        m.set(16, U.item(Material.BRICKS, "<white>Buildings", "<gray>Discovered locations"), e -> { click(p); buildings(p); });
        m.set(22, U.item(Material.COMPARATOR, "<gray>Settings", "<dark_gray>Particles, sounds, effects"), e -> { click(p); settings(p); });
        p.openInventory(m.fill().inv);
    }

    void profile(Player p) {
        PlayerData d = pl.data.get(p);
        Faction f = pl.factions.of(p.getUniqueId());
        UMenu m = new UMenu(3, "<aqua><bold>Unstable Profile");
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta sm = (SkullMeta) head.getItemMeta();
        sm.setOwningPlayer(p);
        sm.displayName(U.c("<white><bold>" + p.getName()));
        sm.lore(List.of(
                U.c("<gray>Faction: " + (f == null ? "<white>None" : f.tag() + " <gray>(" + f.members.get(p.getUniqueId()).label + ")")),
                U.c("<gray>Kills / Deaths: <white>" + d.kills + " / " + d.deaths),
                U.c("<gray>NULL points: <light_purple>" + d.points),
                U.c("<gray>Energy: <white>" + (int) d.energy),
                U.c("<gray>Spoke's Power: " + (d.spoke ? "<gold>Unlocked" : "<dark_gray>Locked")),
                U.c("<gray>Playtime: <white>" + d.playSeconds / 3600 + "h " + (d.playSeconds / 60) % 60 + "m")));
        head.setItemMeta(sm);
        m.set(13, head, null);
        back(m, 22, this::main);
        p.openInventory(m.fill().inv);
    }

    // ------------------------------------------------------------ factions
    void factions(Player p) {
        Faction f = pl.factions.of(p.getUniqueId());
        UMenu m = new UMenu(4, "<gold><bold>Factions");
        if (f == null) {
            m.set(11, U.item(Material.WRITABLE_BOOK, "<green><bold>Create a Faction", "<gray>Pick a name, color and icon"), e -> { click(p); createMenu(p); });
            List<String> lore = new ArrayList<>();
            int i = 1;
            for (Faction t : pl.factions.top()) { lore.add("<gray>" + i++ + ". " + t.tag() + " <gray>Lv" + t.level); if (i > 8) break; }
            if (lore.isEmpty()) lore.add("<dark_gray>No factions yet");
            m.set(15, U.item(Material.GOLD_BLOCK, "<gold>Top Factions", lore.toArray(new String[0])), null);
            m.set(13, U.item(Material.PAPER, "<yellow>Invites", "<gray>Accept with <white>/f accept"), null);
        } else {
            Material icon = Material.matchMaterial(f.icon) == null ? Material.SHIELD : Material.matchMaterial(f.icon);
            FactionManager fm = pl.factions;
            m.set(4, U.item(icon, f.tag(), "<gray>" + U.esc(f.description), "",
                    "<gray>Level <white>" + f.level + " <gray>XP <white>" + f.xp + "/" + fm.xpNeeded(f),
                    "<gray>Kills <white>" + f.kills,
                    "<gray>Territory <white>" + fm.claimCount(f) + "/" + fm.maxClaims(f),
                    "<gray>Members <white>" + f.members.size() + "/" + fm.maxMembers(f),
                    "<gray>Allies <white>" + f.allies.size() + " <gray>Wars <red>" + f.wars.size()), null);
            m.set(10, U.item(Material.RED_BED, "<aqua>Faction Home", "<gray>Teleport to your base"), e -> { p.closeInventory(); String r = fm.home(p); if (r != null) U.msg(p, "<red>" + r); });
            m.set(12, U.item(Material.GRASS_BLOCK, "<green>Claim this chunk", "<gray>Needs permission rank"), e -> { p.closeInventory(); String r = fm.claim(p); if (r != null) U.msg(p, "<red>" + r); });
            List<String> mem = new ArrayList<>();
            for (Map.Entry<UUID, Rank> en : f.members.entrySet()) mem.add("<gray>" + Bukkit.getOfflinePlayer(en.getKey()).getName() + " <dark_gray>- <white>" + en.getValue().label);
            m.set(14, U.item(Material.PLAYER_HEAD, "<white>Members", mem.toArray(new String[0])), null);
            List<String> ms = new ArrayList<>();
            for (var en : pl.getConfig().getConfigurationSection("factions.missions").getKeys(false))
                ms.add("<gray>" + pl.getConfig().getString("factions.missions." + en + ".description") + ": <white>" + f.missions.getOrDefault(en, 0) + "/" + pl.getConfig().getInt("factions.missions." + en + ".amount"));
            m.set(16, U.item(Material.MAP, "<yellow>Missions", ms.toArray(new String[0])), null);
            m.set(20, U.item(Material.CHEST, "<green>Kits", "<gray>Claim your rank's kits"), e -> { click(p); kits(p); });
            String perks = "<gray>Lv3: Speed in territory | Lv5: Resistance | Lv8: Regeneration";
            m.set(24, U.item(Material.BEACON, "<light_purple>Faction Powers", perks), null);
            m.set(26, U.item(Material.BARRIER, "<red>Leave Faction", "<gray>Click to leave"), e -> { p.closeInventory(); String r = fm.leave(p); U.msg(p, r == null ? "<gray>You left the faction." : "<red>" + r); });
        }
        back(m, 31, this::main);
        p.openInventory(m.fill().inv);
    }

    void createMenu(Player p) {
        Draft d = drafts.computeIfAbsent(p.getUniqueId(), k -> new Draft());
        UMenu m = new UMenu(5, "<green><bold>Create a Faction");
        m.set(4, U.item(Material.NAME_TAG, "<white>Name: " + (d.name == null ? "<red>not set" : "<" + d.color + ">" + d.name),
                "<gray>Click, then type the name in chat", "<dark_gray>3-16 letters/numbers"), e -> {
            awaitingName.add(p.getUniqueId());
            p.closeInventory();
            U.msg(p, "Type your faction name in chat (or <white>cancel<gray>).");
        });
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25};
        int i = 0;
        for (Map.Entry<String, Material> en : COLOR_MAT.entrySet()) {
            String col = en.getKey();
            m.set(slots[i++], U.item(en.getValue(), "<" + col + ">" + col.replace('_', ' '), d.color.equals(col) ? "<green>Selected" : "<gray>Click to select"),
                    e -> { d.color = col; click(p); createMenu(p); });
        }
        int j = 28;
        for (Material ic : ICONS) {
            m.set(j++, U.item(ic, "<white>Icon", d.icon.equals(ic.name()) ? "<green>Selected" : "<gray>Click to select"),
                    e -> { d.icon = ic.name(); click(p); createMenu(p); });
        }
        m.set(40, U.item(Material.LIME_CONCRETE, "<green><bold>CREATE", "<gray>Create " + (d.name == null ? "(set a name first)" : d.name)), e -> {
            if (d.name == null) { U.msg(p, "<red>Set a name first."); return; }
            String r = pl.factions.create(p, d.name, d.color, d.icon);
            p.closeInventory();
            if (r != null) U.msg(p, "<red>" + r); else { drafts.remove(p.getUniqueId()); U.msg(p, "<green>Faction created!"); }
        });
        back(m, 36, this::factions);
        p.openInventory(m.fill().inv);
    }

    @EventHandler
    public void onChat(AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (!awaitingName.remove(p.getUniqueId())) return;
        e.setCancelled(true);
        String text = PlainTextComponentSerializer.plainText().serialize(e.message()).trim();
        Bukkit.getScheduler().runTask(pl, () -> {
            if (text.equalsIgnoreCase("cancel")) { createMenu(p); return; }
            if (!FactionManager.NAME.matcher(text).matches()) { U.msg(p, "<red>Invalid name (3-16 letters/numbers)."); createMenu(p); return; }
            if (pl.factions.get(text) != null) { U.msg(p, "<red>That name is taken."); createMenu(p); return; }
            drafts.computeIfAbsent(p.getUniqueId(), k -> new Draft()).name = text;
            createMenu(p);
        });
    }

    // ------------------------------------------------------------ weapons
    void weapons(Player p) {
        UMenu m = new UMenu(3, "<red><bold>Unstable Weapons");
        int slot = 10;
        boolean give = p.hasPermission("unstable.weapons.give");
        for (Weapon w : Weapon.values()) {
            ItemStack it = pl.weapons.create(w);
            var meta = it.getItemMeta();
            List<net.kyori.adventure.text.Component> lore = new ArrayList<>(meta.lore());
            lore.add(U.c(give ? "<green>Click to receive" : "<dark_gray>Found in Unstable buildings"));
            meta.lore(lore);
            it.setItemMeta(meta);
            m.set(slot++, it, e -> { if (give) { p.getInventory().addItem(pl.weapons.create(w)); click(p); } });
        }
        back(m, 22, this::main);
        p.openInventory(m.fill().inv);
    }

    // ------------------------------------------------------------ powers
    void powers(Player p) {
        PlayerData d = pl.data.get(p);
        int max = pl.getConfig().getInt("power.max-ability-level", 5);
        UMenu m = new UMenu(4, "<light_purple><bold>Powers");
        int slot = 10;
        for (NullAbility a : NullAbility.values()) {
            int lvl = d.levels.getOrDefault(a.name(), 0);
            boolean sel = a.name().equals(d.selected);
            m.set(slot++, U.item(a.icon, "<light_purple>" + a.title + (sel ? " <green>(selected)" : ""),
                    "<gray>Level: <white>" + lvl + "/" + max, "<gray>Energy cost: <white>" + a.cost,
                    "<gray>Cooldown: <white>" + pl.getConfig().getInt("power.cooldowns." + a.name().toLowerCase(), a.cd) + "s", "",
                    lvl >= max ? "<gold>MAX LEVEL" : "<green>Left-click: " + (lvl == 0 ? "unlock" : "upgrade") + " <gray>(" + (lvl + 1) + " points)",
                    "<yellow>Right-click: select", "<dark_gray>Points: " + d.points), e -> {
                if (e.isRightClick()) { if (lvl > 0) d.selected = a.name(); else U.msg(p, "<red>Unlock it first."); }
                else if (lvl >= max) U.msg(p, "<gold>Already max level.");
                else if (d.points < lvl + 1) U.msg(p, "<red>You need " + (lvl + 1) + " NULL points.");
                else { d.points -= lvl + 1; d.levels.put(a.name(), lvl + 1); if (lvl == 0) d.selected = a.name(); }
                click(p); powers(p);
            });
        }
        m.set(20, U.item(Material.NETHER_STAR, "<gradient:#8a2be2:#00e5ff>NULL Core", "<gray>Click to receive the NULL Core item"), e -> { p.getInventory().addItem(pl.powers.coreItem()); click(p); });
        if (d.spoke) m.set(24, U.item(Material.BLAZE_POWDER, "<gradient:#ffd700:#ff4500><bold>Spoke's Power",
                "<gray>Left-click: Transform", "<gray>Right-click: Energy beam", "<gray>Shift-click: ULTIMATE"), e -> {
            p.closeInventory();
            pl.powers.spoke(p, e.isShiftClick() ? "ultimate" : e.isRightClick() ? "beam" : "transform");
        });
        else m.set(24, U.item(Material.GRAY_DYE, "<dark_gray>Spoke's Power", "<gray>Legendary. Extremely rare.", "<dark_gray>Locked"), null);
        back(m, 31, this::main);
        p.openInventory(m.fill().inv);
    }

    // ------------------------------------------------------------ kits
    void kits(Player p) {
        Faction f = pl.factions.of(p.getUniqueId());
        UMenu m = new UMenu(4, "<green><bold>Faction Kits");
        if (f == null) m.set(13, U.item(Material.BARRIER, "<red>You are not in a faction"), null);
        else {
            int slot = 10;
            for (Kit k : f.kits.values()) {
                if (slot > 25) break;
                Rank r = f.members.get(p.getUniqueId());
                boolean ok = r.ordinal() >= k.minRank.ordinal();
                m.set(slot++, U.item(ok ? Material.CHEST : Material.ENDER_CHEST, "<green>" + k.name,
                        "<gray>Min rank: <white>" + k.minRank.label, "<gray>Cooldown: <white>" + k.cooldown + "s",
                        "<gray>Items: <white>" + k.items.size(), ok ? "<yellow>Click to claim" : "<red>Rank too low"), e -> {
                    String res = pl.factions.claimKit(p, f, k.name, false);
                    U.msg(p, res == null ? "<green>Kit claimed!" : "<red>" + res);
                    click(p);
                });
            }
            if (f.kits.isEmpty()) m.set(13, U.item(Material.PAPER, "<gray>No kits yet", "<dark_gray>Leaders: /f kit create <name> <rank> <cooldown>"), null);
        }
        back(m, 31, this::main);
        p.openInventory(m.fill().inv);
    }

    // ------------------------------------------------------------ stats
    void stats(Player p) {
        UMenu m = new UMenu(3, "<yellow><bold>Statistics");
        PlayerData d = pl.data.get(p);
        m.set(11, U.item(Material.IRON_SWORD, "<white>Your stats", "<gray>Kills: <white>" + d.kills, "<gray>Deaths: <white>" + d.deaths,
                "<gray>K/D: <white>" + String.format("%.2f", d.deaths == 0 ? d.kills : (double) d.kills / d.deaths)), null);
        List<Map.Entry<UUID, PlayerData>> l = new ArrayList<>(pl.data.players.entrySet());
        l.sort((a, b) -> b.getValue().kills - a.getValue().kills);
        List<String> kl = new ArrayList<>();
        for (int i = 0; i < Math.min(8, l.size()); i++) kl.add("<gray>" + (i + 1) + ". <white>" + l.get(i).getValue().name + " <dark_gray>- <gold>" + l.get(i).getValue().kills);
        m.set(13, U.item(Material.GOLDEN_SWORD, "<gold>Top Killers", kl.toArray(new String[0])), null);
        List<String> fl = new ArrayList<>();
        int i = 1;
        for (Faction f : pl.factions.top()) { fl.add("<gray>" + i++ + ". " + f.tag() + " <dark_gray>- <gold>Lv" + f.level); if (i > 8) break; }
        m.set(15, U.item(Material.GOLD_BLOCK, "<gold>Top Factions", fl.toArray(new String[0])), null);
        back(m, 22, this::main);
        p.openInventory(m.fill().inv);
    }

    // ------------------------------------------------------------ buildings
    void buildings(Player p) {
        PlayerData d = pl.data.get(p);
        UMenu m = new UMenu(4, "<white><bold>Buildings");
        int slot = 10;
        boolean tp = p.hasPermission("unstable.buildings.teleport");
        for (BuildingManager.Building b : pl.buildings.buildings.values()) {
            if (slot > 25) break;
            boolean found = d.discovered.contains(b.id);
            m.set(slot++, U.item(found ? Material.BRICKS : Material.GRAY_CONCRETE, found ? "<green>" + b.name : "<dark_gray>??? Undiscovered",
                    found ? (tp ? "<yellow>Click to teleport" : "<gray>Discovered") : "<gray>Explore the world to find it"), e -> {
                if (found && tp) { p.closeInventory(); p.teleport(b.loc); }
            });
        }
        if (pl.buildings.buildings.isEmpty()) m.set(13, U.item(Material.PAPER, "<gray>No buildings registered", "<dark_gray>Admins: /unstable building set"), null);
        back(m, 31, this::main);
        p.openInventory(m.fill().inv);
    }

    // ------------------------------------------------------------ settings
    void settings(Player p) {
        PlayerData d = pl.data.get(p);
        UMenu m = new UMenu(3, "<gray><bold>Settings");
        m.set(10, toggle(Material.FIREWORK_STAR, "Particles", d.particles), e -> { d.particles = !d.particles; click(p); settings(p); });
        m.set(11, toggle(Material.NOTE_BLOCK, "Sounds", d.sounds), e -> { d.sounds = !d.sounds; click(p); settings(p); });
        m.set(12, toggle(Material.EXPERIENCE_BOTTLE, "Energy bar (action bar)", d.energyBar), e -> { d.energyBar = !d.energyBar; click(p); settings(p); });
        m.set(13, toggle(Material.SPECTRAL_ARROW, "Visual effects / titles", d.visuals), e -> { d.visuals = !d.visuals; click(p); settings(p); });
        m.set(15, U.item(Material.OAK_SIGN, "<yellow>Keybinds",
                "<gray>Shift + F: Main menu", "<gray>F while holding the Unstable star: Settings",
                "<gray>Right-click the star: Main menu", "", "<dark_gray>Servers cannot read the I and H keys.",
                "<dark_gray>See README for client-side binds."), null);
        back(m, 22, this::main);
        p.openInventory(m.fill().inv);
    }

    private ItemStack toggle(Material mat, String name, boolean on) {
        return U.item(mat, "<white>" + name, on ? "<green>ENABLED" : "<red>DISABLED", "<gray>Click to toggle");
    }

    // ------------------------------------------------------------ events
    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof UMenu m)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() == null || !(e.getClickedInventory().getHolder() instanceof UMenu)) return;
        Consumer<InventoryClickEvent> a = m.actions.get(e.getSlot());
        if (a != null) a.accept(e);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof UMenu) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) { drafts.remove(e.getPlayer().getUniqueId()); awaitingName.remove(e.getPlayer().getUniqueId()); }
}
