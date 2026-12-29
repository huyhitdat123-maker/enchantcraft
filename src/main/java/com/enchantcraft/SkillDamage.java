package com.enchantcraft;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.*;

public final class SkillDamage implements Listener {

    private final Map<UUID, Cast> projectiles = new HashMap<>();
    private Cast current;
    private UUID currentTarget;

    public final class Cast {

        private final UUID owner;
        private final double limit;
        private final boolean percentage;
        private final Map<UUID, Double> used = new HashMap<>();
        private final long expiry =
                System.currentTimeMillis() + 120_000;

        private Cast(Player p, double limit, boolean percentage) {
            this.owner = p.getUniqueId();
            this.limit = limit;
            this.percentage = percentage;
        }

        public void track(Entity entity) {
            projectiles.put(entity.getUniqueId(), this);
        }

        public void hit(LivingEntity enemy, double amount) {
            if (enemy == null || !enemy.isValid()
                    || enemy.isDead() || !Double.isFinite(amount)
                    || amount <= 0) return;

            Player p = Bukkit.getPlayer(owner);

            if (p == null || !p.isOnline() || p.isDead()
                    || !p.getWorld().equals(enemy.getWorld())) return;

            if (enemy instanceof Player target) {
                if (target.getGameMode() == GameMode.CREATIVE
                        || target.getGameMode() == GameMode.SPECTATOR) {
                    return;
                }

                if (!p.equals(target) && !target.getWorld().getPVP()) {
                    return;
                }

                amount = Math.min(amount, remaining(target));
                if (amount <= 0) return;
            }

            Cast previous = current;
            UUID previousTarget = currentTarget;

            try {
                current = this;
                currentTarget = enemy.getUniqueId();
                enemy.damage(amount, p);
            } finally {
                current = previous;
                currentTarget = previousTarget;
            }
        }

        private double remaining(Player target) {
            double cap = limit;

            if (percentage) {
                AttributeInstance attr =
                        target.getAttribute(Attribute.MAX_HEALTH);
                cap *= attr == null ? 20 : attr.getValue();
            }

            return Math.max(0,
                    cap - used.getOrDefault(
                            target.getUniqueId(), 0.0));
        }
    }

    public Cast fixed(Player p, double hp) {
        return new Cast(p, Math.max(0, hp), false);
    }

    public Cast percent(Player p, double fraction) {
        return new Cast(p,
                Math.min(1, Math.max(0, fraction)), true);
    }

    private Cast resolve(EntityDamageByEntityEvent event) {
        Cast projectile = projectiles.get(
                event.getDamager().getUniqueId());

        if (projectile != null) return projectile;

        if (current != null
                && current.owner.equals(event.getDamager().getUniqueId())
                && event.getEntity().getUniqueId().equals(currentTarget)) {
            return current;
        }

        return null;
    }

    public boolean isSkill(EntityDamageByEntityEvent event) {
        return resolve(event) != null;
    }

    @EventHandler(priority = EventPriority.LOWEST,
            ignoreCancelled = true)
    public void clamp(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player target)) return;

        Cast cast = resolve(event);
        if (cast == null) return;

        double available = cast.remaining(target);

        if (available <= 0) {
            event.setCancelled(true);
        } else if (event.getDamage() > available) {
            event.setDamage(available);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST,
            ignoreCancelled = true)
    public void finalClamp(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player target)) return;

        Cast cast = resolve(event);
        if (cast == null) return;

        double available = cast.remaining(target);

        if (available <= 0) {
            event.setCancelled(true);
        } else if (event.getFinalDamage() > available) {
            double ratio = available / event.getFinalDamage();
            event.setDamage(event.getDamage() * ratio);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR,
            ignoreCancelled = true)
    public void record(EntityDamageByEntityEvent event) {
        if (!(event.getEntity() instanceof Player target)) return;

        Cast cast = resolve(event);

        if (cast != null) {
            cast.used.merge(target.getUniqueId(),
                    Math.max(0, event.getFinalDamage()), Double::sum);
        }
    }

    public void cleanup() {
        long now = System.currentTimeMillis();

        projectiles.entrySet().removeIf(entry -> {
            Entity entity = Bukkit.getEntity(entry.getKey());
            return entity == null || !entity.isValid()
                    || entry.getValue().expiry <= now;
        });
    }

    public void clear() {
        projectiles.clear();
        current = null;
        currentTarget = null;
    }
}