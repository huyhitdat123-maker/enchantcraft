package com.enchantcraft;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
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
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public class ForbiddenManager implements Listener {

    private final EnchantCraftPlugin plugin;

    // Lưu trạng thái Bất Động (cấm di chuyển/tấn công)
    private final Map<UUID, Long> immobilizedUntil = new HashMap<>();
    // Lưu lịch sử sát thương cho kỹ năng Thích Nghi: PlayerUUID -> (DamageTypeKey -> Số lần chịu đòn)
    private final Map<UUID, Map<String, Integer>> adaptCounts = new HashMap<>();
    // Lưu thời gian kích hoạt Mất Kiểm Soát (để cấm người khác lại gần/đánh)
    private final Map<UUID, Long> berserkUntil = new HashMap<>();

    private static final List<String> FORBIDDEN_KEYS = List.of(
            "vu_dieu_nguyen_tu", "van_kiem_trieu_lai", "thich_nghi", "mat_kiem_soat"
    );

    public ForbiddenManager(EnchantCraftPlugin plugin) {
        this.plugin = plugin;
    }

    // =========================================================================
    // KIỂM TRA ĐỘC BẢN & GIỚI HẠN 1 SÁCH CẤM KỴ / NGƯỜI (TRỪ OP)
    // =========================================================================

    public boolean isAlreadyClaimed(String enchantId) {
        return plugin.getConfig().getBoolean("forbidden." + enchantId.toLowerCase() + ".claimed", false);
    }

    public boolean canHoldForbidden(Player player, String enchantId) {
        if (player.isOp()) return true;
        String lower = enchantId.toLowerCase();

        // Nếu cuốn này đã có người khác sở hữu
        String ownerUuid = plugin.getConfig().getString("forbidden." + lower + ".owner-uuid", "");
        if (!ownerUuid.isEmpty() && !ownerUuid.equals(player.getUniqueId().toString())) {
            return false;
        }

        // Kiểm tra xem người chơi đã sở hữu cuốn Cấm Kỵ nào khác chưa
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

    // Chuyển quyền sở hữu Cấm Kỵ khi chủ nhân bị hạ gục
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
    // KỸ NĂNG 1: VẠN KIẾM TRIỀU LAI (MƯA ĐẠN SHULKER TRUY ĐUỔI)
    // =========================================================================

    public void triggerMyriadSwordsShulker(Player caster, LivingEntity target) {
        World world = caster.getWorld();
        Location eye = caster.getEyeLocation();
        caster.playSound(eye, Sound.ENTITY_ILLUSIONER_CAST_SPELL, 1.2f, 1.4f);
        caster.sendActionBar(Component.text("⚔ [Cấm Kỵ] VẠN KIẾM TRIỀU LAI!", NamedTextColor.DARK_RED, TextDecoration.BOLD));

        new BukkitRunnable() {
            int wave = 0;

            @Override
            public void run() {
                if (!caster.isOnline() || !target.isValid() || target.isDead() || wave >= 6) {
                    cancel();
                    return;
                }

                for (int i = 0; i < 4; i++) {
                    double angle = ThreadLocalRandom.current().nextDouble(0, Math.PI * 2);
                    double radius = ThreadLocalRandom.current().nextDouble(1.2, 2.8);
                    Location spawnLoc = caster.getLocation().add(
                            Math.cos(angle) * radius,
                            ThreadLocalRandom.current().nextDouble(1.8, 3.2),
                            Math.sin(angle) * radius
                    );

                    ShulkerBullet bullet = world.spawn(spawnLoc, ShulkerBullet.class);
                    bullet.setShooter(caster);
                    bullet.setTarget(target);
                    world.spawnParticle(Particle.END_ROD, spawnLoc, 4, 0.1, 0.1, 0.1, 0.02);
                }
                caster.playSound(caster.getLocation(), Sound.ENTITY_SHULKER_SHOOT, 0.9f, 1.3f);
                wave++;
            }
        }.runTaskTimer(plugin, 0L, 4L);
    }

    // =========================================================================
    // KỸ NĂNG 2: THÍCH NGHI (QUAY BÁNH XE KHÁNG SÁT THƯƠNG TĂNG DẦN)
    // =========================================================================

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onAdaptDefense(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        if (!plugin.getEnchantManager().hasArmorEnchant(victim, "thich_nghi")) return;

        String causeKey = event.getCause().name();
        if (event instanceof EntityDamageByEntityEvent byEntity) {
            causeKey = byEntity.getDamager().getType().name();
        }

        Map<String, Integer> playerMap = adaptCounts.computeIfAbsent(victim.getUniqueId(), k -> new HashMap<>());
        int hits = playerMap.getOrDefault(causeKey, 0);

        if (hits > 0) {
            // Mỗi lần chịu đòn cùng loại giảm thêm 18% sát thương, tối đa 90%
            double reduction = Math.min(0.90, hits * 0.18);
            event.setDamage(event.getDamage() * (1.0 - reduction));
        }

        int nextHits = Math.min(5, hits + 1);
        playerMap.put(causeKey, nextHits);

        victim.getWorld().spawnParticle(Particle.WAX_ON, victim.getLocation().add(0, 2.2, 0), 8, 0.3, 0.1, 0.3, 0);
        victim.playSound(victim.getLocation(), Sound.BLOCK_ANVIL_PLACE, 0.5f, 1.6f + nextHits * 0.1f);
        int pct = (int) Math.round(Math.min(90.0, nextHits * 18.0));
        victim.sendActionBar(Component.text("☸ [Thích Nghi] Bánh xe xoay chuyển - Kháng " + causeKey + ": " + pct + "%", NamedTextColor.GOLD));
    }

    // =========================================================================
    // KỸ NĂNG 3: MẤT KIỂM SOÁT (HÓA ĐIÊN BẠO PHÁT TOÀN BỘ KỸ NĂNG CHỦ ĐỘNG)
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

                // Hất văng và kích hoạt toàn bộ kỹ năng chủ động lên kẻ địch xung quanh mỗi 1 giây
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

    // =========================================================================
    // KỸ NĂNG 4: VŨ ĐIỆU NGUYÊN TỬ (BẤT ĐỘNG & HỦY DIỆT HẠT NHÂN)
    // =========================================================================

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
