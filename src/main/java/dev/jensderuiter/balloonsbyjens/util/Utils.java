package dev.jensderuiter.balloonsbyjens.util;

import dev.jensderuiter.balloonsbyjens.BalloonsPlugin;
import dev.jensderuiter.balloonsbyjens.runner.BalloonRunner;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;

public class Utils {

    public static void checkBalloonRemovalOrAdd(Player player, ItemStack item) {
        ItemStack finalItem = item;
        new BukkitRunnable() {
            @Override
            public void run() {
                ItemStack item = finalItem;
                BalloonRunner runner = BalloonsPlugin.playerBalloons.get(player);
                if (runner != null && runner.head.isSimilar(item)) return;
                removeBalloon(runner);
                if (item == null) {
                    item = player.getInventory().getItemInMainHand();
                }
                if (item.getType() == Material.PLAYER_HEAD && item.getItemMeta().getLore() != null && item.getItemMeta().getLore().contains("Balloon")) {
                    BalloonRunner balloonRunner = new BalloonRunner(player, item);
                    player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, Integer.MAX_VALUE, 0, false, false, false));
                    balloonRunner.runTaskTimer(BalloonsPlugin.getInstance(), 0, 1);
                    BalloonsPlugin.playerBalloons.put(player, balloonRunner);
                    BalloonsPlugin.hitBoxMap.put(balloonRunner.getInteraction().getEntityId(), balloonRunner);
                }
            }
        }.runTaskLater(BalloonsPlugin.getInstance(), 1);
    }

    /** A particle plus optional spawn data (e.g. {@link Particle.DustOptions} for coloured DUST). */
    public static class ParticleEffect {
        public final Particle particle;
        public final Object data; // nullable; passed to spawnParticle when present

        public ParticleEffect(Particle particle, Object data) {
            this.particle = particle;
            this.data = data;
        }
    }

    /**
     * Maps a balloon's {@code effect} (from the balloons table, carried on the item) to a particle.
     * Accepts friendly aliases ("bubbles", "hearts", ...), a {@code dust:RRGGBB[:size]} spec for any
     * coloured dust, and, as a fallback, any raw Bukkit {@link Particle} enum name (data-less ones).
     * Returns null for no/unknown effect (the balloon just renders plainly).
     *
     * <p>Note: real water bubbles (Particle.BUBBLE) cannot render in air, so "bubbles" is faked with
     * pale-blue round DUST, which reads as bubbles and works anywhere.
     */
    public static ParticleEffect particleFor(String effect) {
        if (effect == null || effect.isEmpty()) return null;
        String key = effect.toLowerCase();

        if (key.equals("bubbles")) {
            return new ParticleEffect(Particle.DUST, new Particle.DustOptions(Color.fromRGB(180, 225, 255), 1.0f));
        }
        if (key.startsWith("dust:")) {
            return parseDust(effect.substring(5));
        }

        Particle particle;
        switch (key) {
            case "splash": case "water": particle = Particle.SPLASH; break;
            case "hearts": case "love": particle = Particle.HEART; break;
            case "flames": case "fire": particle = Particle.FLAME; break;
            case "smoke": particle = Particle.SMOKE; break;
            case "notes": case "music": particle = Particle.NOTE; break;
            case "clouds": case "cloud": particle = Particle.CLOUD; break;
            case "snow": case "snowflakes": particle = Particle.SNOWFLAKE; break;
            case "enchant": case "magic": particle = Particle.ENCHANT; break;
            case "portal": particle = Particle.PORTAL; break;
            case "soul": particle = Particle.SOUL; break;
            case "sparkle": case "endrod": particle = Particle.END_ROD; break;
            case "happy": particle = Particle.HAPPY_VILLAGER; break;
            case "crit": particle = Particle.CRIT; break;
            default:
                try {
                    particle = Particle.valueOf(effect.toUpperCase());
                } catch (IllegalArgumentException e) {
                    BalloonsPlugin.getInstance().getLogger().warning("Unknown balloon effect: " + effect);
                    return null;
                }
        }
        return new ParticleEffect(particle, null);
    }

    /** Parse a {@code RRGGBB[:size]} dust spec into a coloured-DUST effect. */
    private static ParticleEffect parseDust(String spec) {
        try {
            String[] parts = spec.split(":");
            int rgb = Integer.parseInt(parts[0].replace("#", ""), 16);
            float size = parts.length > 1 ? Float.parseFloat(parts[1]) : 1.0f;
            return new ParticleEffect(Particle.DUST, new Particle.DustOptions(Color.fromRGB(rgb), size));
        } catch (Exception e) {
            BalloonsPlugin.getInstance().getLogger().warning("Bad dust effect spec: dust:" + spec);
            return null;
        }
    }

    public static void removeBalloon(BalloonRunner runner) {
        if (runner != null) {
            Location popLocation = runner.getPopLocation();
            popLocation.getWorld().spawnParticle(Particle.CLOUD, popLocation, 5, 0, 0 ,0, 0.1);
            BalloonsPlugin.hitBoxMap.remove(runner.getInteraction().getEntityId());
            runner.destroy();
            runner.cancel();
            runner.player.removePotionEffect(PotionEffectType.SLOW_FALLING);
            BalloonsPlugin.playerBalloons.remove(runner.player);
        }
    }

}
