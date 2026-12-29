package com.enchantcraft;

import com.enchantcraft.enchants.CustomEnchant;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.*;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

public abstract class RestoredEffects {

    protected final EnchantCraftPlugin ec;
    public final SkillDamage hits = new SkillDamage();
    protected final Set<UUID> veinMiningLock = new HashSet<>();

    protected RestoredEffects(EnchantCraftPlugin plugin) {
        this.ec = plugin;
    }

    protected EnchantManager manager() {
        return ec.getEnchantManager();
    }

    protected static int parseInt(String text, int fallback) {
        try {
            return Integer.parseInt(text);
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    protected static double parseDouble(String text, double fallback) {
        try {
            double value = Double.parseDouble(text);
            return Double.isFinite(value) ? value : fallback;
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    protected static String toRoman(int lv) {
        return switch (lv) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            case 6 -> "VI";
            case 7 -> "VII";
            case 8 -> "VIII";
            case 9 -> "IX";
            case 10 -> "X";
            default -> Integer.toString(lv);
        };
    }

    protected static String colorize(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    protected static double maxHealth(LivingEntity entity) {
        AttributeInstance attr = entity.getAttribute(Attribute.MAX_HEALTH);
        return attr == null ? 20 : attr.getValue();
    }

    protected static Vector normal(Vector v) {
        return v.lengthSquared() < .0001
                ? new Vector(0, 0, 1) : v.normalize();
    }

    protected static boolean near(Location a, Location b, double radius) {
        return a.getWorld().equals(b.getWorld())
                && a.distanceSquared(b) <= radius * radius;
    }

    protected static boolean safe(Location loc) {
        World w = loc.getWorld();

        return w.getWorldBorder().isInside(loc)
                && w.isChunkLoaded(
                        loc.getBlockX() >> 4, loc.getBlockZ() >> 4)
                && loc.getBlockY() >= w.getMinHeight()
                && loc.getBlockY() + 1 < w.getMaxHeight()
                && loc.getBlock().isPassable()
                && loc.clone().add(0, 1, 0).getBlock().isPassable()
                && loc.getBlock().getType() != Material.LAVA;
    }

    protected static boolean validTarget(Player p, LivingEntity e) {
        if (e.equals(p) || e.isDead() || !e.isValid()
                || e instanceof ArmorStand) return false;

        if (e instanceof Player target) {
            return p.getWorld().getPVP()
                    && target.getGameMode() != GameMode.CREATIVE
                    && target.getGameMode() != GameMode.SPECTATOR
                    && !Expansion150.ally(p, target);
        }

        if (e instanceof Tameable tame
                && tame.getOwner() != null
                && tame.getOwner().getUniqueId().equals(p.getUniqueId())) {
            return false;
        }

        return true;
    }

    protected LivingEntity aim(Player p, double distance) {
        RayTraceResult r = p.getWorld().rayTrace(
                p.getEyeLocation(),
                p.getEyeLocation().getDirection(),
                distance,
                FluidCollisionMode.NEVER,
                true,
                .3,
                e -> e instanceof LivingEntity le && validTarget(p, le));

        return r != null && r.getHitEntity() instanceof LivingEntity le
                ? le : null;
    }

    protected List<LivingEntity> around(
            Player p, Location center, double radius) {

        List<LivingEntity> result = new ArrayList<>();

        if (!p.getWorld().equals(center.getWorld())) return result;

        for (Entity e : center.getWorld().getNearbyEntities(
                center, radius, radius, radius)) {

            if (e instanceof LivingEntity le
                    && validTarget(p, le)
                    && near(le.getLocation(), center, radius)) {
                result.add(le);
            }
        }

        return result;
    }

    protected static void fx(Location loc, Particle type, int count) {
        loc.getWorld().spawnParticle(
                type, loc, Math.min(100, Math.max(1, count)),
                .35, .45, .35, .025);
    }

    protected void later(long ticks, Runnable task) {
        Bukkit.getScheduler().runTaskLater(ec, task, ticks);
    }

    protected void dealTrueDamage(Player p, LivingEntity target, double amount) {
        if (target == null || target.isDead()) return;
        hits.percent(p, .30).hit(target, amount);
    }

    protected void shredArmor(LivingEntity target, int amount) {
        if (target.getEquipment() == null) return;

        ItemStack[] armor = target.getEquipment().getArmorContents();

        for (int i = 0; i < armor.length; i++) {
            ItemStack item = armor[i];

            if (item == null || item.getType().isAir()) continue;
            if (manager().getForbiddenKeyOnItem(item) != null) continue;

            if (!(item.getItemMeta() instanceof Damageable d)
                    || d.isUnbreakable()) continue;

            int max = item.getType().getMaxDurability();
            if (max <= 0) continue;

            int next = d.getDamage() + Math.max(0, amount);

            if (next >= max) {
                armor[i] = null;
            } else {
                d.setDamage(next);
                item.setItemMeta(d);
            }
        }

        target.getEquipment().setArmorContents(armor);
    }

    protected void triggerAtomicDance(Player p, double radius, int count) {
        Location center = p.getLocation();
        World world = p.getWorld();

        int total = Math.min(250, Math.max(1, count));
        double range = Math.min(70, Math.max(1, radius));
        NamespacedKey key = new NamespacedKey(ec, "atomic_dance_owner");

        SkillDamage.Cast cast = hits.percent(p,
                ec.getConfig().getDouble("pvp.atomic-dance", .50));

        ThreadLocalRandom rng = ThreadLocalRandom.current();

        for (int i = 0; i < total; i++) {
            double angle = rng.nextDouble(Math.PI * 2);
            double distance = Math.sqrt(rng.nextDouble()) * range;

            Location spawn = center.clone().add(
                    Math.cos(angle) * distance,
                    22 + rng.nextDouble(5),
                    Math.sin(angle) * distance);

            spawn.setY(Math.min(world.getMaxHeight() - 1, spawn.getY()));

            TNTPrimed tnt = world.spawn(spawn, TNTPrimed.class, e -> {
                e.setSource(p);
                e.setIsIncendiary(false);
                e.setYield(12f);
                e.setFuseTicks(45);
                e.setPersistent(false);

                e.getPersistentDataContainer().set(
                        key, PersistentDataType.STRING,
                        p.getUniqueId().toString());
            });

            cast.track(tnt);
        }

        world.playSound(center,
                Sound.ENTITY_WITHER_SPAWN, 1.2f, .7f);

        Bukkit.broadcast(Component.text(
                "☢ " + p.getName()
                        + " đã khai mở Vũ Điệu Nguyên Tử!"));
    }

    protected void triggerCrescentSwordFormation(Player p) {
        SkillDamage.Cast cast = hits.percent(p, .40);
        World world = p.getWorld();

        new BukkitRunnable() {
            int wave;

            @Override
            public void run() {
                if (wave++ >= 7 || !p.isOnline() || p.isDead()
                        || !world.equals(p.getWorld())) {
                    cancel();
                    return;
                }

                for (int i = 0; i < 16; i++) {
                    Location start = p.getEyeLocation();
                    Vector d = start.getDirection()
                            .rotateAroundY(
                                    Math.toRadians((i - 7.5) * 2.4));

                    RayTraceResult r = world.rayTrace(
                            start, d, 26,
                            FluidCollisionMode.NEVER, true, .3,
                            e -> e instanceof LivingEntity le
                                    && validTarget(p, le));

                    if (r != null
                            && r.getHitEntity() instanceof LivingEntity le) {
                        cast.hit(le, le instanceof Player ? 1.5 : 8);
                    }

                    for (double j = 1; j <= 18; j += 2.5) {
                        world.spawnParticle(Particle.END_ROD,
                                start.clone().add(d.clone().multiply(j)),
                                1, 0, 0, 0, 0);
                    }
                }

                p.playSound(p.getLocation(),
                        Sound.ENTITY_PLAYER_ATTACK_SWEEP, 1, 1.4f);
            }
        }.runTaskTimer(ec, 0, 3);
    }

    protected void launchChuTuocFireballs(Player p, int lv) {
        SkillDamage.Cast cast = hits.percent(p, .25);

        for (int i = -2; i <= 2; i++) {
            Vector d = p.getEyeLocation().getDirection()
                    .rotateAroundY(Math.toRadians(i * 12));

            SmallFireball ball = p.launchProjectile(
                    SmallFireball.class, d.multiply(1.3));

            ball.setIsIncendiary(false);
            ball.setYield(0);
            ball.setPersistent(false);

            cast.track(ball);
        }
    }

    protected void launchThanhLongOrb(Player p, int lv) {
        LivingEntity enemy = aim(p, 24);
        if (enemy == null) return;

        SkillDamage.Cast cast = hits.percent(p, .25);

        new BukkitRunnable() {
            int count;

            @Override
            public void run() {
                if (++count > 4 || !p.isOnline()
                        || !enemy.isValid() || enemy.isDead()
                        || !near(p.getLocation(), enemy.getLocation(), 32)) {
                    cancel();
                    return;
                }

                Location loc = enemy.getLocation();

                loc.getWorld().strikeLightningEffect(loc);
                cast.hit(enemy, 2 + lv);
                fx(loc, Particle.ELECTRIC_SPARK, 12);

                if (count == 4) {
                    for (LivingEntity e : around(p, loc, 5.5 + lv)) {
                        cast.hit(e, 4 + lv * 2);
                        e.addPotionEffect(new PotionEffect(
                                PotionEffectType.SLOWNESS, 30, 1));
                    }
                }
            }
        }.runTaskTimer(ec, 0, 4);
    }

    protected void launchBachHoWave(Player p, int lv) {
        SkillDamage.Cast cast = hits.percent(p, .20);
        Set<UUID> touched = new HashSet<>();

        Location start = p.getEyeLocation();
        Vector d = start.getDirection();

        for (int i = 1; i <= 14; i++) {
            Location loc = start.clone().add(d.clone().multiply(i));

            if (!loc.getBlock().isPassable()) break;

            fx(loc, Particle.SWEEP_ATTACK, 1);

            for (LivingEntity enemy : around(p, loc, 1.4)) {
                if (!touched.add(enemy.getUniqueId())) continue;

                cast.hit(enemy, 4 + lv * 2);
                shredArmor(enemy, 3 + lv);

                enemy.setVelocity(d.clone().multiply(.6));
            }
        }
    }

    protected void fireGoldenEyesBeam(Player p, int lv) {
        for (LivingEntity e : around(p, p.getLocation(), 35)) {
            e.removePotionEffect(PotionEffectType.INVISIBILITY);

            e.addPotionEffect(new PotionEffect(
                    PotionEffectType.GLOWING, 120, 0));
        }

        LivingEntity target = aim(p, 35);

        if (target != null) {
            hits.percent(p, .15).hit(target, 3 + lv);
            fx(target.getEyeLocation(), Particle.FLAME, 12);
        }
    }

    protected void triggerFourBeastsDomain(Player p, int lv) {
        for (LivingEntity e : around(p, p.getLocation(), 7 + lv * 1.5)) {
            e.setFreezeTicks(Math.max(100, e.getFreezeTicks()));

            e.addPotionEffect(new PotionEffect(
                    PotionEffectType.SLOWNESS, 30, 3));
        }

        fx(p.getLocation(), Particle.TOTEM_OF_UNDYING, 45);
    }

    protected void triggerDragonPrestige(Player p, int lv) {
        for (LivingEntity e : around(p, p.getLocation(), 3)) {
            Vector d = normal(e.getLocation().toVector()
                    .subtract(p.getLocation().toVector()));

            e.setVelocity(d.multiply(.5 + lv * .1).setY(.25));
        }

        fx(p.getEyeLocation(), Particle.END_ROD, 15);
    }

    protected boolean isOre(Material mat) {
        return mat.name().endsWith("_ORE")
                || mat == Material.ANCIENT_DEBRIS;
    }

    protected boolean isOreOrLog(Material mat) {
        return isOre(mat) || Tag.LOGS.isTagged(mat);
    }

    private boolean breakExtra(Player p, Block b) {
        if (b.getType().isAir()
                || b.getType() == Material.BEDROCK
                || b.getType() == Material.BARRIER
                || b.getType().getHardness() < 0) return false;

        ItemStack tool = p.getInventory().getItemInMainHand();

        if (tool.getType().isAir()) return false;

        if (p.getGameMode() == GameMode.SURVIVAL
                && b.getDrops(tool, p).isEmpty()) return false;

        return p.breakBlock(b);
    }

    protected void mineArea3x3(Player p, Block root, ItemStack tool) {
        UUID uid = p.getUniqueId();

        if (p.isSneaking() || !veinMiningLock.add(uid)) return;

        try {
            Vector direction = p.getEyeLocation().getDirection();

            for (int x = -1; x <= 1; x++) {
                for (int y = -1; y <= 1; y++) {
                    if (x == 0 && y == 0) continue;

                    Block other;

                    if (Math.abs(direction.getY()) > .7) {
                        other = root.getRelative(x, 0, y);
                    } else if (Math.abs(direction.getX())
                            > Math.abs(direction.getZ())) {
                        other = root.getRelative(0, x, y);
                    } else {
                        other = root.getRelative(x, y, 0);
                    }

                    breakExtra(p, other);
                }
            }
        } finally {
            veinMiningLock.remove(uid);
        }
    }

    protected void veinMine(Player p, Block root, Material type, int max) {
        UUID uid = p.getUniqueId();

        if (p.isSneaking() || !veinMiningLock.add(uid)) return;

        try {
            Set<Block> visited = new HashSet<>();
            ArrayDeque<Block> todo = new ArrayDeque<>();

            visited.add(root);
            todo.add(root);

            int count = 0;
            int cap = Math.min(96, Math.max(1, max));

            while (!todo.isEmpty() && count < cap) {
                Block next = todo.removeFirst();

                for (BlockFace face : List.of(
                        BlockFace.UP, BlockFace.DOWN,
                        BlockFace.NORTH, BlockFace.SOUTH,
                        BlockFace.EAST, BlockFace.WEST)) {

                    Block other = next.getRelative(face);

                    if (!visited.add(other) || other.getType() != type) {
                        continue;
                    }

                    if (breakExtra(p, other)) {
                        todo.addLast(other);
                        if (++count >= cap) return;
                    }
                }
            }
        } finally {
            veinMiningLock.remove(uid);
        }
    }

    protected void harvest3x3(Player p, Block root) {
        if (!(root.getBlockData() instanceof Ageable crop)
                || crop.getAge() < crop.getMaximumAge()
                || !veinMiningLock.add(p.getUniqueId())) return;

        try {
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    Block b = root.getRelative(x, 0, z);

                    if (!(b.getBlockData() instanceof Ageable data)
                            || data.getAge() < data.getMaximumAge()) {
                        continue;
                    }

                    Material type = b.getType();

                    Material seed = switch (type) {
                        case WHEAT -> Material.WHEAT_SEEDS;
                        case CARROTS -> Material.CARROT;
                        case POTATOES -> Material.POTATO;
                        case BEETROOTS -> Material.BEETROOT_SEEDS;
                        case NETHER_WART -> Material.NETHER_WART;
                        default -> null;
                    };

                    if (seed == null) continue;
                    if (!b.equals(root) && !p.breakBlock(b)) continue;

                    later(1, () -> {
                        if (!p.isOnline()
                                || !b.getType().isAir()
                                || !p.getInventory().contains(seed)) return;

                        var leftover = p.getInventory()
                                .removeItem(new ItemStack(seed));

                        if (leftover.isEmpty()) b.setType(type, true);
                    });
                }
            }
        } finally {
            veinMiningLock.remove(p.getUniqueId());
        }
    }

    private Material convertOre(Material type, boolean block) {
        String key = type.name().replace("DEEPSLATE_", "");

        return switch (key) {
            case "COAL_ORE" ->
                    block ? Material.COAL_BLOCK : Material.COAL;
            case "IRON_ORE" ->
                    block ? Material.IRON_BLOCK : Material.IRON_INGOT;
            case "COPPER_ORE" ->
                    block ? Material.COPPER_BLOCK : Material.COPPER_INGOT;
            case "GOLD_ORE", "NETHER_GOLD_ORE" ->
                    block ? Material.GOLD_BLOCK : Material.GOLD_INGOT;
            case "DIAMOND_ORE" ->
                    block ? Material.DIAMOND_BLOCK : Material.DIAMOND;
            case "EMERALD_ORE" ->
                    block ? Material.EMERALD_BLOCK : Material.EMERALD;
            case "REDSTONE_ORE" ->
                    block ? Material.REDSTONE_BLOCK : Material.REDSTONE;
            case "LAPIS_ORE" ->
                    block ? Material.LAPIS_BLOCK : Material.LAPIS_LAZULI;
            case "NETHER_QUARTZ_ORE" ->
                    block ? Material.QUARTZ_BLOCK : Material.QUARTZ;
            case "ANCIENT_DEBRIS" ->
                    block ? null : Material.NETHERITE_SCRAP;
            default -> null;
        };
    }

    private void replaceDrop(BlockBreakEvent event,
                             Material output, boolean magnet) {
        if (output == null || !event.isDropItems()
                || event.getPlayer().getGameMode() == GameMode.CREATIVE) {
            return;
        }

        Block b = event.getBlock();
        Player p = event.getPlayer();

        if (b.getDrops(p.getInventory().getItemInMainHand(), p).isEmpty()) {
            return;
        }

        event.setDropItems(false);
        ItemStack stack = new ItemStack(output);

        later(1, () -> {
            if (event.isCancelled()) return;

            if (magnet && p.isOnline()) {
                p.getInventory().addItem(stack).values().forEach(left ->
                        p.getWorld().dropItemNaturally(
                                p.getLocation(), left));
            } else {
                b.getWorld().dropItemNaturally(b.getLocation(), stack);
            }
        });
    }

    protected void handleAutoSmelt(BlockBreakEvent event,
                                   Block block, boolean magnet) {
        Material result = convertOre(block.getType(), false);
        if (result == null) return;

        replaceDrop(event, result, magnet);
        event.setExpToDrop(event.getExpToDrop() + 1);
    }

    protected void handleBlockify(BlockBreakEvent event, Block block) {
        Material result = convertOre(block.getType(), true);

        if (result == null) return;

        if (Set.of(Material.COAL_BLOCK, Material.IRON_BLOCK,
                Material.COPPER_BLOCK, Material.LAPIS_BLOCK,
                Material.REDSTONE_BLOCK).contains(result)) {
            replaceDrop(event, result, false);
        }
    }

    protected void handleGambleOre(BlockBreakEvent e, Block b) {
        double roll = ThreadLocalRandom.current().nextDouble();

        if (roll < .06) {
            replaceDrop(e, convertOre(b.getType(), true), false);
        } else if (roll < .26) {
            handleAutoSmelt(e, b, false);
        } else if (roll >= .70) {
            e.setDropItems(false);
            e.setExpToDrop(0);
        }
    }

    private void tunnel(Player p, int lv) {
        UUID uid = p.getUniqueId();

        if (!veinMiningLock.add(uid)) return;

        try {
            Vector d = p.getLocation().getDirection();

            int dx = Math.abs(d.getX()) > Math.abs(d.getZ())
                    ? (int) Math.signum(d.getX()) : 0;
            int dz = dx == 0 ? (int) Math.signum(d.getZ()) : 0;

            Block root = p.getLocation().getBlock();

            for (int i = 1; i <= 3 + lv; i++) {
                Block b = root.getRelative(dx * i, 0, dz * i);

                if (b.getType() == Material.LAVA
                        || b.getRelative(BlockFace.UP).getType()
                        == Material.LAVA) break;

                breakExtra(p, b.getRelative(BlockFace.UP));
                breakExtra(p, b);
            }
        } finally {
            veinMiningLock.remove(uid);
        }
    }

    protected void cleanse(Player p) {
        for (PotionEffectType type : List.of(
                PotionEffectType.POISON,
                PotionEffectType.WITHER,
                PotionEffectType.BLINDNESS,
                PotionEffectType.SLOWNESS,
                PotionEffectType.WEAKNESS,
                PotionEffectType.MINING_FATIGUE)) {
            p.removePotionEffect(type);
        }
    }

    private void repair(ItemStack item, int amount) {
        if (item == null || item.getType().isAir()) return;

        if (item.getItemMeta() instanceof Damageable damage
                && damage.hasDamage()) {
            damage.setDamage(Math.max(0, damage.getDamage() - amount));
            item.setItemMeta(damage);
        }
    }

    private void area(Player p, Location center,
                      double radius, double damage, double cap,
                      boolean push) {
        SkillDamage.Cast cast = hits.percent(p, cap);

        for (LivingEntity target : around(p, center, radius)) {
            cast.hit(target, damage);

            if (push) {
                Vector d = normal(target.getLocation().toVector()
                        .subtract(center.toVector()));
                target.setVelocity(d.multiply(.9).setY(.35));
            }
        }
    }

    private void blink(Player p, double distance) {
        if (manager().movementLocked(p.getUniqueId())) return;

        Location start = p.getLocation();
        Vector dir = p.getEyeLocation().getDirection();

        Location last = null;

        for (double d = .5; d <= distance; d += .5) {
            Location dest = start.clone().add(
                    dir.clone().multiply(d));

            if (!safe(dest)) break;
            last = dest;
        }

        if (last != null && p.teleport(last)) {
            fx(last, Particle.PORTAL, 20);
        }
    }

    private static double number(String[] parts, int index, double fallback) {
        return index < parts.length
                ? parseDouble(parts[index], fallback) : fallback;
    }

    private static int numberInt(String[] parts, int index, int fallback) {
        return index < parts.length
                ? parseInt(parts[index], fallback) : fallback;
    }

    protected void basic(Player p, LivingEntity victim, ItemStack item,
                         CustomEnchant ce, int lv, double base,
                         String[] parts) {

        String cmd = parts[0].toUpperCase(Locale.ROOT);
        EnchantManager em = manager();
        Location here = p.getLocation();
        World world = p.getWorld();
        ThreadLocalRandom random = ThreadLocalRandom.current();

        switch (cmd) {
            case "CLEAVE" -> area