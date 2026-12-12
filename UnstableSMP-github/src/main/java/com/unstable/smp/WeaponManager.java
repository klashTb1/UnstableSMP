package com.unstable.smp;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;

enum Weapon {
    UNSTABLE_SWORD(Material.NETHERITE_SWORD, "<gradient:#ff00ff:#00ffff><bold>Unstable Sword", 6, 8, "Unstable Dash", "Dash forward, shocking everything in your path."),
    NULL_BLADE(Material.DIAMOND_SWORD, "<dark_purple><bold>NULL Blade", 5, 6, "Null Step", "Blink up to 10 blocks forward."),
    REALITY_BREAKER(Material.MACE, "<red><bold>Reality Breaker", 8, 14, "Reality Slam", "Slam the ground, launching nearby enemies."),
    VOID_BOW(Material.BOW, "<dark_aqua><bold>Void Bow", 0, 0, "Void Arrows", "Arrows wither and deal bonus void damage."),
    CHAOS_AXE(Material.NETHERITE_AXE, "<gold><bold>Chaos Axe", 7, 12, "Chaos Surge", "Inflict random curses on nearby enemies."),
    UNSTABLE_SPEAR(Weapon.mat("NETHERITE_SPEAR", Material.TRIDENT), "<aqua><bold>Unstable Spear", 6, 7, "Spear Lunge", "Lunge forward and impale the first enemy."),
    ENERGY_BLASTER(Material.BREEZE_ROD, "<green><bold>Energy Blaster", 0, 3, "Energy Beam", "Fire a piercing energy beam."),
    SHADOW_DAGGER(Material.GOLDEN_SWORD, "<dark_gray><bold>Shadow Dagger", 4, 10, "Shadow Strike", "Turn invisible and strike from behind.");

    final Material mat; final String name; final double bonus; final int cd; final String ability, desc;
    Weapon(Material m, String n, double b, int cd, String a, String d) { mat = m; name = n; bonus = b; this.cd = cd; ability = a; desc = d; }
    static Material mat(String n, Material fallback) { Material m = Material.matchMaterial(n); return m == null ? fallback : m; }
    static Weapon of(String s) { try { return valueOf(s.toUpperCase()); } catch (Exception e) { return null; } }
}

class WeaponManager implements Listener {
    final UnstableSMP pl;
    final NamespacedKey kWeapon, kVoidArrow;
    final Map<String, Long> cooldowns = new HashMap<>();

    WeaponManager(UnstableSMP pl) {
        this.pl = pl;
        kWeapon = new NamespacedKey(pl, "weapon");
        kVoidArrow = new NamespacedKey(pl, "void_arrow");
    }

    ItemStack create(Weapon w) {
        ItemStack it = U.item(w.mat, w.name, "<gray>" + w.desc, "", "<gold>Ability: <white>" + w.ability,
                "<gold>Cooldown: <white>" + w.cd + "s", "<gold>Bonus damage: <white>" + w.bonus,
                "<dark_purple>Unstable SMP Weapon");
        ItemMeta m = it.getItemMeta();
        m.setUnbreakable(true);
        m.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        m.getPersistentDataContainer().set(kWeapon, PersistentDataType.STRING, w.name());
        it.setItemMeta(m);
        return it;
    }

    Weapon of(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        String s = it.getItemMeta().getPersistentDataContainer().get(kWeapon, PersistentDataType.STRING);
        return s == null ? null : Weapon.of(s);
    }

    private boolean ready(Player p, Weapon w) {
        String k = p.getUniqueId() + w.name();
        long now = System.currentTimeMillis(), until = cooldowns.getOrDefault(k, 0L);
        if (until > now) { p.sendActionBar(U.c("<red>" + w.ability + " ready in " + ((until - now) / 1000 + 1) + "s")); return false; }
        cooldowns.put(k, now + pl.getConfig().getLong("weapons.cooldown." + w.name().toLowerCase(), w.cd) * 1000L);
        return true;
    }

    @EventHandler
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Player p = e.getPlayer();
        Weapon w = of(p.getInventory().getItemInMainHand());
        if (w == null || w == Weapon.VOID_BOW) return;
        e.setCancelled(true);
        if (!ready(p, w)) return;
        Location loc = p.getLocation();
        Vector dir = p.getEyeLocation().getDirection();
        switch (w) {
            case UNSTABLE_SWORD -> {
                p.setVelocity(dir.clone().multiply(1.7).setY(0.2));
                U.sound(loc, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.8f);
                Set<UUID> hit = new HashSet<>();
                new BukkitRunnable() {
                    int t = 0;
                    public void run() {
                        if (t++ > 8 || !p.isOnline()) { cancel(); return; }
                        U.particle(p.getLocation().add(0, 1, 0), Particle.ELECTRIC_SPARK, 15, 0.5);
                        for (Entity en : p.getNearbyEntities(2, 2, 2))
                            if (en instanceof LivingEntity le && !pl.factions.friendly(p, en) && hit.add(en.getUniqueId())) le.damage(8, p);
                    }
                }.runTaskTimer(pl, 0L, 1L);
            }
            case NULL_BLADE -> pl.powers.blink(p, 10);
            case REALITY_BREAKER -> {
                U.particle(loc, Particle.EXPLOSION_EMITTER, 1, 0);
                U.sound(loc, Sound.ENTITY_GENERIC_EXPLODE, 0.7f);
                pl.powers.ring(loc.clone().add(0, 0.2, 0), 5, Particle.CRIT);
                for (Entity en : p.getNearbyEntities(6, 4, 6)) {
                    if (!(en instanceof LivingEntity le) || pl.factions.friendly(p, en)) continue;
                    le.damage(12, p);
                    le.setVelocity(new Vector(0, 0.9, 0));
                }
            }
            case CHAOS_AXE -> {
                PotionEffectType[] fx = {PotionEffectType.POISON, PotionEffectType.SLOWNESS, PotionEffectType.BLINDNESS, PotionEffectType.NAUSEA, PotionEffectType.WEAKNESS};
                Random r = new Random();
                U.sound(loc, Sound.ENTITY_EVOKER_CAST_SPELL, 0.8f);
                for (Entity en : p.getNearbyEntities(6, 3, 6)) {
                    if (!(en instanceof LivingEntity le) || pl.factions.friendly(p, en)) continue;
                    le.addPotionEffect(new PotionEffect(fx[r.nextInt(fx.length)], 100, 1));
                    le.damage(4, p);
                    U.particle(le.getLocation().add(0, 1, 0), Particle.WITCH, 20, 0.4);
                }
            }
            case UNSTABLE_SPEAR -> {
                p.setVelocity(dir.clone().multiply(1.3).setY(0.1));
                RayTraceResult r = p.getWorld().rayTraceEntities(p.getEyeLocation(), dir, 5, 1.0,
                        en -> en instanceof LivingEntity && !en.equals(p) && !pl.factions.friendly(p, en));
                U.particle(loc.add(0, 1, 0), Particle.SWEEP_ATTACK, 5, 0.6);
                if (r != null && r.getHitEntity() instanceof LivingEntity le) le.damage(10, p);
            }
            case ENERGY_BLASTER -> pl.powers.beam(p, 35, 9, Particle.END_ROD);
            case SHADOW_DAGGER -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, 60, 0));
                RayTraceResult r = p.getWorld().rayTraceEntities(p.getEyeLocation(), dir, 8, 1.5,
                        en -> en instanceof LivingEntity && !en.equals(p) && !pl.factions.friendly(p, en));
                if (r != null && r.getHitEntity() instanceof LivingEntity t) {
                    Location behind = t.getLocation().subtract(t.getLocation().getDirection().setY(0).normalize().multiply(1.5));
                    behind.setDirection(t.getLocation().toVector().subtract(behind.toVector()));
                    U.particle(loc.add(0, 1, 0), Particle.SMOKE, 30, 0.4);
                    p.teleport(behind);
                    t.damage(6, p);
                    U.sound(behind, Sound.ENTITY_PLAYER_ATTACK_CRIT, 0.6f);
                }
            }
            default -> {}
        }
    }

    @EventHandler
    public void onShoot(EntityShootBowEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (of(e.getBow()) != Weapon.VOID_BOW) return;
        e.getProjectile().getPersistentDataContainer().set(kVoidArrow, PersistentDataType.BYTE, (byte) 1);
        e.getProjectile().setGlowing(true);
        U.sound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_SHOOT, 1.2f);
    }

    @EventHandler
    public void onHit(EntityDamageByEntityEvent e) {
        Entity d = e.getDamager();
        if (d instanceof Arrow a && a.getPersistentDataContainer().has(kVoidArrow, PersistentDataType.BYTE)
                && e.getEntity() instanceof LivingEntity le) {
            e.setDamage(e.getDamage() + 6);
            le.addPotionEffect(new PotionEffect(PotionEffectType.WITHER, 60, 1));
            U.particle(le.getLocation().add(0, 1, 0), Particle.PORTAL, 30, 0.4);
            return;
        }
        if (d instanceof Player p) {
            Weapon w = of(p.getInventory().getItemInMainHand());
            if (w != null && w.bonus > 0) {
                e.setDamage(e.getDamage() + w.bonus);
                U.particle(e.getEntity().getLocation().add(0, 1, 0), Particle.CRIT, 12, 0.3);
            }
        }
    }
}
