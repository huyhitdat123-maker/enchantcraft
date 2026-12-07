package com.enchantcraft;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;

public class ForbiddenManager implements Listener {

    private final EnchantCraftPlugin plugin;

    // Thích Nghi: tối đa 85% (17% x 5 đòn), tự reset về 0% sau 15 giây không nhận sát thương
    private final Map<UUID, Map<String, Integer>> adaptCounts = new HashMap<>();
    private final Map<UUID, Long> lastDamageTakenTime = new HashMap<>();
    private static final long ADAPT_RESET_IDLE_MS = 15_000L;

    // Mất Kiểm Soát: hóa điên 8s trong bán kính 30 block
    private final Map<UUID, Long> berserkUntil = new HashMap<>();
    private final NamespacedKey berserkHealthKey;

    private static final List<String> FORBIDDEN_KEYS = List.of(
            "vu_dieu_nguyen_tu", "van_kiem_trieu_lai", "thich_nghi", "mat_kiem_soat"
    );

    public ForbiddenManager(EnchantCraftPlugin plugin) {
        this.plugin = plugin;
        this.berserkHealthKey = new NamespacedKey(plugin, "berserk_max_health");
    }

    public boolean isAlreadyClaimed(String enchantId) {
        return plugin.getConfig().getBoolean("forbidden." + enchantId.toLowerCase() + ".claimed", false);
    }

    public boolean canHoldForbidden(Player player, String enchantId) {
        String lower = enchantId.toLowerCase();

        String ownerUuid = plugin.getConfig().getString("forbidden." + lower + ".owner-uuid", "");
        if (!ownerUuid.isEmpty() && !ownerUuid.equals(player.getUniqueId().toString())) {
            return player.isOp();
        }

        if (player.isOp()) return true;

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
        String existingOwner = plugin.getConfig().getString("forbidden." + lower + ".owner-uuid", "");
        // Tránh OP vô tình ghi đè quyền sở hữu của người chơi đang giữ tuyệt học
        if (player.isOp() && !existingOwner.isEmpty() && !existingOwner.equals(player.getUniqueId().toString())) {
            return;
        }
        plugin.getConfig().set("forbidden." + lower + ".claimed", true);
        plugin.getConfig().set("forbidden." + lower + ".owner-uuid", player.getUniqueId().toString());
        plugin.saveConfig();
        updateTabTitle(player);
    }

    public void releaseForbidden(Player player, String enchantId) {
        if (enchantId == null) return;
        String lower = enchantId.toLowerCase();
        if (!FORBIDDEN_KEYS.contains(lower)) return;

        plugin.getConfig().set("forbidden." + lower + ".claimed", false);
        plugin.getConfig().set("forbidden." + lower + ".owner-uuid", "");
        plugin.saveConfig();
        if (player != null && player.isOnline()) {
            updateTabTitle(player);
        }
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

    public boolean isBerserk(UUID uuid) {
        return System.currentTimeMillis() < berserkUntil.getOrDefault(uuid, 0L);
    }

    public void tickForbiddenStates() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<UUID, Long>> it = lastDamageTakenTime.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> entry = it.next();
            if (now - entry.getValue() >= ADAPT_RESET_IDLE_MS) {
                UUID uid = entry.getKey();
                it.remove();
                Map<String, Integer> removed = adaptCounts.remove(uid);
                if (removed != null && !removed.isEmpty()) {
                    Player p = Bukkit.getPlayer(uid);
                    if (p != null && p.isOnline()) {
                        p.sendActionBar(Component.text("☸ [Thích Nghi] Thoát giao tranh — Bánh xe đã đặt lại về 0%", NamedTextColor.GRAY));
                    }
                }
            }
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        updateTabTitle(event.getPlayer());
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uid = event.getPlayer().getUniqueId();
        berserkUntil.remove(uid);
        AttributeInstance attr = event.getPlayer().getAttribute(Attribute.MAX_HEALTH);
        if (attr != null) {
            attr.removeModifier(berserkHealthKey);
        }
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

        adaptCounts.remove(victim.getUniqueId());
        lastDamageTakenTime.remove(victim.getUniqueId());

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
                releaseForbidden(victim, key);
            }
        }
    }

    // =========================================================================
    // THÍCH NGHI: GIẢM TỐI ĐA 85% (17% x 5), RESET VỀ 0% NẾU NGỪNG NHẬN SÁT THƯƠNG
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAdaptDefense(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        if (!plugin.getEnchantManager().hasArmorEnchant(victim, "thich_nghi")) return;
        if (!canHoldForbidden(victim, "thich_nghi")) return;

        long now = System.currentTimeMillis();
        UUID uid = victim.getUniqueId();
        long prevTime = lastDamageTakenTime.getOrDefault(uid, 0L);
        if (prevTime > 0L && now - prevTime >= ADAPT_RESET_IDLE_MS) {
            adaptCounts.remove(uid);
        }
        lastDamageTakenTime.put(uid, now);

        String causeKey = event.getCause().name();
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            Entity damager = byEntity.getDamager();
            if (damager instanceof Projectile proj && proj.getShooter() instanceof Entity shooter) {
                causeKey = shooter.getType().name();
            } else {
                causeKey = damager.getType().name();
            }
        }

        Map<String, Integer> playerMap = adaptCounts.computeIfAbsent(uid, k -> new HashMap<>());
        int hits = playerMap.getOrDefault(causeKey, 0);

        if (hits > 0) {
            double reduction = Math.min(0.85, hits * 0.17);
            event.setDamage(event.getDamage() * (1.0 - reduction));
        }

        int nextHits = Math.min(5, hits + 1);
        playerMap.put(causeKey, nextHits);

        victim.getWorld().spawnParticle(Particle.WAX_ON, victim.getLocation().add(0, 2.2, 0), 10, 0.35, 0.15, 0.35, 0);
        victim.playSound(victim.getLocation(), Sound.BLOCK_ANVIL_PLACE, 0.6f, 1.5f + nextHits * 0.1f);
        int pct = (int) Math.round(Math.min(85.0, nextHits * 17.0));
        victim.sendActionBar(Component.text("☸ [Thích Nghi] Bánh xe xoay chuyển - Kháng " + causeKey + ": " + pct + "%", NamedTextColor.GOLD, TextDecoration.BOLD));
    }

    // =========================================================================
    // MẤT KIỂM SOÁT: MẤT QUYỀN ĐIỀU KHIỂN, TỰ TRUY SÁT MỌI SINH VẬT TRONG 30 BLOCK
    // =========================================================================

    public void triggerOutOfControl(Player caster) {
        UUID uuid = caster.getUniqueId();
        if (!canHoldForbidden(caster, "mat_kiem_soat")) return;
        if (isBerserk(uuid)) return;

        int durationSec = 8;
        berserkUntil.put(uuid, System.currentTimeMillis() + durationSec * 1000L);

        // Buff sát thương, kháng cự, tốc độ và buff máu tối đa (+10 tim = 20 HP)
        caster.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, durationSec * 20, 3));
        caster.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, durationSec * 20, 2));
        caster.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, durationSec * 20, 1));
        caster.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, durationSec * 20, 2));

        AttributeInstance maxHpAttr = caster.getAttribute(Attribute.MAX_HEALTH);
        if (maxHpAttr != null) {
            maxHpAttr.removeModifier(berserkHealthKey);
            maxHpAttr.addModifier(new AttributeModifier(berserkHealthKey, 20.0, AttributeModifier.Operation.ADD_NUMBER));
            caster.setHealth(Math.min(maxHpAttr.getValue(), caster.getHealth() + 20.0));
        }

        caster.playSound(caster.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1.0f, 0.8f);
        caster.sendActionBar(Component.text("☣ [Cấm Kỵ] MẤT KIỂM SOÁT! Bộc phát bản năng cuồng sát 30 block!", NamedTextColor.DARK_RED, TextDecoration.BOLD));

        new BukkitRunnable() {
            int ticks = 0;

            @Override
            public void run() {
                if (!caster.isOnline() || caster.isDead() || ticks >= durationSec * 20) {
                    berserkUntil.remove(uuid);
                    if (caster.isOnline()) {
                        AttributeInstance attr = caster.getAttribute(Attribute.MAX_HEALTH);
                        if (attr != null) {
                            attr.removeModifier(berserkHealthKey);
                            if (caster.getHealth() > attr.getValue()) {
                                caster.setHealth(attr.getValue());
                            }
                        }
                        caster.sendActionBar(Component.text("☣ [Mất Kiểm Soát] Đã lấy lại ý thức!", NamedTextColor.GRAY));
                    }
                    cancel();
                    return;
                }

                Location center = caster.getLocation();
                World w = center.getWorld();
                w.spawnParticle(Particle.SOUL_FIRE_FLAME, center.clone().add(0, 1.0, 0), 12, 0.6, 0.7, 0.6, 0.04);
                w.spawnParticle(Particle.DRAGON_BREATH, center.clone().add(0, 0.5, 0), 8, 1.0, 0.3, 1.0, 0.02);

                // Tìm sinh vật gần nhất trong bán kính 30 block (từ động vật hiền, quái tới người chơi)
                LivingEntity nearestTarget = null;
                double minDistSq = 30.0 * 30.0;
                for (Entity e : w.getNearbyEntities(center, 30.0, 16.0, 30.0)) {
                    if (e instanceof LivingEntity le && le != caster && !(le instanceof ArmorStand) && !le.isDead()) {
                        if (le instanceof Player p && (p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR)) {
                            continue;
                        }
                        double dSq = le.getLocation().distanceSquared(center);
                        if (dSq < minDistSq) {
                            minDistSq = dSq;
                            nearestTarget = le;
                        }
                    }
                }

                if (nearestTarget != null) {
                    Location targetMid = nearestTarget.getLocation().add(0, nearestTarget.getHeight() * 0.5, 0);
                    Vector toTarget = targetMid.toVector().subtract(caster.getEyeLocation().toVector());
                    double dist = toTarget.length();

                    if (dist > 0.1) {
                        Vector dir = toTarget.clone().normalize();
                        // Khóa góc nhìn của nhân vật vào mục tiêu
                        Location lockedLook = caster.getLocation();
                        lockedLook.setDirection(dir);
                        caster.teleport(lockedLook);

                        // Tự động lao tới mục tiêu
                        if (dist > 2.4) {
                            double yVel = (nearestTarget.getLocation().getY() - caster.getLocation().getY() > 0.6 && caster.isOnGround())
                                    ? 0.48 : Math.max(-0.4, caster.getVelocity().getY());
                            caster.setVelocity(dir.setY(0).normalize().multiply(0.95).setY(yVel));
                        }
                    }

                    // Tự động vung vũ khí tấn công liên tục khi áp sát
                    if (dist <= 3.8 && ticks % 6 == 0) {
                        caster.swingMainHand();
                        nearestTarget.setNoDamageTicks(0);
                        caster.attack(nearestTarget);
                        w.spawnParticle(Particle.SWEEP_ATTACK, targetMid, 1, 0, 0, 0, 0);
                    }

                    // Mỗi giây bộc phát kỹ năng chủ động lên mục tiêu đang truy sát
                    if (ticks % 20 == 0) {
                        plugin.getEnchantManager().forceTriggerAllActiveSkills(caster, nearestTarget);
                    }
                }

                ticks += 2;
            }
        }.runTaskTimer(plugin, 0L, 2L);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBerserkItemSwitch(PlayerItemHeldEvent event) {
        if (isBerserk(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBerserkDrop(PlayerDropItemEvent event) {
        if (isBerserk(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBerserkOpenInv(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player p && isBerserk(p.getUniqueId())) {
            event.setCancelled(true);
        }
    }
}
