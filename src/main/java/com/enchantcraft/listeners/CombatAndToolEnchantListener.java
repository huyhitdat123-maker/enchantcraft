package com.enchantcraft.listeners;

import com.enchantcraft.managers.ForbiddenManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.io.File;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class CombatAndToolEnchantListener implements Listener {

    private final JavaPlugin plugin;
    private final ForbiddenManager forbiddenManager;
    private final NamespacedKey customEnchantsKey;
    private final NamespacedKey satThuArrowKey;

    private FileConfiguration enchantsConfig;

    // Cooldowns (UUID -> timestamp millis)
    private final Map<UUID, Long> bocPhaCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> sauNongCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> hutMauDashCooldown = new ConcurrentHashMap<>();
    private final Map<UUID, Long> hienTeCooldown = new ConcurrentHashMap<>();

    // Trạng thái Bộc Phá (Mace) & chống đệ quy sát thương
    private final Set<UUID> bocPhaAirborne = ConcurrentHashMap.newKeySet();
    private final Set<UUID> dangNoXungKich = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> bocPhaExpire = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> bocPhaChainCount = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> bocPhaTargetMap = new ConcurrentHashMap<>();

    // Trạng thái Sát Thủ (Cung tụ sát khí)
    private final Map<UUID, Long> satThuChargeStart = new ConcurrentHashMap<>();

    // Trạng thái Hiến Tế (Bất tử 36 giây)
    private final Map<UUID, Long> hienTeImmortalUntil = new ConcurrentHashMap<>();

    private static final Map<Material, Material> ORE_TO_BLOCK = Map.ofEntries(
            Map.entry(Material.COAL_ORE, Material.COAL_BLOCK),
            Map.entry(Material.DEEPSLATE_COAL_ORE, Material.COAL_BLOCK),
            Map.entry(Material.IRON_ORE, Material.IRON_BLOCK),
            Map.entry(Material.DEEPSLATE_IRON_ORE, Material.IRON_BLOCK),
            Map.entry(Material.COPPER_ORE, Material.COPPER_BLOCK),
            Map.entry(Material.DEEPSLATE_COPPER_ORE, Material.COPPER_BLOCK),
            Map.entry(Material.GOLD_ORE, Material.GOLD_BLOCK),
            Map.entry(Material.DEEPSLATE_GOLD_ORE, Material.GOLD_BLOCK),
            Map.entry(Material.NETHER_GOLD_ORE, Material.GOLD_BLOCK),
            Map.entry(Material.REDSTONE_ORE, Material.REDSTONE_BLOCK),
            Map.entry(Material.DEEPSLATE_REDSTONE_ORE, Material.REDSTONE_BLOCK),
            Map.entry(Material.LAPIS_ORE, Material.LAPIS_BLOCK),
            Map.entry(Material.DEEPSLATE_LAPIS_ORE, Material.LAPIS_BLOCK),
            Map.entry(Material.DIAMOND_ORE, Material.DIAMOND_BLOCK),
            Map.entry(Material.DEEPSLATE_DIAMOND_ORE, Material.DIAMOND_BLOCK),
            Map.entry(Material.EMERALD_ORE, Material.EMERALD_BLOCK),
            Map.entry(Material.DEEPSLATE_EMERALD_ORE, Material.EMERALD_BLOCK),
            Map.entry(Material.NETHER_QUARTZ_ORE, Material.QUARTZ_BLOCK),
            Map.entry(Material.ANCIENT_DEBRIS, Material.NETHERITE_BLOCK)
    );

    public CombatAndToolEnchantListener(JavaPlugin plugin, ForbiddenManager forbiddenManager) {
        this.plugin = plugin;
        this.forbiddenManager = forbiddenManager;
        this.customEnchantsKey = new NamespacedKey(plugin, "custom_enchants");
        this.satThuArrowKey = new NamespacedKey(plugin, "sat_thu_true_damage");
        reloadEnchantsConfig();
        startTasks();
    }

    public void reloadEnchantsConfig() {
        File file = new File(plugin.getDataFolder(), "enchants.yml");
        if (file.exists()) {
            this.enchantsConfig = YamlConfiguration.loadConfiguration(file);
        }
    }

    private void startTasks() {
        // Task mỗi 2 ticks (0.1s): thanh tụ lực Sát Thủ & kiểm tra chạm mục tiêu Bộc Phá
        new BukkitRunnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();

                // 1. Thanh tụ lực Sát Thủ khi giữ chuột phải kéo cung
                for (Player p : Bukkit.getOnlinePlayers()) {
                    UUID uuid = p.getUniqueId();
                    if (satThuChargeStart.containsKey(uuid)) {
                        ItemStack main = p.getInventory().getItemInMainHand();
                        int level = getValidLevel(p, main, "sat_thu");
                        if (level > 0 && p.isHandRaised() && main.getType() == Material.BOW) {
                            long heldMs = now - satThuChargeStart.get(uuid);
                            double ratio = Math.min(1.0, heldMs / 3500.0);
                            double trueDmg = Math.round(ratio * 2048.0);
                            int bars = (int) Math.round(ratio * 20);
                            String barStr = "█".repeat(bars) + "░".repeat(20 - bars);
                            p.sendActionBar(Component.text("☠ Sát Thủ [" + barStr + "] Sát thương chuẩn: " + (int) trueDmg + "/2048", NamedTextColor.DARK_RED));
                        } else if (!p.isHandRaised()) {
                            satThuChargeStart.remove(uuid);
                        }
                    }

                    // 2. Theo dõi lao xuống của Bộc Phá (Mace)
                    if (bocPhaAirborne.contains(uuid)) {
                        Long expire = bocPhaExpire.get(uuid);
                        if (expire != null && now > expire) {
                            clearBocPhaState(uuid);
                            continue;
                        }
                        ItemStack hand = p.getInventory().getItemInMainHand();
                        int level = getValidLevel(p, hand, "boc_pha");
                        if (level <= 0 || hand.getType() != Material.MACE) {
                            clearBocPhaState(uuid);
                            continue;
                        }

                        UUID targetId = bocPhaTargetMap.get(uuid);
                        LivingEntity locked = null;
                        if (targetId != null) {
                            Entity ent = Bukkit.getEntity(targetId);
                            if (ent instanceof LivingEntity le && le.isValid() && !le.isDead()) {
                                locked = le;
                            }
                        }

                        // Nếu đang rơi xuống và chạm gần mục tiêu khóa hoặc chạm đất
                        if (p.getVelocity().getY() < 0.05) {
                            if (locked != null && p.getLocation().distanceSquared(locked.getLocation()) <= 10.5) {
                                triggerBocPhaImpact(p, locked, level);
                            } else if (((Entity) p).isOnGround() && p.getFallDistance() > 2.5f) {
                                triggerBocPhaImpact(p, locked, level);
                            }
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 2L, 2L);

        // Task mỗi 20 ticks (1 giây): Chúc Phúc, Bạch Hổ tốc chạy, đếm ngược Hiến Tế
        new BukkitRunnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    UUID uuid = p.getUniqueId();

                    // Chúc Phúc (hồi máu thụ động khi mặc giáp)
                    int chucPhucLv = getHighestArmorLevel(p, "chuc_phuc");
                    if (chucPhucLv > 0 && !p.isDead() && p.getHealth() > 0) {
                        healPlayer(p, 0.4 * chucPhucLv);
                    }

                    // Bạch Hổ (tăng tốc chạy khi cầm vũ khí)
                    int bachHoLv = getValidLevel(p, p.getInventory().getItemInMainHand(), "bach_ho");
                    if (bachHoLv > 0) {
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 35, Math.min(1, bachHoLv - 1), true, false));
                    }

                    // Hiến Tế: đếm ngược 36 giây bất tử
                    Long immortalEnd = hienTeImmortalUntil.get(uuid);
                    if (immortalEnd != null) {
                        long leftMs = immortalEnd - now;
                        if (leftMs <= 0) {
                            hienTeImmortalUntil.remove(uuid);
                            if (p.isOnline() && !p.isDead()) {
                                p.sendMessage(Component.text("☠ Hết 36 giây Hiến Tế mà chưa hạ gục kẻ địch — linh hồn tan biến!", NamedTextColor.DARK_RED, TextDecoration.BOLD));
                                p.setHealth(0.0);
                            }
                        } else {
                            int sec = (int) Math.ceil(leftMs / 1000.0);
                            p.sendActionBar(Component.text("🩸 HIẾN TẾ BẤT TỬ: Còn " + sec + "s — Hạ gục 1 mục tiêu để hồi sinh!", NamedTextColor.RED, TextDecoration.BOLD));
                        }
                    }
                }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    // =========================================================================
    // 1. SỰ KIỆN CHUỘT PHẢI: BỘC PHÁ (MACE), SÁT THỦ (BOW), SÁU NÒNG, HÚT MÁU DASH
    // =========================================================================
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = false)
    public void onPlayerInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) return;

        Player player = event.getPlayer();
        ItemStack item = player.getInventory().getItemInMainHand();
        if (item.getType().isAir()) return;

        // A. BỘC PHÁ (MACE) - Nhảy cao 10 block, khóa Player trong 25 block, lao xuống đập
        if (item.getType() == Material.MACE) {
            int bocPhaLv = getValidLevel(player, item, "boc_pha");
            if (bocPhaLv > 0) {
                event.setCancelled(true);
                UUID uuid = player.getUniqueId();
                if (bocPhaAirborne.contains(uuid)) return;

                long now = System.currentTimeMillis();
                long cdEnd = bocPhaCooldown.getOrDefault(uuid, 0L);
                if (now < cdEnd) {
                    double left = (cdEnd - now) / 1000.0;
                    player.sendActionBar(Component.text(String.format("⏳ Bộc Phá hồi chiêu: %.1fs", left), NamedTextColor.RED));
                    return;
                }

                bocPhaCooldown.put(uuid, now + 10_000L);
                bocPhaChainCount.put(uuid, 1);
                launchBocPhaJump(player, bocPhaLv);
                return;
            }
        }

        // B. SÁT THỦ (CUNG) - Bắt đầu tụ sát khí khi kéo cung
        if (item.getType() == Material.BOW) {
            int satThuLv = getValidLevel(player, item, "sat_thu");
            if (satThuLv > 0) {
                satThuChargeStart.put(player.getUniqueId(), System.currentTimeMillis());
            }
        }

        // C. SÁU NÒNG (CUNG / NỎ) - Xả liên thanh 80 mũi tên (hồi chiêu 22s)
        if (item.getType() == Material.BOW || item.getType() == Material.CROSSBOW) {
            int sauNongLv = getValidLevel(player, item, "sau_nong");
            if (sauNongLv > 0) {
                UUID uuid = player.getUniqueId();
                long now = System.currentTimeMillis();
                long cdEnd = sauNongCooldown.getOrDefault(uuid, 0L);
                if (now >= cdEnd) {
                    event.setCancelled(true);
                    sauNongCooldown.put(uuid, now + 22_000L);
                    triggerSauNongBarrage(player, sauNongLv);
                    return;
                }
            }
        }

        // D. HÚT MÁU CHỦ ĐỘNG (KIẾM / RÌU) - Lao tới mục tiêu phía trước & hút máu
        if (isMeleeWeapon(item.getType())) {
            int hutMauLv = getValidLevel(player, item, "hut_mau");
            if (hutMauLv > 0) {
                UUID uuid = player.getUniqueId();
                long now = System.currentTimeMillis();
                long cdEnd = hutMauDashCooldown.getOrDefault(uuid, 0L);
                if (now >= cdEnd) {
                    hutMauDashCooldown.put(uuid, now + 10_000L);
                    triggerHutMauDash(player, hutMauLv);
                }
            }
        }
    }

    private void launchBocPhaJump(Player player, int level) {
        UUID uuid = player.getUniqueId();
        bocPhaAirborne.add(uuid);
        bocPhaExpire.put(uuid, System.currentTimeMillis() + 5_000L);

        // Bật nhảy cao ~10-11 block
        Vector jump = player.getLocation().getDirection().setY(0);
        if (jump.lengthSquared() > 0.001) {
            jump.normalize().multiply(0.35);
        }
        jump.setY(1.38);
        player.setVelocity(jump);
        player.setFallDistance(0f);

        World world = player.getWorld();
        world.playSound(player.getLocation(), Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1.2f, 0.85f);
        world.spawnParticle(Particle.CLOUD, player.getLocation(), 25, 0.5, 0.2, 0.5, 0.12);

        // Sau 7 ticks (lên gần đỉnh) -> khóa mục tiêu ưu tiên Player trong 25 block và lao xuống
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || !bocPhaAirborne.contains(uuid)) {
                    clearBocPhaState(uuid);
                    return;
                }

                LivingEntity target = findBestBocPhaTarget(player, 25.0);
                if (target != null) {
                    bocPhaTargetMap.put(uuid, target.getUniqueId());
                    Location targetLoc = target.getLocation().add(0, 0.8, 0);
                    Vector dive = targetLoc.toVector().subtract(player.getLocation().toVector());
                    if (dive.lengthSquared() > 0.01) {
                        dive.normalize().multiply(2.45);
                    }
                    if (dive.getY() > -0.8) {
                        dive.setY(-1.45);
                    }
                    player.setVelocity(dive);
                    player.setFallDistance(12.0f);
                } else {
                    // Không có mục tiêu: lao thẳng xuống theo hướng nhìn
                    Vector dive = player.getLocation().getDirection().normalize().multiply(2.1);
                    dive.setY(-1.65);
                    player.setVelocity(dive);
                    player.setFallDistance(12.0f);
                }
                world.playSound(player.getLocation(), Sound.ENTITY_ENDER_DRAGON_FLAP, 1.0f, 1.3f);
            }
        }.runTaskLater(plugin, 7L);
    }

    private LivingEntity findBestBocPhaTarget(Player caster, double radius) {
        Player bestPlayer = null;
        double bestPlayerDist = Double.MAX_VALUE;
        LivingEntity bestMob = null;
        double bestMobDist = Double.MAX_VALUE;

        Location origin = caster.getLocation();
        for (Entity entity : caster.getNearbyEntities(radius, radius, radius)) {
            if (!(entity instanceof LivingEntity living)) continue;
            if (entity.equals(caster) || !living.isValid() || living.isDead()) continue;
            if (living instanceof ArmorStand) continue;
            if (living instanceof Tameable tameable && tameable.isTamed() && caster.getUniqueId().equals(tameable.getOwnerUniqueId())) {
                continue;
            }

            double dist = origin.distanceSquared(living.getLocation());
            if (living instanceof Player targetPlayer) {
                if (targetPlayer.getGameMode() == GameMode.CREATIVE || targetPlayer.getGameMode() == GameMode.SPECTATOR) {
                    continue;
                }
                if (dist < bestPlayerDist) {
                    bestPlayerDist = dist;
                    bestPlayer = targetPlayer;
                }
            } else if (dist < bestMobDist) {
                bestMobDist = dist;
                bestMob = living;
            }
        }
        return bestPlayer != null ? bestPlayer : bestMob;
    }

    private void triggerBocPhaImpact(Player caster, LivingEntity primaryTarget, int level) {
        UUID uuid = caster.getUniqueId();
        // Mở khóa trạng thái bay & reset fallDistance ngay lập tức để chống đệ quy
        bocPhaAirborne.remove(uuid);
        bocPhaExpire.remove(uuid);
        bocPhaTargetMap.remove(uuid);
        caster.setFallDistance(0f);

        if (!dangNoXungKich.add(uuid)) return;

        Location impactLoc = (primaryTarget != null && primaryTarget.isValid())
                ? primaryTarget.getLocation()
                : caster.getLocation();
        World world = impactLoc.getWorld();

        try {
            world.playSound(impactLoc, Sound.ITEM_MACE_SMASH_GROUND, 1.4f, 0.9f);
            world.spawnParticle(Particle.EXPLOSION, impactLoc.clone().add(0, 0.5, 0), 2, 0.3, 0.2, 0.3, 0);
            world.spawnParticle(Particle.CLOUD, impactLoc.clone().add(0, 0.2, 0), 40, 2.2, 0.3, 2.2, 0.15);

            double directBonus = 12.0 + level * 6.0;
            double shockwaveDmg = 7.0 + level * 3.5;

            if (primaryTarget != null && primaryTarget.isValid() && !primaryTarget.isDead()) {
                primaryTarget.damage(directBonus, caster);
                primaryTarget.setVelocity(new Vector(0, 0.65, 0));
            }

            // Sóng xung kích diện rộng 4.5 block
            for (Entity nearby : world.getNearbyEntities(impactLoc, 4.5, 3.0, 4.5)) {
                if (!(nearby instanceof LivingEntity target)) continue;
                if (nearby.equals(caster) || (primaryTarget != null && nearby.equals(primaryTarget))) continue;
                if (target instanceof ArmorStand) continue;
                target.damage(shockwaveDmg, caster);
                Vector push = target.getLocation().toVector().subtract(impactLoc.toVector());
                if (push.lengthSquared() > 0.001) {
                    push.normalize().multiply(0.9).setY(0.45);
                    target.setVelocity(push);
                }
            }
        } finally {
            dangNoXungKich.remove(uuid);
        }

        // Kiểm tra liên hoàn: 40% / 50% / 60% reset hồi chiêu & nhảy đập tiếp nếu mục tiêu còn sống
        int chains = bocPhaChainCount.getOrDefault(uuid, 1);
        double resetChance = 0.30 + (level * 0.10); // Lv1: 40%, Lv2: 50%, Lv3: 60%
        if (primaryTarget != null && primaryTarget.isValid() && !primaryTarget.isDead() && primaryTarget.getHealth() > 0
                && chains < 5 && ThreadLocalRandom.current().nextDouble() < resetChance) {
            bocPhaCooldown.remove(uuid);
            bocPhaChainCount.put(uuid, chains + 1);
            caster.sendActionBar(Component.text("⚡ BỘC PHÁ LIÊN HOÀN x" + (chains + 1) + "!", NamedTextColor.GOLD, TextDecoration.BOLD));
            new BukkitRunnable() {
                @Override
                public void run() {
                    if (caster.isOnline() && !caster.isDead()
                            && caster.getInventory().getItemInMainHand().getType() == Material.MACE) {
                        launchBocPhaJump(caster, level);
                    } else {
                        bocPhaChainCount.remove(uuid);
                    }
                }
            }.runTaskLater(plugin, 6L);
        } else {
            bocPhaChainCount.remove(uuid);
        }
    }

    private void clearBocPhaState(UUID uuid) {
        bocPhaAirborne.remove(uuid);
        bocPhaExpire.remove(uuid);
        bocPhaTargetMap.remove(uuid);
        bocPhaChainCount.remove(uuid);
    }

    private void triggerSauNongBarrage(Player player, int level) {
        player.sendActionBar(Component.text("🔥 SÁU NÒNG: Khai hỏa 80 mũi tên liên thanh!", NamedTextColor.GOLD, TextDecoration.BOLD));
        new BukkitRunnable() {
            int fired = 0;

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || fired >= 80) {
                    cancel();
                    return;
                }
                for (int i = 0; i < 2 && fired < 80; i++) {
                    Vector dir = player.getLocation().getDirection().normalize();
                    dir.add(new Vector(
                            (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.08,
                            (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.08,
                            (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.08
                    ));
                    Arrow arrow = player.launchProjectile(Arrow.class, dir.multiply(2.8));
                    arrow.setPickupStatus(AbstractArrow.PickupStatus.DISALLOWED);
                    arrow.setDamage(3.5 + level * 1.2);
                    arrow.setCritical(true);
                    fired++;
                }
                player.getWorld().playSound(player.getLocation(), Sound.ENTITY_ARROW_SHOOT, 0.7f, 1.5f);
            }
        }.runTaskTimer(plugin, 0L, 1L);
    }

    private void triggerHutMauDash(Player player, int level) {
        Vector dash = player.getLocation().getDirection().normalize().multiply(1.65);
        dash.setY(0.35);
        player.setVelocity(dash);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1.0f, 0.7f);
        player.getWorld().spawnParticle(Particle.CRIMSON_SPORE, player.getLocation().add(0, 1, 0), 25, 0.5, 0.5, 0.5, 0.05);

        new BukkitRunnable() {
            int ticks = 0;
            final Set<UUID> hitEntities = new HashSet<>();

            @Override
            public void run() {
                if (!player.isOnline() || player.isDead() || ticks >= 8) {
                    cancel();
                    return;
                }
                for (Entity ent : player.getNearbyEntities(2.2, 2.0, 2.2)) {
                    if (ent instanceof LivingEntity target && !ent.equals(player) && !(target instanceof ArmorStand)) {
                        if (hitEntities.add(target.getUniqueId())) {
                            target.damage(5.0 + level * 2.0, player);
                            healPlayer(player, 2.0 + level * 1.0);
                            player.getWorld().spawnParticle(Particle.HEART, player.getLocation().add(0, 1.5, 0), 4, 0.3, 0.3, 0.3, 0);
                        }
                    }
                }
                ticks += 2;
            }
        }.runTaskTimer(plugin, 1L, 2L);
    }

    // =========================================================================
    // 2. BẮN CUNG SÁT THỦ (GÁN SÁT THƯƠNG CHUẨN TỤ LỰC LÊN MŨI TÊN)
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBowShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player shooter)) return;
        if (!(event.getProjectile() instanceof AbstractArrow arrow)) return;

        ItemStack bow = event.getBow();
        int satThuLv = getValidLevel(shooter, bow, "sat_thu");
        Long start = satThuChargeStart.remove(shooter.getUniqueId());
        if (satThuLv > 0 && start != null) {
            long heldMs = System.currentTimeMillis() - start;
            double ratio = Math.min(1.0, heldMs / 3500.0);
            double trueDamage = Math.max(10.0, ratio * 2048.0);
            arrow.getPersistentDataContainer().set(satThuArrowKey, PersistentDataType.DOUBLE, trueDamage);
            arrow.setCritical(true);
            shooter.getWorld().playSound(shooter.getLocation(), Sound.ENTITY_WITHER_SHOOT, 0.9f, 1.4f);

            new BukkitRunnable() {
                @Override
                public void run() {
                    if (!arrow.isValid() || arrow.isDead() || arrow.isInBlock()) {
                        cancel();
                        return;
                    }
                    arrow.getWorld().spawnParticle(Particle.CRIMSON_SPORE, arrow.getLocation(), 4, 0.05, 0.05, 0.05, 0);
                }
            }.runTaskTimer(plugin, 1L, 1L);
        }
    }

    // =========================================================================
    // 3. CHIẾN ĐẤU: BỘC PHÁ, SÁT THỦ, BẠCH HỔ, HÚT MÁU, CƯỠNG ÉP, CHẤT LƯỢNG CAO
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        // Xử lý mũi tên Sát Thủ gây sát thương chuẩn
        if (event.getDamager() instanceof AbstractArrow arrow && event.getEntity() instanceof LivingEntity target) {
            Double trueDmg = arrow.getPersistentDataContainer().get(satThuArrowKey, PersistentDataType.DOUBLE);
            if (trueDmg != null && trueDmg > 0) {
                arrow.getPersistentDataContainer().remove(satThuArrowKey);
                Player shooter = (arrow.getShooter() instanceof Player p) ? p : null;
                double newHealth = Math.max(0.0, target.getHealth() - trueDmg);
                target.setHealth(newHealth);
                target.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, target.getLocation().add(0, 1, 0), 25, 0.4, 0.6, 0.4, 0.08);
                if (shooter != null) {
                    shooter.sendMessage(Component.text("🗡 Sát Thủ xuyên giáp gây " + (int) Math.round(trueDmg) + " sát thương chuẩn!", NamedTextColor.DARK_RED));
                }
            }
            return;
        }

        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof LivingEntity victim)) return;

        UUID uuid = attacker.getUniqueId();
        // Chặn đệ quy sát thương lan
        if (dangNoXungKich.contains(uuid)) return;

        ItemStack weapon = attacker.getInventory().getItemInMainHand();
        if (weapon.getType().isAir()) return;

        // A. BỘC PHÁ (khi đánh trúng trực tiếp trong lúc đang lao xuống)
        if (weapon.getType() == Material.MACE && bocPhaAirborne.contains(uuid)) {
            int bocPhaLv = getValidLevel(attacker, weapon, "boc_pha");
            if (bocPhaLv > 0) {
                event.setCancelled(true);
                triggerBocPhaImpact(attacker, victim, bocPhaLv);
                return;
            }
        }

        // B. CHẤT LƯỢNG CAO (tăng 15% / 25% / 35% sát thương vũ khí)
        int clcLv = getValidLevel(attacker, weapon, "chat_luong_cao");
        if (clcLv > 0) {
            double mult = 1.05 + (clcLv * 0.10);
            event.setDamage(event.getDamage() * mult);
        }

        // C. BẠCH HỔ (gầm đẩy lùi + kiếm khí 360 độ)
        int bachHoLv = getValidLevel(attacker, weapon, "bach_ho");
        if (bachHoLv > 0 && ThreadLocalRandom.current().nextDouble() < (0.25 + bachHoLv * 0.10)) {
            if (dangNoXungKich.add(uuid)) {
                try {
                    Location loc = attacker.getLocation();
                    World world = loc.getWorld();
                    world.playSound(loc, Sound.ENTITY_RAVAGER_ROAR, 0.9f, 1.3f);
                    for (int deg = 0; deg < 360; deg += 30) {
                        double rad = Math.toRadians(deg);
                        Location pLoc = loc.clone().add(Math.cos(rad) * 2.5, 1.1, Math.sin(rad) * 2.5);
                        world.spawnParticle(Particle.SWEEP_ATTACK, pLoc, 1, 0, 0, 0, 0);
                    }
                    double aoeDmg = 5.0 + bachHoLv * 2.5;
                    for (Entity near : world.getNearbyEntities(loc, 4.5, 2.5, 4.5)) {
                        if (near instanceof LivingEntity target && !near.equals(attacker) && !(target instanceof ArmorStand)) {
                            target.damage(aoeDmg, attacker);
                            Vector kb = target.getLocation().toVector().subtract(loc.toVector());
                            if (kb.lengthSquared() > 0.001) {
                                kb.normalize().multiply(1.1).setY(0.35);
                                target.setVelocity(kb);
                            }
                        }
                    }
                } finally {
                    dangNoXungKich.remove(uuid);
                }
            }
        }

        // D. HÚT MÁU BỊ ĐỘNG
        int hutMauLv = getValidLevel(attacker, weapon, "hut_mau");
        if (hutMauLv > 0 && ThreadLocalRandom.current().nextDouble() < (0.30 + hutMauLv * 0.10)) {
            healPlayer(attacker, 1.5 + hutMauLv * 1.0);
            attacker.getWorld().spawnParticle(Particle.HEART, attacker.getLocation().add(0, 1.6, 0), 3, 0.3, 0.2, 0.3, 0);
        }

        // E. CƯỠNG ÉP (ép đổi ô Hotbar + làm chậm mạnh)
        int cuongEpLv = getValidLevel(attacker, weapon, "cuong_ep");
        if (cuongEpLv > 0 && victim instanceof Player targetPlayer
                && ThreadLocalRandom.current().nextDouble() < (0.20 + cuongEpLv * 0.10)) {
            int currentSlot = targetPlayer.getInventory().getHeldItemSlot();
            int newSlot = (currentSlot + 1 + ThreadLocalRandom.current().nextInt(8)) % 9;
            targetPlayer.getInventory().setHeldItemSlot(newSlot);
            targetPlayer.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 60, 1 + cuongEpLv, true, true));
            targetPlayer.getWorld().playSound(targetPlayer.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1.0f, 1.0f);
            targetPlayer.sendActionBar(Component.text("🌀 Bạn bị Cưỡng Ép loạn ô trang bị!", NamedTextColor.DARK_PURPLE));
        }
    }

    // =========================================================================
    // 4. HIẾN TẾ (BẤT TỬ 36 GIÂY & HỒI SINH) + GIÁP CHẤT LƯỢNG CAO
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerDefend(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();

        // Đang trong trạng thái Bất Tử 36s của Hiến Tế -> miễn nhiễm mọi sát thương
        Long immortalEnd = hienTeImmortalUntil.get(uuid);
        if (immortalEnd != null && now < immortalEnd) {
            event.setCancelled(true);
            return;
        }

        // Giáp Chất Lượng Cao giảm 10% / 15% / 20% sát thương
        int armorClcLv = getHighestArmorLevel(player, "chat_luong_cao");
        if (armorClcLv > 0) {
            double reduction = 0.05 + (armorClcLv * 0.05);
            event.setDamage(event.getDamage() * (1.0 - reduction));
        }

        // Kiểm tra đòn chí tử để kích hoạt Hiến Tế
        if (event.getFinalDamage() >= player.getHealth()) {
            int hienTeLv = getHighestEquippedLevel(player, "hien_te");
            if (hienTeLv > 0) {
                long cdEnd = hienTeCooldown.getOrDefault(uuid, 0L);
                if (now >= cdEnd) {
                    event.setDamage(0.0);
                    player.setHealth(1.0);
                    hienTeCooldown.put(uuid, now + 120_000L);
                    hienTeImmortalUntil.put(uuid, now + 36_000L);

                    player.getWorld().playSound(player.getLocation(), Sound.ENTITY_TOTEM_USE, 1.2f, 0.85f);
                    player.getWorld().spawnParticle(Particle.TOTEM_OF_UNDYING, player.getLocation().add(0, 1, 0), 40, 0.6, 0.8, 0.6, 0.15);
                    player.sendMessage(Component.text("🩸 HIẾN TẾ KÍCH HOẠT! Bạn bất tử trong 36 giây — hãy hạ gục 1 mục tiêu để hồi sinh!", NamedTextColor.RED, TextDecoration.BOLD));
                }
            }
        }
    }

    @EventHandler
    public void onEntityDeath(EntityDeathEvent event) {
        Player killer = event.getEntity().getKiller();
        if (killer == null) return;
        UUID uuid = killer.getUniqueId();
        if (hienTeImmortalUntil.remove(uuid) != null) {
            AttributeInstance maxHpAttr = killer.getAttribute(Attribute.MAX_HEALTH);
            double maxHp = maxHpAttr != null ? maxHpAttr.getValue() : 20.0;
            killer.setHealth(maxHp);
            killer.addPotionEffect(new PotionEffect(PotionEffectType.ABSORPTION, 200, 2, true, true));
            killer.getWorld().playSound(killer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.2f, 1.0f);
            killer.getWorld().spawnParticle(Particle.HEART, killer.getLocation().add(0, 1.2, 0), 20, 0.6, 0.6, 0.6, 0.1);
            killer.sendMessage(Component.text("✨ HIẾN TẾ THÀNH CÔNG! Bạn đã đoạt mạng kẻ địch và hồi sinh trọn vẹn!", NamedTextColor.GREEN, TextDecoration.BOLD));
        }
    }

    // =========================================================================
    // 5. CÔNG CỤ & ĐỘ BỀN: KHỐI HÓA (ĐÀO QUẶNG RA BLOCK), BẢO HÀNH, CHẤT LƯỢNG CAO
    // =========================================================================
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.CREATIVE) return;

        ItemStack tool = player.getInventory().getItemInMainHand();
        int khoiHoaLv = getValidLevel(player, tool, "khoi_hoa");
        if (khoiHoaLv <= 0) return;

        Block block = event.getBlock();
        Material resultBlock = ORE_TO_BLOCK.get(block.getType());
        if (resultBlock == null) return;

        double chance = Math.min(1.0, khoiHoaLv * 0.20); // Lv1: 20% -> Lv5: 100%
        if (ThreadLocalRandom.current().nextDouble() < chance) {
            event.setDropItems(false);
            block.getWorld().dropItemNaturally(block.getLocation().add(0.5, 0.5, 0.5), new ItemStack(resultBlock, 1));
            block.getWorld().spawnParticle(Particle.CRIT, block.getLocation().add(0.5, 0.5, 0.5), 10, 0.3, 0.3, 0.3, 0.05);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onItemDamage(PlayerItemDamageEvent event) {
        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        if (item.getType().isAir() || !item.hasItemMeta()) return;

        // Chất Lượng Cao: 30% tỉ lệ không mất độ bền
        int clcLv = getValidLevel(player, item, "chat_luong_cao");
        if (clcLv > 0 && ThreadLocalRandom.current().nextDouble() < 0.30) {
            event.setCancelled(true);
            return;
        }

        // Bảo Hành: hồi 50% (Lv1) hoặc 100% (Lv2) độ bền khi xuống dưới 5%, trừ 1 cấp sách
        int baoHanhLv = getValidLevel(player, item, "bao_hanh");
        if (baoHanhLv > 0 && item.getItemMeta() instanceof Damageable damageable) {
            int maxDur = item.getType().getMaxDurability();
            if (maxDur > 0) {
                int remaining = maxDur - (damageable.getDamage() + event.getDamage());
                if (remaining <= Math.max(1, (int) Math.floor(maxDur * 0.05))) {
                    event.setCancelled(true);
                    double restoreRatio = (baoHanhLv >= 2) ? 1.0 : 0.50;
                    int newDamage = Math.max(0, (int) Math.round(maxDur * (1.0 - restoreRatio)));
                    damageable.setDamage(newDamage);
                    item.setItemMeta(damageable);

                    setEnchantLevel(item, "bao_hanh", baoHanhLv - 1);
                    player.getWorld().playSound(player.getLocation(), Sound.BLOCK_ANVIL_USE, 1.0f, 1.2f);
                    player.sendMessage(Component.text("🔧 Bảo Hành đã kích hoạt, khôi phục độ bền trang bị (tiêu hao 1 cấp sách)!", NamedTextColor.AQUA));
                }
            }
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        clearBocPhaState(uuid);
        satThuChargeStart.remove(uuid);
        hienTeImmortalUntil.remove(uuid);
    }

    // =========================================================================
    // TIỆN ÍCH ĐỌC / GHI PDC (KHỚP VỚI ENCHANTMANAGER: "id:level;id2:level2")
    // =========================================================================
    public int getValidLevel(Player player, ItemStack item, String enchantId) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return 0;
        String targetId = enchantId.toLowerCase(Locale.ROOT);
        if (forbiddenManager != null && forbiddenManager.isForbidden(targetId)) {
            if (!forbiddenManager.canHoldForbidden(player, targetId)) {
                return 0;
            }
        }

        PersistentDataContainer pdc = item.getItemMeta().getPersistentDataContainer();
        String raw = pdc.get(customEnchantsKey, PersistentDataType.STRING);
        if (raw != null && !raw.isEmpty()) {
            for (String token : raw.split("[;,]")) {
                String[] parts = token.trim().split(":");
                if (parts.length == 2 && parts[0].trim().equalsIgnoreCase(targetId)) {
                    try {
                        return Integer.parseInt(parts[1].trim());
                    } catch (NumberFormatException ignored) {}
                }
            }
        }

        Integer fallback = pdc.get(new NamespacedKey(plugin, "enchant_" + targetId), PersistentDataType.INTEGER);
        return fallback != null ? fallback : 0;
    }

    private void setEnchantLevel(ItemStack item, String enchantId, int newLevel) {
        if (item == null || !item.hasItemMeta()) return;
        ItemMeta meta = item.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        String raw = pdc.get(customEnchantsKey, PersistentDataType.STRING);
        Map<String, Integer> map = new LinkedHashMap<>();
        if (raw != null && !raw.isEmpty()) {
            for (String token : raw.split("[;,]")) {
                String[] parts = token.trim().split(":");
                if (parts.length == 2) {
                    try {
                        map.put(parts[0].trim().toLowerCase(Locale.ROOT), Integer.parseInt(parts[1].trim()));
                    } catch (NumberFormatException ignored) {}
                }
            }
        }
        String key = enchantId.toLowerCase(Locale.ROOT);
        if (newLevel <= 0) {
            map.remove(key);
        } else {
            map.put(key, newLevel);
        }
        List<String> entries = new ArrayList<>();
        for (Map.Entry<String, Integer> e : map.entrySet()) {
            entries.add(e.getKey() + ":" + e.getValue());
        }
        pdc.set(customEnchantsKey, PersistentDataType.STRING, String.join(";", entries));
        item.setItemMeta(meta);
    }

    private int getHighestArmorLevel(Player player, String enchantId) {
        int max = 0;
        for (ItemStack armor : player.getInventory().getArmorContents()) {
            max = Math.max(max, getValidLevel(player, armor, enchantId));
        }
        return max;
    }

    private int getHighestEquippedLevel(Player player, String enchantId) {
        int max = getHighestArmorLevel(player, enchantId);
        max = Math.max(max, getValidLevel(player, player.getInventory().getItemInMainHand(), enchantId));
        max = Math.max(max, getValidLevel(player, player.getInventory().getItemInOffHand(), enchantId));
        return max;
    }

    private void healPlayer(Player player, double amount) {
        if (player == null || player.isDead() || player.getHealth() <= 0) return;
        AttributeInstance attr = player.getAttribute(Attribute.MAX_HEALTH);
        double maxHp = attr != null ? attr.getValue() : 20.0;
        player.setHealth(Math.min(maxHp, player.getHealth() + amount));
    }

    private boolean isMeleeWeapon(Material mat) {
        String name = mat.name();
        return name.endsWith("_SWORD") || name.endsWith("_AXE");
    }
}
