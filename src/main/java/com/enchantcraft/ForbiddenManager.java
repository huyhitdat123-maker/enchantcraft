package com.enchantcraft;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerAttemptPickupItemEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

public class ForbiddenManager implements Listener {

    private final EnchantCraftPlugin plugin;
    private final Map<UUID, Long> immobilizedUntil = new HashMap<>();
    private final Map<UUID, Map<String, Integer>> adaptCounts = new HashMap<>();
    private final Map<UUID, Long> berserkUntil = new HashMap<>();

    private static final List<String> FORBIDDEN_KEYS = List.of(
            "vu_dieu_nguyen_tu", "van_kiem_trieu_lai", "thich_nghi", "mat_kiem_soat"
    );

    public ForbiddenManager(EnchantCraftPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean isAlreadyClaimed(String enchantId) {
        return plugin.getConfig().getBoolean("forbidden." + enchantId.toLowerCase() + ".claimed", false);
    }

    public boolean canHoldForbidden(Player player, String enchantId) {
        if (player.isOp()) return true;
        String lower = enchantId.toLowerCase();

        String ownerUuid = plugin.getConfig().getString("forbidden." + lower + ".owner-uuid", "");
        if (!ownerUuid.isEmpty() && !ownerUuid.equals(player.getUniqueId().toString())) {
            return false;
        }

        for (String key : FORBIDDEN_KEYS) {
            if (key.equals(lower)) continue;
            String otherOwner = plugin.getConfig().getString("forbidden." + key + ".owner-uuid", "");
            if (otherOwner.equals(player.getUniqueId().toString())) {
                return false;
            }
        }
        return true;
    }

    public void claimForbidden(Player player, String enchantId) {
        String lower = enchantId.toLowerCase();
        plugin.getConfig().set("forbidden." + lower + ".claimed", true);
        plugin.getConfig().set("forbidden." + lower + ".owner-uuid", player.getUniqueId().toString());
        plugin.saveConfig();
        updateTabTitle(player);
    }

    public String getPlayerForbiddenTitle(Player player) {
        List<String> titles = new ArrayList<>();
        String uuidStr = player.getUniqueId().toString();

        for (String key : FORBIDDEN_KEYS) {
            String owner = plugin.getConfig().getString("forbidden." + key + ".owner-uuid", "");
            if (owner.equals(uuidStr)) {
                String rawTitle = plugin.getConfig().getString("forbidden." + key + ".title", "");
                if (!rawTitle.isEmpty()) {
                    titles.add(rawTitle);
                }
            }
        }
        return String.join(" ", titles);
    }

    public void updateTabTitle(Player player) {
        String title = getPlayerForbiddenTitle(player);
        if (title.isEmpty()) {
            player.playerListName(Component.text(player.getName()));
        } else {
            Component prefix = LegacyComponentSerializer.legacyAmpersand().deserialize(title + " ");
            player.playerListName(prefix.append(Component.text(player.getName(), NamedTextColor.WHITE)));
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        updateTabTitle(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerChat(AsyncChatEvent event) {
        String title = getPlayerForbiddenTitle(event.getPlayer());
        if (title.isEmpty()) return;

        Component prefix = LegacyComponentSerializer.legacyAmpersand().deserialize(title + " ");
        event.renderer((source, sourceDisplayName, message, viewer) ->
                prefix.append(sourceDisplayName)
                        .append(Component.text(": ", NamedTextColor.GRAY))
                        .append(message)
        );
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickupForbiddenBook(PlayerAttemptPickupItemEvent event) {
        ItemStack stack = event.getItem().getItemStack();
        String fKey = plugin.getEnchantManager().getForbiddenKeyOnItem(stack);
        if (fKey == null) return;

        Player player = event.getPlayer();
        if (!canHoldForbidden(player, fKey)) {
            event.setCancelled(true);
            player.sendActionBar(Component.text("✖ Bạn không thể nhặt tuyệt học Cấm Kỵ này!", NamedTextColor.RED));
        } else if (!isAlreadyClaimed(fKey)) {
            claimForbidden(player, fKey);
        }
    }

    @EventHandler
    public void onForbiddenOwnerDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        Player killer = victim.getKiller();
        String victimUuid = victim.getUniqueId().toString();

        for (String key : FORBIDDEN_KEYS) {
            String owner = plugin.getConfig().getString("forbidden." + key + ".owner-uuid", "");
            if (!owner.equals(victimUuid)) continue;

            if (killer != null && canHoldForbidden(killer, key)) {
                claimForbidden(killer, key);
                updateTabTitle(victim);
                Bukkit.broadcast(Component.text("☠ ", NamedTextColor.DARK_RED)
                        .append(Component.text(killer.getName(), NamedTextColor.RED, TextDecoration.BOLD))
                        .append(Component.text(" đã đoạt lấy tuyệt học Cấm Kỵ từ ", NamedTextColor.DARK_RED))
                        .append(Component.text(victim.getName(), NamedTextColor.YELLOW))
                        .append(Component.text("!", NamedTextColor.DARK_RED)));
            } else {
                plugin.getConfig().set("forbidden." + key + ".claimed", false);
                plugin.getConfig().set("forbidden." + key + ".owner-uuid", "");
                plugin.saveConfig();
                updateTabTitle(victim);
            }
        }
    }

    // =========================================================================
    // VẠN KIẾM TRIỀU LAI (100 KIẾM BAY LẦN LƯỢT, TỐC ĐỘ CAO, SÁT THƯƠNG LỚN)
    // =========================================================================

    public void triggerMyriadSwordsShulker(Player caster, LivingEntity initialTarget) {
        World world = caster.getWorld();
        Location eye = caster.getEyeLocation();
        NamespacedKey bulletKey = new NamespacedKey(plugin, "myriad_sword_bullet");
        List<ShulkerBullet> activeBullets = new ArrayList<>();

        caster.playSound(eye, Sound.ENTITY_ILLUSIONER_CAST_SPELL, 1.2f, 1.5f);
        caster.sendActionBar(Component.text("⚔ [Cấm Kỵ] VẠN KIẾM TRIỀU LAI (100 KIẾM)!", NamedTextColor.DARK_RED, TextDecoration.BOLD));

        final LivingEntity[] currentTarget = new LivingEntity[]{initialTarget};

        new BukkitRunnable() {
            int spawned = 0;

            @Override
            public void run() {
                if (!caster.isOnline() || spawned >= 100) {
                    cancel();
                    return;
                }

                if (currentTarget[0] == null || !currentTarget[0].isValid() || currentTarget[0].isDead()) {
                    currentTarget[0] = findNextTarget(caster, 28.0);
                }

                Vector forward = caster.getLocation().getDirection().setY(0);
                if (forward.lengthSquared() < 0.01) forward = new Vector(0, 0, 1);
                forward.normalize();
                Vector right = new Vector(-forward.getZ(), 0, forward.getX()).normalize();

                for (int i = 0; i < 2 && spawned < 100; i++) {
                    double angle = (spawned % 25) * (Math.PI / 24.0);
                    double side = Math.cos(angle) * 3.0;
                    double height = 1.5 + Math.sin(angle) * 2.4;

                    Location spawnLoc = caster.getLocation()
                            .add(right.clone().multiply(side))
                            .subtract(forward.clone().multiply(0.5))
                            .add(0, height, 0);

                    ShulkerBullet bullet = world.spawn(spawnLoc, ShulkerBullet.class);
                    bullet.setShooter(caster);
                    bullet.getPersistentDataContainer().set(bulletKey, PersistentDataType.BYTE, (byte) 1);

                    Vector launchDir;
                    if (currentTarget[0] != null && currentTarget[0].isValid() && !currentTarget[0].isDead()) {
                        bullet.setTarget(currentTarget[0]);
                        launchDir = currentTarget[0].getEyeLocation().toVector().subtract(spawnLoc.toVector()).normalize();
                    } else {
                        launchDir = caster.getEyeLocation().getDirection().normalize();
                    }

                    bullet.setVelocity(launchDir.multiply(1.3));
                    activeBullets.add(bullet);

                    world.spawnParticle(Particle.SWEEP_ATTACK, spawnLoc, 1, 0, 0, 0, 0);
                    spawned++;
                }

                if (spawned % 6 == 0) {
                    caster.playSound(caster.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 0.8f, 1.6f);
                }
            }
        }.runTaskTimer(plugin, 0L, 1L);

        new BukkitRunnable() {
            int life = 0;

            @Override
            public void run() {
                activeBullets.removeIf(b -> !b.isValid() || b.isDead());
                if (activeBullets.isEmpty() || life > 110) {
                    activeBullets.forEach(Entity::remove);
                    cancel();
                    return;
                }

                if (currentTarget[0] == null || !currentTarget[0].isValid() || currentTarget[0].isDead()) {
                    currentTarget[0] = findNextTarget(caster, 28.0);
                }

                LivingEntity target = currentTarget[0];
                for (ShulkerBullet b : activeBullets) {
                    if (target != null && target.isValid() && !target.isDead()) {
                        b.setTarget(target);
                        Location aim = target.getLocation().add(0, target.getHeight() * 0.5, 0);
                        Vector dir = aim.toVector().subtract(b.getLocation().toVector());
                        if (dir.lengthSquared() > 0.01) {
                            b.setVelocity(dir.normalize().multiply(1.3));
                        }
                    } else {
                        Vector vel = b.getVelocity();
                        if (vel.lengthSquared() > 0.01) {
                            b.setVelocity(vel.normalize().multiply(1.3));
                        }
                    }
                    b.getWorld().spawnParticle(Particle.END_ROD, b.getLocation(), 1, 0, 0, 0, 0);
                }
                life++;
            }
        }.runTaskTimer(plugin, 1L, 1L);
    }

    private LivingEntity findNextTarget(Player caster, double radius) {
        LivingEntity nearest = null;
        double minDist = radius * radius;
        for (Entity e : caster.getWorld().getNearbyEntities(caster.getLocation(), radius, radius, radius)) {
            if (e instanceof LivingEntity le && le != caster && !le.isDead()) {
                double d = le.getLocation().distanceSquared(caster.getLocation());
                if (d < minDist) {
                    minDist = d;
                    nearest = le;
                }
            }
        }
        return nearest;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onMyriadSwordHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof ShulkerBullet bullet)) return;
        NamespacedKey bulletKey = new NamespacedKey(plugin, "myriad_sword_bullet");
        if (!bullet.getPersistentDataContainer().has(bulletKey, PersistentDataType.BYTE)) return;

        if (bullet.getShooter() instanceof Player shooter && event.getEntity().equals(shooter)) {
            event.setCancelled(true);
            return;
        }

        event.setDamage(5.5);
        if (event.getEntity() instanceof LivingEntity le) {
            le.removePotionEffect(PotionEffectType.LEVITATION);
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (le.isValid()) {
                    le.setNoDamageTicks(0);
                    le.removePotionEffect(PotionEffectType.LEVITATION);
                }
            });
        }
    }

    // =========================================================================
    // THÍCH NGHI
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAdaptDefense(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        if (!plugin.getEnchantManager().hasArmorEnchant(victim, "thich_nghi")) return;

        String causeKey = event.getCause().name();
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            Entity damager = byEntity.getDamager();
            if (damager instanceof Projectile proj && proj.getShooter() instanceof Entity shooter) {
                causeKey = shooter.getType().name();
            } else {
                causeKey = damager.getType().name();
            }
        }

        Map<String, Integer> playerMap = adaptCounts.computeIfAbsent(victim.getUniqueId(), k -> new HashMap<>());
        int hits = playerMap.getOrDefault(causeKey, 0);

        if (hits > 0) {
            double reduction = Math.min(0.90, hits * 0.20);
            event.setDamage(event.getDamage() * (1.0 - reduction));
        }

        int nextHits = Math.min(5, hits + 1);
        playerMap.put(causeKey, nextHits);

        victim.getWorld().spawnParticle(Particle.WAX_ON, victim.getLocation().add(0, 2.2, 0), 10, 0.35, 0.15, 0.35, 0);
        victim.playSound(victim.getLocation(), Sound.BLOCK_ANVIL_PLACE, 0.6f, 1.5f + nextHits * 0.1f);
        int pct = (int) Math.round(Math.min(90.0, nextHits * 20.0));
        victim.sendActionBar(Component.text("☸ [Thích Nghi] Bánh xe xoay chuyển - Kháng " + causeKey + ": " + pct + "%", NamedTextColor.GOLD, TextDecoration.BOLD));
    }

    // =========================================================================
    // MẤT KIỂM SOÁT
    // =========================================================================

    public void triggerOutOfControl(Player caster) {
        UUID uuid = caster.getUniqueId();
        if (System.currentTimeMillis() < berserkUntil.getOrDefault(uuid, 0L)) return;

        int durationSec = 8;
        berserkUntil.put(uuid, System.currentTimeMillis() + durationSec * 1000L);

        caster.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, durationSec * 20, 3));
        caster.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, durationSec * 20, 2));
        caster.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, durationSec * 20, 2));
        caster.playSound(caster.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.0f, 0.8f);
        caster.sendActionBar(Component.text("☣ [Cấm Kỵ] MẤT KIỂM SOÁT! Bộc phát toàn bộ kỹ năng chủ động!", NamedTextColor.DARK_RED, TextDecoration.BOLD));

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!caster.isOnline() || caster.isDead() || ticks >= durationSec * 20) {
                    berserkUntil.remove(uuid);
                    cancel();
                    return;
                }

                Location center = caster.getLocation();
                World w = center.getWorld();
                w.spawnParticle(Particle.SOUL_FIRE_FLAME, center.clone().add(0, 1.0, 0), 15, 0.7, 0.8, 0.7, 0.04);
                w.spawnParticle(Particle.DRAGON_BREATH, center.clone().add(0, 0.5, 0), 10, 1.2, 0.3, 1.2, 0.02);

                if (ticks % 20 == 0) {
                    for (Entity e : w.getNearbyEntities(center, 10.0, 6.0, 10.0)) {
                        if (e instanceof LivingEntity le && le != caster) {
                            Vector push = le.getLocation().toVector().subtract(center.toVector());
                            if (push.lengthSquared() < 0.01) push = new Vector(1, 0, 0);
                            le.setVelocity(push.setY(0).normalize().multiply(1.4).setY(0.45));
                            plugin.getEnchantManager().forceTriggerAllActiveSkills(caster, le);
                        }
                    }
                }
                ticks += 5;
            }
        }.runTaskTimer(plugin, 0L, 5L);
    }

    public void applyImmobilize(LivingEntity target, int durationTicks) {
        immobilizedUntil.put(target.getUniqueId(), System.currentTimeMillis() + durationTicks * 50L);
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, durationTicks, 250, true, false));
        target.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, durationTicks, 250, true, false));
        target.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, durationTicks, 250, true, false));
        target.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, target.getLocation().add(0, 1, 0), 25, 0.4, 0.8, 0.4, 0.05);
    }

    @EventHandler(ignoreCancelled = true)
    public void onImmobilizedMove(PlayerMoveEvent event) {
        Long until = immobilizedUntil.get(event.getPlayer().getUniqueId());
        if (until != null && System.currentTimeMillis() < until) {
            if (event.getFrom().getX() != event.getTo().getX()
                    || event.getFrom().getY() != event.getTo().getY()
                    || event.getFrom().getZ() != event.getTo().getZ()) {
                event.setTo(event.getFrom());
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onImmobilizedAttack(EntityDamageByEntityEvent event) {
        Long until = immobilizedUntil.get(event.getDamager().getUniqueId());
        if (until != null && System.currentTimeMillis() < until) {
            event.setCancelled(true);
        }
    }
}
