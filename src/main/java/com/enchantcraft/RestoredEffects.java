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
            case "CLEAVE" -> {
                Location center = victim == null
                        ? here : victim.getLocation();

                double radius = number(parts, 1, 3.5)
                        + (lv - 1) * .5;

                double damage = number(parts, 2, 4.0)
                        * (1 + (lv - 1) * .20);

                SkillDamage.Cast cast = hits.percent(p, .20);

                for (LivingEntity enemy : around(p, center, radius)) {
                    if (enemy.equals(victim)) continue;

                    cast.hit(enemy, damage);
                    fx(enemy.getEyeLocation(),
                            Particle.SWEEP_ATTACK, 1);
                }
            }

            case "PARTICLE" -> {
                if (parts.length < 2) return;

                try {
                    Particle particle = Particle.valueOf(
                            parts[1].toUpperCase(Locale.ROOT));

                    if (particle.getDataType() == Void.class) {
                        fx(victim == null
                                        ? p.getEyeLocation()
                                        : victim.getEyeLocation(),
                                particle,
                                numberInt(parts, 2, 8));
                    }
                } catch (IllegalArgumentException ignored) {
                    ec.getLogger().warning(
                            "Particle khong hop le: " + parts[1]);
                }
            }

            case "SOUND" -> {
                if (parts.length > 1) {
                    p.playSound(here, parts[1], 1f, 1f);
                }
            }

            case "ACTIONBAR" -> {
                if (parts.length > 1) {
                    String message = String.join(":",
                            Arrays.copyOfRange(parts, 1, parts.length));

                    p.sendActionBar(
                            net.kyori.adventure.text.serializer.legacy
                                    .LegacyComponentSerializer
                                    .legacyAmpersand()
                                    .deserialize(message));
                }
            }

            case "SAFE_EXPLODE" -> {
                Location center = victim != null
                        && "ATTACK".equalsIgnoreCase(ce.getTrigger())
                        ? victim.getLocation() : here;

                double radius = number(parts, 1, 3.0);
                double damage = number(parts, 2, 4.0) + lv;

                area(p, center, radius, damage, .20, true);

                fx(center, Particle.EXPLOSION, 3);

                world.playSound(center,
                        Sound.ENTITY_GENERIC_EXPLODE, .8f, 1.3f);
            }

            case "REFLECT_DAMAGE" -> {
                if (victim == null || victim.isDead()
                        || !validTarget(p, victim)) return;

                double ratio = Math.min(.75,
                        number(parts, 1, .50) + (lv - 1) * .05);

                hits.percent(p, .20).hit(victim, base * ratio);

                fx(victim.getEyeLocation(),
                        Particle.ELECTRIC_SPARK, 8);
            }

            case "FREEZE" -> {
                if (victim == null || victim.isDead()) return;

                int duration = numberInt(parts, 1, 140)
                        + (lv - 1) * 15;

                victim.setFreezeTicks(Math.min(300, duration));

                fx(victim.getLocation(),
                        Particle.SNOWFLAKE, 12);
            }

            case "IGNITE" -> {
                if (victim != null && !victim.isDead()) {
                    victim.setFireTicks(Math.max(
                            victim.getFireTicks(),
                            numberInt(parts, 1, 80)));
                }
            }

            case "SELF_IGNITE" -> {
                p.setFireTicks(numberInt(parts, 1, 60));
                fx(p.getLocation(), Particle.FLAME, 10);
            }

            case "SELF_DAMAGE" -> {
                p.damage(Math.max(0, number(parts, 1, 3)));
            }

            case "SELF_LIGHTNING" -> {
                world.strikeLightningEffect(here);
                p.damage(3.0);

                fx(here, Particle.ELECTRIC_SPARK, 15);
            }

            case "SELF_DESTRUCT" -> {
                p.sendMessage(
                        "§c⚠ Trang bị đang quá tải năng lượng!");

                p.playSound(here,
                        Sound.ENTITY_CREEPER_PRIMED, 1f, .7f);

                later(40, () -> {
                    if (!p.isOnline() || p.isDead()) return;

                    Location loc = p.getLocation();

                    loc.getWorld().playSound(loc,
                            Sound.ENTITY_GENERIC_EXPLODE,
                            1f, 1f);

                    fx(loc, Particle.EXPLOSION, 4);

                    p.damage(5.0);
                });
            }

            case "INSTANT_DEATH" -> {
                p.sendMessage(
                        "§4§l⚠ TỰ DIE! §cLời nguyền sẽ kích hoạt sau 3 giây!");

                p.playSound(here,
                        Sound.BLOCK_BELL_USE, 1f, .6f);

                later(60, () -> {
                    if (!p.isOnline() || p.isDead()) return;

                    if (p.getGameMode() == GameMode.CREATIVE
                            || p.getGameMode() == GameMode.SPECTATOR) {
                        return;
                    }

                    fx(p.getLocation(), Particle.SOUL, 25);

                    p.damage(maxHealth(p)
                            + p.getAbsorptionAmount() + 20);
                });
            }

            case "FAKE_DURABILITY" -> {
                if (item == null || item.getType().isAir()) return;

                if (em.getForbiddenKeyOnItem(item) != null
                        || em.getEnchantLevel(item, "kiem_than") > 0) {
                    return;
                }

                if (!(item.getItemMeta() instanceof Damageable damage)
                        || damage.isUnbreakable()) return;

                int maximum = item.getType().getMaxDurability();

                if (maximum <= 0) return;

                // 20% kích hoạt bên ngoài x 10% tại đây = 2%.
                if (random.nextDouble() < .10) {
                    item.setAmount(0);

                    p.playSound(here,
                            Sound.ENTITY_ITEM_BREAK, 1f, .7f);

                    p.sendMessage("§cĐồ Fake đã vỡ vụn!");
                } else {
                    damage.setDamage(Math.min(
                            maximum - 1,
                            damage.getDamage() + 25));

                    item.setItemMeta(damage);
                }
            }

            case "BROKEN_LEG" -> {
                PotionEffectType type = random.nextBoolean()
                        ? PotionEffectType.SLOWNESS
                        : PotionEffectType.SPEED;

                p.addPotionEffect(new PotionEffect(
                        type, 100, 2, true, false));
            }

            case "AQUA_CURSE" -> {
                PotionEffectType type = p.isInWater()
                        ? PotionEffectType.DOLPHINS_GRACE
                        : PotionEffectType.SLOWNESS;

                p.addPotionEffect(new PotionEffect(
                        type, 40, 0, true, false));
            }

            case "GHAST_SCREAM" -> {
                world.playSound(here,
                        Sound.ENTITY_GHAST_SCREAM, 1f, 1f);

                Bukkit.broadcast(Component.text(
                        p.getName() + ": Cứu tôi với!!!"));
            }

            case "DROP_HAND" -> {
                ItemStack held = p.getInventory()
                        .getItemInMainHand();

                if (held.getType().isAir()
                        || item == null
                        || !held.isSimilar(item)) return;

                if (em.getEnchantLevel(held, "lien_ket") > 0
                        || em.getForbiddenKeyOnItem(held) != null) {
                    return;
                }

                p.dropItem(true);
            }

            case "PULL_MOBS" -> {
                double radius = Math.min(16,
                        number(parts, 1, 12));

                for (Entity entity :
                        p.getNearbyEntities(radius, radius, radius)) {

                    if (!(entity instanceof Monster mob)
                            || mob.isDead()
                            || !near(here, mob.getLocation(), radius)) {
                        continue;
                    }

                    Vector direction = here.toVector()
                            .subtract(mob.getLocation().toVector());

                    if (direction.lengthSquared() < .01) continue;

                    mob.setTarget(p);
                    mob.setVelocity(direction.normalize()
                            .multiply(.45).setY(.2));
                }
            }

            case "RANDOM_TP" -> {
                if (em.movementLocked(p.getUniqueId())) return;

                int range = Math.max(1,
                        Math.min(16, (int) number(parts, 1, 8)));

                for (int i = 0; i < 8; i++) {
                    Location destination = here.clone().add(
                            random.nextInt(-range, range + 1),
                            0,
                            random.nextInt(-range, range + 1));

                    if (!near(here, destination, range)) continue;

                    if (safe(destination)
                            && destination.getBlock()
                            .getRelative(BlockFace.DOWN)
                            .getType().isSolid()) {

                        if (p.teleport(destination)) {
                            fx(destination, Particle.PORTAL, 15);
                            break;
                        }
                    }
                }
            }

            case "REPAIR" -> {
                if ((world.getFullTime() / 20L) % 2L == 0) {
                    repair(item, numberInt(parts, 1, 2) * lv);
                }
            }

            case "SOUL_FORGE" -> {
                if (item == null || item.getType().isAir()
                        || p.getLevel() < 3) return;

                if (!(item.getItemMeta() instanceof Damageable damage)
                        || damage.isUnbreakable()) return;

                int maximum = item.getType().getMaxDurability();

                if (maximum <= 0) return;

                int remaining = maximum - damage.getDamage();

                if (remaining > maximum * .05) return;

                repair(item, Math.max(1, maximum / 2));

                p.setLevel(p.getLevel() - 3);

                p.playSound(here,
                        Sound.BLOCK_ANVIL_USE, .9f, 1.3f);

                p.sendActionBar(Component.text(
                        "Lò Nung Linh Hồn: -3 cấp XP, hồi 50% độ bền!"));
            }

            case "FEED" -> {
                int food = Math.max(0, numberInt(parts, 1, 2));

                float saturation = (float) Math.max(
                        0, number(parts, 2, 2.0));

                p.setFoodLevel(Math.min(
                        20, p.getFoodLevel() + food));

                p.setSaturation(Math.min(
                        p.getFoodLevel(),
                        p.getSaturation() + saturation));
            }

            case "SCAN_GLOW" -> {
                double radius = Math.min(40,
                        number(parts, 1, 20) + (lv - 1) * 2);

                int duration = numberInt(parts, 2, 80);

                for (LivingEntity enemy : around(p, here, radius)) {
                    if (!(enemy instanceof Monster)
                            && !(enemy instanceof Player)) continue;

                    enemy.addPotionEffect(new PotionEffect(
                            PotionEffectType.GLOWING,
                            duration, 0, true, false));
                }
            }

            case "BLINK" -> {
                if (em.movementLocked(p.getUniqueId())) {
                    em.cancelCooldown(p.getUniqueId(), ce.getId());
                    return;
                }

                blink(p, number(parts, 1, 10.0)
                        + (lv - 1) * 1.5);
            }

            case "DASH" -> {
                if (em.movementLocked(p.getUniqueId())) {
                    em.cancelCooldown(p.getUniqueId(), ce.getId());
                    return;
                }

                Vector direction = p.getLocation()
                        .getDirection().setY(0);

                if (direction.lengthSquared() < .001) return;

                double speed = Math.min(2.5,
                        number(parts, 1, 1.7)
                                + (lv - 1) * .15);

                direction.normalize()
                        .multiply(speed)
                        .setY(.25);

                p.setVelocity(direction);
                p.setFallDistance(0);

                fx(here, Particle.CLOUD, 12);
            }

            case "TUNNEL_1X2" -> {
                if (!em.movementLocked(p.getUniqueId())) {
                    tunnel(p, lv);
                }
            }

            case "FIRE_AURA" -> {
                double radius = Math.min(8,
                        number(parts, 1, 3.0)
                                + (lv - 1) * .35);

                int fireTicks = numberInt(parts, 2, 60);

                double damage = number(parts, 3, 1.0)
                        + (lv - 1) * .5;

                SkillDamage.Cast cast = hits.percent(p, .10);

                for (LivingEntity enemy : around(p, here, radius)) {
                    double before = enemy.getHealth()
                            + enemy.getAbsorptionAmount();

                    cast.hit(enemy, damage);

                    if (!enemy.isDead()
                            && enemy.getHealth()
                            + enemy.getAbsorptionAmount() < before) {

                        enemy.setFireTicks(Math.max(
                                enemy.getFireTicks(), fireTicks));

                        fx(enemy.getLocation(), Particle.FLAME, 5);
                    }
                }
            }

            case "SONIC_BOOM" -> {
                if (victim == null || victim.isDead()
                        || !validTarget(p, victim)) return;

                double damage = number(parts, 1, 6.0)
                        + (lv - 1) * 1.25;

                hits.percent(p, .20).hit(victim, damage);

                world.playSound(here,
                        Sound.ENTITY_WARDEN_SONIC_BOOM,
                        .7f, 1.2f);

                fx(victim.getEyeLocation(),
                        Particle.SONIC_BOOM, 1);
            }

            case "TELEPORT_BEHIND" -> {
                UUID uid = p.getUniqueId();

                if (em.movementLocked(uid)) {
                    em.cancelCooldown(uid, ce.getId());
                    return;
                }

                LivingEntity enemy = aim(p,
                        number(parts, 1, 7.0) + lv * 2.5);

                if (enemy == null) {
                    em.cancelCooldown(uid, ce.getId());

                    p.sendActionBar(Component.text(
                            "Không tìm thấy mục tiêu!"));

                    return;
                }

                Location enemyLoc = enemy.getLocation();

                Vector direction = normal(
                        enemyLoc.getDirection().setY(0));

                Location destination = enemyLoc.clone()
                        .subtract(direction.clone().multiply(1.5));

                destination.setDirection(direction);

                if (!safe(destination)
                        || !p.teleport(destination)) {

                    em.cancelCooldown(uid, ce.getId());
                    return;
                }

                fx(here, Particle.PORTAL, 12);
                fx(destination, Particle.PORTAL, 12);

                p.playSound(destination,
                        Sound.ENTITY_ENDERMAN_TELEPORT,
                        1f, 1.3f);
            }

            case "STEAL_XP" -> {
                if (!(victim instanceof Player other)
                        || !validTarget(p, other)
                        || other.getGameMode() != GameMode.SURVIVAL) {
                    return;
                }

                int requested = Math.max(0, Math.min(
                        1000, numberInt(parts, 1, 15) * lv));

                int available = other.calculateTotalExperiencePoints();

                int amount = Math.min(requested,
                        Math.max(0, available));

                if (amount <= 0) return;

                other.setExperienceLevelAndProgress(
                        available - amount);

                p.giveExp(amount);

                p.sendActionBar(Component.text(
                        "Hấp Tinh Đại Pháp: +" + amount + " XP"));

                fx(other.getEyeLocation(), Particle.ENCHANT, 8);
            }

            case "STEAL_ITEM" -> {
                if (!(victim instanceof Player other)
                        || !validTarget(p, other)
                        || other.getGameMode() != GameMode.SURVIVAL
                        || p.getGameMode() != GameMode.SURVIVAL) {
                    return;
                }

                int empty = p.getInventory().firstEmpty();

                if (empty < 0 || empty >= 36) return;

                Set<Material> allowed = Set.of(
                        Material.COAL,
                        Material.CHARCOAL,
                        Material.IRON_INGOT,
                        Material.COPPER_INGOT,
                        Material.GOLD_INGOT,
                        Material.REDSTONE,
                        Material.LAPIS_LAZULI,
                        Material.BREAD,
                        Material.COOKED_BEEF,
                        Material.COOKED_CHICKEN,
                        Material.APPLE,
                        Material.CARROT,
                        Material.ARROW,
                        Material.EMERALD
                );

                List<Integer> available = new ArrayList<>();

                for (int i = 9; i < 36; i++) {
                    ItemStack candidate =
                            other.getInventory().getItem(i);

                    if (candidate == null
                            || candidate.hasItemMeta()
                            || !allowed.contains(candidate.getType())) {
                        continue;
                    }

                    available.add(i);
                }

                if (available.isEmpty()) return;

                int slot = available.get(
                        random.nextInt(available.size()));

                ItemStack original =
                        other.getInventory().getItem(slot);

                if (original == null || original.getAmount() < 1) {
                    return;
                }

                ItemStack stolen = original.clone();
                stolen.setAmount(1);

                if (original.getAmount() == 1) {
                    other.getInventory().setItem(slot, null);
                } else {
                    original.setAmount(original.getAmount() - 1);
                    other.getInventory().setItem(slot, original);
                }

                p.getInventory().setItem(empty, stolen);

                p.sendActionBar(Component.text(
                        "Kẻ Trộm: Nhận 1 " + stolen.getType().name()));

                other.sendActionBar(Component.text(
                        "Bạn vừa bị lấy mất một vật phẩm!"));
            }

            case "SWAP_POS" -> {
                if (victim == null || !validTarget(p, victim)
                        || !p.getWorld().equals(victim.getWorld())
                        || p.isInsideVehicle()
                        || victim.isInsideVehicle()
                        || em.movementLocked(p.getUniqueId())
                        || em.movementLocked(victim.getUniqueId())) {
                    return;
                }

                Location first = p.getLocation().clone();
                Location second = victim.getLocation().clone();

                if (!safe(first) || !safe(second)) return;

                if (!p.teleport(second)) return;

                if (!victim.teleport(first)) {
                    p.teleport(first);
                    return;
                }

                victim.addPotionEffect(new PotionEffect(
                        PotionEffectType.BLINDNESS, 30, 0));

                victim.addPotionEffect(new PotionEffect(
                        PotionEffectType.SLOWNESS, 30, 1));

                fx(first, Particle.REVERSE_PORTAL, 12);
                fx(second, Particle.REVERSE_PORTAL, 12);

                p.playSound(p.getLocation(),
                        Sound.ENTITY_ENDERMAN_TELEPORT,
                        1f, .8f);
            }

            case "BLACK_HOLE" -> {
                if (victim == null || victim.isDead()) return;

                Location center = victim.getLocation().clone();

                double radius = Math.min(10,
                        number(parts, 1, 6.5));

                int duration = Math.max(1,
                        Math.min(100, numberInt(parts, 2, 3) * 20));

                new BukkitRunnable() {
                    int age;

                    @Override
                    public void run() {
                        if (age >= duration
                                || !p.isOnline()
                                || p.isDead()
                                || !p.getWorld().equals(center.getWorld())
                                || !world.isChunkLoaded(
                                center.getBlockX() >> 4,
                                center.getBlockZ() >> 4)) {

                            cancel();
                            return;
                        }

                        age += 4;

                        fx(center.clone().add(0, .8, 0),
                                Particle.REVERSE_PORTAL, 12);

                        for (LivingEntity enemy :
                                around(p, center, radius)) {

                            Vector pull = center.toVector()
                                    .subtract(
                                            enemy.getLocation().toVector());

                            if (pull.lengthSquared() < .15) continue;

                            enemy.setVelocity(
                                    pull.normalize()
                                            .multiply(.58)
                                            .setY(.12));
                        }
                    }
                }.runTaskTimer(ec, 0L, 4L);
            }

            case "DRAGON_BREATH" -> {
                LivingEntity enemy = aim(p, 16);

                Block block = enemy == null
                        ? p.getTargetBlockExact(16) : null;

                if (enemy == null && block == null) {
                    em.cancelCooldown(
                            p.getUniqueId(), ce.getId());

                    p.sendActionBar(Component.text(
                            "Hãy nhìn vào mục tiêu hoặc mặt đất!"));

                    return;
                }

                Location center = enemy != null
                        ? enemy.getLocation().clone()
                        : block.getLocation().add(.5, 1, .5);

                int duration = Math.min(160,
                        Math.max(10, numberInt(parts, 1, 80)));

                SkillDamage.Cast cast = hits.percent(p, .25);

                new BukkitRunnable() {
                    int age;

                    @Override
                    public void run() {
                        if (age >= duration
                                || !p.isOnline()
                                || p.isDead()
                                || !p.getWorld().equals(center.getWorld())
                                || !world.isChunkLoaded(
                                center.getBlockX() >> 4,
                                center.getBlockZ() >> 4)) {

                            cancel();
                            return;
                        }

                        age += 10;

                        world.spawnParticle(
                                Particle.DRAGON_BREATH,
                                center.clone().add(0, .6, 0),
                                18, 1.4, .4, 1.4, .025);

                        for (LivingEntity target :
                                around(p, center, 2.5 + lv * .4)) {

                            cast.hit(target, 1.5 + lv * .75);
                        }
                    }
                }.runTaskTimer(ec, 0L, 10L);

                world.playSound(center,
                        Sound.ENTITY_ENDER_DRAGON_SHOOT,
                        .7f, 1.2f);
            }

            case "OCEAN_EYES" -> {
                if (!p.isInWater()) return;

                p.addPotionEffect(new PotionEffect(
                        PotionEffectType.CONDUIT_POWER,
                        80, 0, true, false));

                p.addPotionEffect(new PotionEffect(
                        PotionEffectType.WATER_BREATHING,
                        80, 0, true, false));

                p.addPotionEffect(new PotionEffect(
                        PotionEffectType.NIGHT_VISION,
                        260, 0, true, false));

                SkillDamage.Cast cast = hits.percent(p, .10);

                for (LivingEntity enemy :
                        around(p, here, 3 + lv)) {

                    if (!(enemy instanceof Monster)
                            || !enemy.isInWater()) continue;

                    cast.hit(enemy, 2 + lv);

                    fx(enemy.getEyeLocation(),
                            Particle.SPLASH, 8);
                }
            }

            case "REVIVE" -> {
                double ratio = Math.max(.01,
                        Math.min(1, number(parts, 1, .50)));

                double hp = Math.max(1,
                        maxHealth(p) * ratio);

                p.setHealth(Math.min(maxHealth(p), hp));

                p.setFireTicks(0);
                p.setFallDistance(0);

                fx(p.getEyeLocation(),
                        Particle.TOTEM_OF_UNDYING, 40);

                world.playSound(here,
                        Sound.ITEM_TOTEM_USE, 1f, 1.2f);

                p.sendMessage("§6✦ " + ce.getDisplayName()
                        + " §ađã kích hoạt hồi sinh!");
            }

            case "CLEANSE" -> cleanse(p);

            case "BOOST_BUFFS" -> {
                for (PotionEffectType type : List.of(
                        PotionEffectType.STRENGTH,
                        PotionEffectType.SPEED,
                        PotionEffectType.REGENERATION)) {

                    PotionEffect old = p.getPotionEffect(type);

                    if (old == null || old.getAmplifier() >= 2) {
                        continue;
                    }

                    p.addPotionEffect(new PotionEffect(
                            type,
                            old.getDuration(),
                            old.getAmplifier() + 1,
                            old.isAmbient(),
                            old.hasParticles()));
                }
            }

            case "PHOENIX_SHOCKWAVE" -> {
                double radius = Math.min(12,
                        number(parts, 1, 10));

                double damage = number(parts, 2, 12);

                area(p, here, radius, damage, .25, true);

                world.spawnParticle(
                        Particle.FLAME,
                        here.clone().add(0, 1, 0),
                        60, 2.5, .7, 2.5, .08);

                world.playSound(here,
                        Sound.ENTITY_BLAZE_SHOOT, 1f, .7f);
            }

            case "SWORD_BARRAGE" -> {
                int count = Math.max(1,
                        Math.min(12,
                                numberInt(parts, 1, 8)
                                        - (3 - lv)));

                double damage = number(parts, 2, 7.0)
                        + (lv - 1) * 1.5;

                SkillDamage.Cast cast = hits.percent(p, .25);

                new BukkitRunnable() {
                    int fired;

                    @Override
                    public void run() {
                        if (fired >= count
                                || !p.isOnline()
                                || p.isDead()
                                || !p.getWorld().equals(world)) {

                            cancel();
                            return;
                        }

                        fired++;

                        Location start = p.getEyeLocation();

                        Vector direction = start.getDirection()
                                .rotateAroundY(Math.toRadians(
                                        (fired % 3 - 1) * 2.5));

                        RayTraceResult result = world.rayTrace(
                                start, direction, 24,
                                FluidCollisionMode.NEVER,
                                true, .35,
                                entity -> entity instanceof LivingEntity le
                                        && validTarget(p, le));

                        double length = result == null
                                ? 24.0
                                : result.getHitPosition()
                                .distance(start.toVector());

                        for (double d = .5; d < length; d += 1.5) {
                            Location point = start.clone()
                                    .add(direction.clone().multiply(d));

                            world.spawnParticle(
                                    Particle.END_ROD,
                                    point, 1, 0, 0, 0, 0);
                        }

                        if (result != null
                                && result.getHitEntity()
                                instanceof LivingEntity target) {

                            cast.hit(target, damage);

                            fx(target.getEyeLocation(),
                                    Particle.SWEEP_ATTACK, 2);
                        }

                        world.playSound(start,
                                Sound.ENTITY_PLAYER_ATTACK_SWEEP,
                                .5f, 1.6f);
                    }
                }.runTaskTimer(ec, 0L, 2L);
            }

            case "THANH_LONG_ORB" -> {
                if (em.cooldownUntil(
                        p.getUniqueId(), "thanh_long_orb")
                        <= System.currentTimeMillis()) {

                    em.startCooldown(
                            p.getUniqueId(),
                            "thanh_long_orb",
                            Math.max(3, 8 - lv));

                    launchThanhLongOrb(p, lv);
                }
            }

            case "CHU_TUOC_FIREBALLS" -> {
                if (em.cooldownUntil(
                        p.getUniqueId(), "chu_tuoc_orb")
                        <= System.currentTimeMillis()) {

                    em.startCooldown(
                            p.getUniqueId(),
                            "chu_tuoc_orb",
                            Math.max(2, 5 - lv));

                    launchChuTuocFireballs(p, lv);
                }
            }

            case "THIEN_NHAN_SCAN" -> {
                LivingEntity enemy = aim(p, 50);

                if (!(enemy instanceof Player other)
                        || !p.hasLineOfSight(other)) return;

                ItemStack weapon = other.getInventory()
                        .getItemInMainHand();

                String weaponName = equipmentName(weapon);

                String chestName = equipmentName(
                        other.getInventory().getChestplate());

                int hp = (int) Math.ceil(other.getHealth());

                p.sendActionBar(Component.text(
                        other.getName()
                                + " | HP: " + hp
                                + " | " + weaponName
                                + " | " + chestName));
            }

            case "TRUE_SIGHT" -> {
                double radius = Math.min(40,
                        number(parts, 1, 35));

                for (LivingEntity enemy :
                        around(p, here, radius)) {

                    if (!(enemy instanceof Player)
                            && !(enemy instanceof Monster)) {
                        continue;
                    }

                    enemy.removePotionEffect(
                            PotionEffectType.INVISIBILITY);

                    enemy.addPotionEffect(new PotionEffect(
                            PotionEffectType.GLOWING,
                            120, 0, true, false));
                }
            }

            case "THUONG_KHUNG_SLASH" -> {
                LivingEntity enemy = aim(p, 22);

                if (enemy == null) {
                    em.cancelCooldown(
                            p.getUniqueId(), ce.getId());

                    p.sendActionBar(Component.text(
                            "Thương Khung: Không tìm thấy mục tiêu!"));

                    return;
                }

                Location center = enemy.getLocation().clone();
                SkillDamage.Cast cast = hits.percent(p, .30);

                p.swingMainHand();

                world.playSound(center,
                        Sound.ITEM_TRIDENT_THUNDER, .8f, 1.4f);

                for (double y = 1; y <= 10; y += .5) {
                    Location point = center.clone().add(0, y, 0);

                    world.spawnParticle(
                            Particle.END_ROD,
                            point, 2, .08, .1, .08, .01);
                }

                later(8, () -> {
                    if (!p.isOnline() || p.isDead()
                            || !p.getWorld().equals(world)
                            || !world.isChunkLoaded(
                            center.getBlockX() >> 4,
                            center.getBlockZ() >> 4)) return;

                    fx(center, Particle.EXPLOSION, 3);

                    world.playSound(center,
                            Sound.ITEM_MACE_SMASH_GROUND,
                            1f, .8f);

                    for (LivingEntity target :
                            around(p, center, 3.5)) {

                        double before = target.getHealth()
                                + target.getAbsorptionAmount();

                        cast.hit(target, 8 + lv * 3);

                        if (target.isDead()
                                || target.getHealth()
                                + target.getAbsorptionAmount()
                                >= before) continue;

                        shredArmor(target, 3 + lv);

                        Vector velocity = target.getVelocity();
                        velocity.setY(.65 + lv * .10);

                        target.setVelocity(velocity);
                    }
                });
            }

            // Các hành động này đã được xử lý trực tiếp
            // trong EnchantManager hoặc listener chuyên biệt.
            // Không kích hoạt lần thứ hai tại đây.
            case "SOULBOUND",
                 "RANDOM_DAMAGE",
                 "DOUBLE_TRADE",
                 "NO_FALL_DAMAGE",
                 "DEFLECT_PROJECTILE",
                 "SNIPER_SHOT",
                 "TSAR_BOW_SHOT",
                 "UNBREAKABLE",
                 "MAX_HEALTH",
                 "AUTO_SMELT",
                 "MAGNET",
                 "EXP_BOOST",
                 "VEIN_MINE",
                 "MINE_3X3",
                 "HARVEST_3X3",
                 "BLOCKIFY",
                 "GAMBLE_ORE",
                 "MIDAS_TOUCH",
                 "DOUBLE_DROP",
                 "VAPORIZE_DROP",
                 "ROT_DROP",
                 "MULTI_SHOT" -> {
                // Handled by dedicated event listeners.
            }

            default -> {
                ec.getLogger().fine(
                        "Unknown enchant action: "
                                + cmd + " | " + ce.getId());
            }
        }
    }

    private static String equipmentName(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return "Trống";
        }

        ItemMeta meta = item.getItemMeta();

        if (meta != null && meta.hasDisplayName()) {
            return meta.getDisplayName();
        }

        return item.getType().name()
                .toLowerCase(Locale.ROOT)
                .replace('_', ' ');
    }
}
// END OF RESTOREDEFFECTS.JAVA
