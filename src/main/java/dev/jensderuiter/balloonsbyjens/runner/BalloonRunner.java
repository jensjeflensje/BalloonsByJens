package dev.jensderuiter.balloonsbyjens.runner;

import dev.jensderuiter.balloonsbyjens.BalloonsPlugin;
import dev.jensderuiter.balloonsbyjens.util.Utils;
import lombok.Getter;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Allay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Random;

public class BalloonRunner extends BukkitRunnable {

    // Height above moveLocation at which the head visually centers
    private static final double VISUAL_Y = 3.1;
    // The HEAD transform renders the skull ~0.35 below the entity origin
    private static final double DISPLAY_Y = VISUAL_Y + 0.35;
    private static final float HITBOX_WIDTH = 0.6f;
    private static final float HITBOX_HEIGHT = 0.6f;
    // An Interaction's origin is the bottom-center of its box
    private static final double HITBOX_Y = VISUAL_Y - HITBOX_HEIGHT / 2.0;

    public Player player;
    public ItemStack head;
    private ItemDisplay display;

    @Getter
    private Interaction interaction;
    // Only mobs can hold a lead, so an inert invisible mob inside the
    // balloon anchors the rope between the player and the balloon
    private Allay leashAnchor;
    private Location playerLocation;
    public Location moveLocation;

    private final Random random = new Random();
    private int ticks = 0;
    private float currentYaw = 0;
    private float targetYaw = 0;
    private float lastMoveYaw = 0;

    // Optional decorative particle effect carried on the balloon item (PDC "balloonsbyjens:effect",
    // set by whatever hands out the balloon, e.g. the lobby's Balloon man, from the balloons table).
    private static final NamespacedKey EFFECT_KEY = NamespacedKey.fromString("balloonsbyjens:effect");
    private Utils.ParticleEffect effect;
    private int effectTick = 0;

    public BalloonRunner(Player player, ItemStack head) {
        this.player = player;
        this.head = head;
        this.effect = resolveEffect(head);

        initBalloon();
    }

    /** The particle effect this balloon item carries, or null for a plain balloon. */
    private static Utils.ParticleEffect resolveEffect(ItemStack head) {
        if (head == null || EFFECT_KEY == null) return null;
        ItemMeta meta = head.getItemMeta();
        if (meta == null) return null;
        String name = meta.getPersistentDataContainer().get(EFFECT_KEY, PersistentDataType.STRING);
        return Utils.particleFor(name);
    }

    @Override
    public void run() {
        // Non-persistent entities are discarded on chunk unload, and the follow
        // math is meaningless across worlds: respawn next to the player instead.
        if (!this.display.isValid()
                || !this.interaction.isValid()
                || !this.leashAnchor.isValid()
                || !this.display.getWorld().equals(player.getWorld())) {
            respawn();
            return;
        }

        Location location = player.getLocation();

        moveLocation = this.display.getLocation().subtract(0, DISPLAY_Y, 0);
        Vector vector = location.toVector().subtract(moveLocation.toVector());
        vector.multiply(0.3);
        moveLocation = moveLocation.add(vector);

        double speed = Math.sqrt(vector.getX() * vector.getX() + vector.getZ() * vector.getZ());

        // Only nudge the heading while the balloon is actually being dragged:
        // pick a small random turn when it starts moving, changes direction,
        // or every so often while in motion. The player's facing is ignored.
        if (speed > 0.03) {
            float moveYaw = (float) Math.toDegrees(Math.atan2(-vector.getX(), vector.getZ()));
            boolean directionChanged = Math.abs(wrapDegrees(moveYaw - lastMoveYaw)) > 20f;
            lastMoveYaw = moveYaw;

            if (directionChanged || this.ticks >= 20) {
                targetYaw = wrapDegrees(currentYaw + random.nextInt(41) - 20);
                this.ticks = 0;
            }
            this.ticks++;
        } else {
            // Hovering in place: stop accumulating impulses and hold the
            // current heading instead of drifting anywhere
            this.ticks = 0;
            targetYaw = currentYaw;
        }

        // Ease toward the random target so the turn reads as a lazy swing
        float turn = wrapDegrees(targetYaw - currentYaw) * 0.1f;
        currentYaw = wrapDegrees(currentYaw + Math.max(-6f, Math.min(6f, turn)));

        // Tip the head away from the direction it is being dragged,
        // rotating around the horizontal axis perpendicular to the movement
        Quaternionf lean = new Quaternionf();
        if (speed > 0.001) {
            double axisX = -vector.getZ() / speed;
            double axisZ = vector.getX() / speed;
            // The transformation is applied in the display's yaw-rotated
            // frame, so bring the world-space axis into local space first
            double yawRad = Math.toRadians(currentYaw);
            lean.rotationAxis(
                    (float) Math.toRadians(speed * 50),
                    (float) (axisX * Math.cos(yawRad) + axisZ * Math.sin(yawRad)),
                    0f,
                    (float) (-axisX * Math.sin(yawRad) + axisZ * Math.cos(yawRad))
            );
        }
        this.display.setInterpolationDelay(0);
        this.display.setTransformation(new Transformation(
                new Vector3f(),
                lean,
                new Vector3f(1f, 1f, 1f),
                new Quaternionf()
        ));

        moveLocation.setYaw(currentYaw);
        moveLocation.setPitch(0);
        teleport(moveLocation);

        // Decorative effect particles around the balloon head, throttled to keep the volume sane.
        if (effect != null && effectTick++ % 8 == 0 && moveLocation.getWorld() != null) {
            Location at = moveLocation.clone().add(0, VISUAL_Y, 0);
            try {
                if (effect.data != null) {
                    at.getWorld().spawnParticle(effect.particle, at, 3, 0.2, 0.25, 0.2, 0.0, effect.data);
                } else {
                    at.getWorld().spawnParticle(effect.particle, at, 3, 0.2, 0.25, 0.2, 0.0);
                }
            } catch (Exception e) {
                // A particle needing extra data we don't supply would throw every tick: warn once + disable.
                BalloonsPlugin.getInstance().getLogger().warning(
                        "Disabling balloon effect particle " + effect.particle + ": " + e.getMessage());
                effect = null;
            }
        }
    }

    // Wrap an angle to (-180, 180] so easing always takes the short way around
    private static float wrapDegrees(float angle) {
        angle %= 360f;
        if (angle > 180f) angle -= 360f;
        if (angle < -180f) angle += 360f;
        return angle;
    }

    public void destroy() {
        this.display.remove();
        this.interaction.remove();
        this.leashAnchor.remove();
    }

    public Location getPopLocation() {
        if (moveLocation == null) return player.getLocation();
        return moveLocation.clone().add(0, VISUAL_Y, 0);
    }

    private void respawn() {
        BalloonsPlugin.hitBoxMap.remove(this.interaction.getEntityId());
        destroy();
        initBalloon();
        BalloonsPlugin.hitBoxMap.put(this.interaction.getEntityId(), this);
    }

    private void teleport(Location location) {
        this.display.teleport(location.clone().add(0, DISPLAY_Y, 0));
        this.interaction.teleport(location.clone().add(0, HITBOX_Y, 0));
        this.leashAnchor.teleport(location.clone().add(0, HITBOX_Y, 0));
    }

    private void initBalloon() {
        this.playerLocation = player.getLocation();
        this.currentYaw = this.playerLocation.getYaw();

        ItemMeta meta = this.head.getItemMeta();
        meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        this.head.setItemMeta(meta);

        this.display = playerLocation.getWorld().spawn(playerLocation, ItemDisplay.class, entity -> {
            entity.setItemStack(this.head);
            entity.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.HEAD);
            entity.setBillboard(Display.Billboard.FIXED);
            // Match the client's fixed 3-tick interpolation for mobs, so the
            // head stays in lockstep with the lead's endpoint (the allay)
            entity.setTeleportDuration(3);
            entity.setInterpolationDuration(1);
            entity.setPersistent(false);
            entity.setInvulnerable(true);
        });

        this.interaction = playerLocation.getWorld().spawn(playerLocation, Interaction.class, entity -> {
            entity.setInteractionWidth(HITBOX_WIDTH);
            entity.setInteractionHeight(HITBOX_HEIGHT);
            entity.setResponsive(true);
            entity.setPersistent(false);
        });

        // The allay's 0.35x0.6 hitbox fits inside the interaction box,
        // so all clicks still land on the interaction
        this.leashAnchor = playerLocation.getWorld().spawn(playerLocation, Allay.class, entity -> {
            entity.setAI(false);
            entity.setInvisible(true);
            entity.setSilent(true);
            entity.setInvulnerable(true);
            entity.setCollidable(false);
            entity.setGravity(false);
            entity.setRemoveWhenFarAway(false);
            entity.setPersistent(false);
        });
        this.leashAnchor.setLeashHolder(this.player);
    }
}
