package dev.jensderuiter.balloonsbyjens.event;

import dev.jensderuiter.balloonsbyjens.BalloonsPlugin;
import dev.jensderuiter.balloonsbyjens.runner.BalloonRunner;
import dev.jensderuiter.balloonsbyjens.util.Utils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

public class OnBalloonPop implements Listener {

    @EventHandler
    public void onBalloonPop(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player)) return;
        if (!(event.getEntity() instanceof Interaction)) return;
        Player player = (Player) event.getDamager();
        Interaction victim = (Interaction) event.getEntity();
        if (player.getInventory().getItemInMainHand().getType() != Material.ARROW) return;

        BalloonRunner balloonRunner = BalloonsPlugin.hitBoxMap.get(victim.getEntityId());
        if (balloonRunner == null) return;

        victim.getWorld().playSound(
                victim.getLocation(),
                Sound.BLOCK_METAL_PRESSURE_PLATE_CLICK_OFF,
                1f,
                0.7f
        );
        Utils.removeBalloon(balloonRunner);
    }

}
