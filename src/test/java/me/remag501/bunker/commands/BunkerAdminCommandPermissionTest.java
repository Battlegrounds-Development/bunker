package me.remag501.bunker.commands;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * /bgs bunkeradmin calls this executor and tab completer directly (BGSCore's CommandManager), so
 * plugin.yml's {@code permission: bunker.admin} on /bunkeradmin doesn't protect that route. The
 * executor must check {@code bunker.admin} itself.
 *
 * <p>The command's dependencies are null: a refused sender must never reach them.
 */
class BunkerAdminCommandPermissionTest {

    private ServerMock server;
    private BunkerAdminCommand executor;
    private final Command command = new Command("bgs") {
        @Override
        public boolean execute(CommandSender sender, String label, String[] args) {
            return true;
        }
    };

    @BeforeEach
    void setUp() {
        server = MockBukkit.mock();
        executor = new BunkerAdminCommand(null, null, null, null);
    }

    @AfterEach
    void tearDown() {
        MockBukkit.unmock();
    }

    @Test
    void nonOpIsRefusedEverySubcommand() {
        PlayerMock player = server.addPlayer();
        for (String sub : List.of("add", "preview", "migrate", "upgrade", "playerupgrade", "tp", "reload", "unknown")) {
            assertTrue(executor.onCommand(player, command, "bunkeradmin", new String[]{sub, "5", "farm"}));
            assertEquals("§cYou don't have permission to use this command.", player.nextMessage(), sub);
        }
    }

    @Test
    void nonOpGetsNoTabCompletion() {
        PlayerMock player = server.addPlayer();
        assertEquals(List.of(), executor.onTabComplete(player, command, "bunkeradmin", new String[]{""}));
        assertEquals(List.of(), executor.onTabComplete(player, command, "bunkeradmin", new String[]{"tp", ""}));
        assertEquals(List.of(), executor.onTabComplete(player, command, "bunkeradmin", new String[]{"tp", "player", ""}));
    }

    @Test
    void opGetsTabCompletion() {
        PlayerMock player = server.addPlayer();
        player.setOp(true);
        assertTrue(executor.onTabComplete(player, command, "bunkeradmin", new String[]{""}).contains("playerupgrade"));
    }
}
