package me.remag501.bunker.listeners;

import com.artillexstudios.axvaults.guis.VaultSelector;
import com.artillexstudios.axvaults.vaults.VaultManager;
import com.artillexstudios.axvaults.vaults.VaultPlayer;
import me.remag501.core.api.event.EventService;
import me.remag501.core.api.task.TaskService;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;

import java.util.EnumSet;
import java.util.Set;

public class OpenContainer {

    // Storage blocks that open the player's AxVaults selector instead (plus every shulker box colour).
    private static final Set<Material> VAULT_TRIGGER_BLOCKS = EnumSet.of(
            Material.CHEST, Material.TRAPPED_CHEST, Material.BARREL, Material.ENDER_CHEST
    );

    // Workstation menus that can't be used inside a bunker.
    private static final Set<Material> BLOCKED_MENUS = EnumSet.of(
            Material.SMITHING_TABLE, Material.BREWING_STAND, Material.ENCHANTING_TABLE,
            Material.ANVIL, Material.CHIPPED_ANVIL, Material.DAMAGED_ANVIL, Material.GRINDSTONE, Material.FURNACE,
            Material.HOPPER, Material.DROPPER
    );

    public OpenContainer(EventService eventService, TaskService taskService) {
        eventService.subscribe(PlayerInteractEvent.class)
                .filter(event -> event.getAction() == Action.RIGHT_CLICK_BLOCK)
                .filter(event -> event.getClickedBlock() != null)
                .filter(event -> event.getClickedBlock().getWorld().getName().startsWith("bunker_"))
                .handler(event -> {
                    Block clickedBlock = event.getClickedBlock();
                    Material type = clickedBlock.getType();

                    if (VAULT_TRIGGER_BLOCKS.contains(type) || type.name().contains("SHULKER_BOX")) {
                        event.setCancelled(true);
                        Player player = event.getPlayer();

                        // If the player's vaults aren't loaded yet, AxVaults completes this future on its
                        // own database thread. Opening an inventory there is unsafe, so hop back to the
                        // main thread first. Cached vaults complete immediately on the main thread.
                        VaultManager.getPlayer(player).thenAccept(vaultPlayer -> {
                            if (Bukkit.isPrimaryThread()) {
                                openVaultSelector(player, vaultPlayer);
                            } else {
                                taskService.delay(1, () -> openVaultSelector(player, vaultPlayer));
                            }
                        });
                        return;
                    }

                    if (BLOCKED_MENUS.contains(type)) {
                        event.setCancelled(true);
                        event.getPlayer().sendMessage("§c§l(!) §cYou can't use that in a bunker world.");
                    }
                });
    }

    private static void openVaultSelector(Player player, VaultPlayer vaultPlayer) {
        if (player.isOnline()) {
            new VaultSelector(player, vaultPlayer).open();
        }
    }

}
