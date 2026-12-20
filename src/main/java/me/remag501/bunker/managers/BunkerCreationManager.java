package me.remag501.bunker.managers;

import com.infernalsuite.asp.api.AdvancedSlimePaperAPI;
import com.infernalsuite.asp.loaders.file.FileLoader;
import me.remag501.core.api.task.TaskService;
import me.remag501.bunker.BunkerPlugin;
import me.remag501.bunker.core.BunkerInstance;
import me.remag501.bunker.core.BunkerInventory;
import me.remag501.bunker.service.*;
import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Logger;

public class BunkerCreationManager {

    private final TaskService taskService;
    private final Logger logger;
    private final ConfigManager bunkerConfig;
    private final BunkerConfigManager bunkerConfigManager;
    private final GeneratorService generatorService;
    private final HologramService hologramService;
    private final NpcService npcService;
    private final SchematicService schematicService;
    private final WorldGuardService worldGuardService;
    private final AdvancedSlimePaperAPI api;

    /** How long to wait for a cloned world to appear: 30 s. TaskService passes elapsed ticks. */
    private static final int WORLD_INIT_TIMEOUT_TICKS = 30 * 20;
    /** Delay between creating the worlds of one /bunkeradmin add batch: 3 s. */
    private static final int BATCH_INTERVAL_TICKS = 60;
    /** Delay after a new world's content is set up before it is unloaded again: 2 s. */
    private static final int UNLOAD_AFTER_SETUP_TICKS = 40;

    private final Set<UUID> runningTasks = new HashSet<>();

    public BunkerCreationManager(TaskService taskService, Logger logger, ConfigManager bunkerConfig, BunkerConfigManager bunkerConfigManager, GeneratorService generatorService,
                                 HologramService hologramService, NpcService npcService, SchematicService schematicService, WorldGuardService worldGuardService) {
        this.taskService = taskService;
        this.logger = logger;
        this.bunkerConfig = bunkerConfig;
        this.bunkerConfigManager = bunkerConfigManager;
        this.generatorService = generatorService;
        this.hologramService = hologramService;
        this.npcService = npcService;
        this.schematicService = schematicService;
        this.worldGuardService = worldGuardService;
        this.api = AdvancedSlimePaperAPI.instance();
        refreshBunkerCount();
    }

    // ---------------- Bunker Assignment & Config Access ----------------

    public boolean hasBunker(UUID playerId) {
        return bunkerConfig.getConfig().contains(getPlayerBasePath(playerId) + ".world");
    }

    public void reloadBunkerConfig() {
        bunkerConfig.reload(); // reloads from disk
        refreshBunkerCount();
    }

    public int getAssignedBunkers() {
        return bunkerConfig.getConfig().getInt("assignedBunkers");
    }

    public int getTotalBunkers() {
        return bunkerConfig.getConfig().getInt("totalBunkers");
    }

    /**
     * Recounts bunkers from the worlds that exist on disk and records the result as
     * {@code totalBunkers}/{@code assignedBunkers} in bunkers.yml. Logs players whose bunker world
     * doesn't exist.
     */
    public BunkerInventory.Summary refreshBunkerCount() {
        BunkerInventory.Summary summary = BunkerInventory.summarize(existingBunkerIndices(), getAssignments());
        int storedTotal = getTotalBunkers();
        int storedAssigned = getAssignedBunkers();
        if (storedTotal != summary.total() || storedAssigned != summary.assigned()) {
            logger.warning("bunkers.yml said totalBunkers=" + storedTotal + ", assignedBunkers=" + storedAssigned
                    + " but " + summary.total() + " bunker worlds exist (" + summary.assigned() + " owned). Corrected.");
            bunkerConfig.getConfig().set("totalBunkers", summary.total());
            bunkerConfig.getConfig().set("assignedBunkers", summary.assigned());
            bunkerConfig.save();
        }
        if (!summary.missingWorlds().isEmpty()) {
            logger.severe(summary.missingWorlds().size() + " player(s) own a bunker world that doesn't exist: "
                    + summary.missingWorlds() + ". /bunkeradmin add creates the lowest missing bunker_<n> first, "
                    + "which restores their world (empty, without upgrades).");
        }
        return summary;
    }

    /** Indices of the bunker_<n>.slime files in slime_worlds/. */
    private Set<Integer> existingBunkerIndices() {
        String[] files = new File(getDataFolder(), "slime_worlds").list();
        return files == null ? new HashSet<>() : BunkerInventory.indicesOf(List.of(files));
    }

    /** bunkers.yml player key → stored world name. */
    private Map<String, String> getAssignments() {
        Map<String, String> assignments = new LinkedHashMap<>();
        for (String key : bunkerConfig.getConfig().getKeys(false)) {
            if (key.equalsIgnoreCase("totalBunkers") || key.equalsIgnoreCase("assignedBunkers")) {
                continue;
            }
            String world = bunkerConfig.getConfig().getString(key + ".world");
            if (world != null && !world.isBlank()) {
                assignments.put(key, world);
            }
        }
        return assignments;
    }

    public BunkerConfigManager getConfigManger() {
        return bunkerConfigManager;
    }

    public boolean upgradeBunker(Player player, String bunkerLevel) {
        // Update bunker config to show upgrades
        UUID playerId = player.getUniqueId();
        String upgradesPath = getPlayerBasePath(playerId) + ".upgrades";
        List<String> upgrades = bunkerConfig.getConfig().getStringList(upgradesPath);
        if (!upgrades.contains(bunkerLevel)) {
            upgrades.add(bunkerLevel);
            bunkerConfig.getConfig().set(upgradesPath, upgrades);
            bunkerConfig.save();
        } else {
            return false;
        }

        // Get world and upgrade bunker
        String worldName = getWorldName(playerId);
        if (worldName == null || worldName.isBlank()) {
            return false;
        }

        World world = Bukkit.getWorld(worldName);
        if (world == null) {
            return false;
        }

        return upgradeBunkerWorld(world, bunkerLevel, player);
    }

    public boolean assignBunker(Player player) {
        UUID playerId = player.getUniqueId();

        // Check if own bunker or if enough exists
        if (hasBunker(playerId)) {
            return false;
        }

        // Only hand out a bunker world that exists on disk and that nobody owns.
        Map<String, String> assignments = getAssignments();
        Set<Integer> existing = existingBunkerIndices();
        OptionalInt free = BunkerInventory.nextToAssign(existing, assignments.values());
        if (free.isEmpty()) {
            return false;
        }

        String worldName = "bunker_" + free.getAsInt();

        // Update the config
        bunkerConfig.getConfig().set("totalBunkers", existing.size());
        bunkerConfig.getConfig().set("assignedBunkers", BunkerInventory.summarize(existing, assignments).assigned() + 1);
        bunkerConfig.getConfig().set(getPlayerBasePath(playerId) + ".world", worldName + ".slime");
        bunkerConfig.save();

        // Add generators to bunker (needs to belong to player)
        BunkerInstance bunkerInstance = bunkerConfigManager.getBunkerInstance("main");
        World world = Bukkit.getWorld(worldName);
        generatorService.createGenerator(player, world, bunkerInstance);

        return true;
    }

    public String getWorldName(UUID playerId) {
        String storedWorldName = bunkerConfig.getConfig().getString(getPlayerBasePath(playerId) + ".world");
        return normalizeStoredWorldName(storedWorldName);
    }

    public List<String> getKnownBunkerWorldNames() {
        List<String> worldNames = new java.util.ArrayList<>();

        for (String key : bunkerConfig.getConfig().getKeys(false)) {
            if (key.equalsIgnoreCase("totalBunkers") || key.equalsIgnoreCase("assignedBunkers")) {
                continue;
            }

            String worldName = bunkerConfig.getConfig().getString(key + ".world");
            if (worldName == null || worldName.isBlank()) {
                continue;
            }

            String normalized = normalizeStoredWorldName(worldName);
            if (normalized != null && !normalized.isBlank() && !worldNames.contains(normalized)) {
                worldNames.add(normalized);
            }
        }

        return worldNames;
    }

    public UUID getOwnerByWorldName(String worldName) {
        String normalizedTarget = normalizeStoredWorldName(worldName);
        if (normalizedTarget == null || normalizedTarget.isBlank()) {
            return null;
        }

        for (String key : bunkerConfig.getConfig().getKeys(false)) {
            if (key.equalsIgnoreCase("totalBunkers") || key.equalsIgnoreCase("assignedBunkers")) {
                continue;
            }

            String storedWorld = bunkerConfig.getConfig().getString(key + ".world");
            String normalizedStoredWorld = normalizeStoredWorldName(storedWorld);
            if (normalizedStoredWorld == null) {
                continue;
            }

            if (normalizedStoredWorld.equalsIgnoreCase(normalizedTarget)) {
                try {
                    return UUID.fromString(key);
                } catch (IllegalArgumentException ignored) {
                    // Ignore malformed keys; runtime config should be UUID-only now.
                }
            }
        }

        return null;
    }

    public void bootstrapRuntimeSystems(World world) {
        UUID ownerId = getOwnerByWorldName(world.getName());
        if (ownerId == null) {
            logger.warning("Could not resolve bunker owner for runtime bootstrap in world: " + world.getName());
            return;
        }

        bootstrapRuntimeSystems(world, ownerId);
    }

    public void bootstrapRuntimeSystems(World world, UUID ownerId) {

        applyWorldSettings(world);

        Set<String> levels;
        if (ownerId == null) {
            levels = new LinkedHashSet<>();
            levels.add("main");
        } else {
            levels = getAppliedLevels(ownerId);
            if (levels.isEmpty()) {
                levels.add("main");
            }
        }

        worldGuardService.setupBunkerFlags(world);

        for (String level : levels) {
            BunkerInstance instance = bunkerConfigManager.getBunkerInstance(level);
            if (instance == null) {
                logger.warning("Skipping runtime bootstrap level '" + level + "' for " + world.getName() + " (missing in config). ");
                continue;
            }

            npcService.addNpc(world.getName(), instance);
            hologramService.addHologram(instance, world);
                // generatorService.rehydrateGenerators(world, ownerId, instance);
                // NOTE: generator rehydration is disabled until generator issues are diagnosed
        }
    }


    /**
     * Tear down session-based systems (NPCs, Holograms) when a bunker world is unloading.
     */
    public void teardownRuntimeSystems(World world) {

        UUID ownerId;
        if (world.getName().equalsIgnoreCase("bunker_preview")) {
            ownerId = null;
        } else {
            ownerId = getOwnerByWorldName(world.getName());
            if (ownerId == null) {
                logger.warning("Could not resolve bunker owner for teardown in world: " + world.getName());
                return;
            }
        }

        Set<String> levels;
        if (ownerId == null) {
            levels = new LinkedHashSet<>();
            levels.add("main");
        } else {
            levels = getAppliedLevels(ownerId);
            if (levels.isEmpty()) {
                levels.add("main");
            }
        }

        for (String level : levels) {

            BunkerInstance instance = bunkerConfigManager.getBunkerInstance(level);
            if (instance == null) continue;

            logger.info("reaching teardown for level " + level + " in world " + world.getName());

            // Remove NPC clones and hologram clones created during the session
            npcService.removeSessionNpcs(world.getName());
            hologramService.removeSessionHolograms(instance, world.getName());
        }

        logger.info("Teardown of runtime systems completed for " + world.getName());
    }
    private Set<String> getAppliedLevels(UUID ownerId) {
        Set<String> levels = new LinkedHashSet<>();
        levels.add("main");

        String upgradesPath = getPlayerBasePath(ownerId) + ".upgrades";
        List<String> upgrades = bunkerConfig.getConfig().getStringList(upgradesPath);
        levels.addAll(upgrades);
        return levels;
    }

    private String getPlayerBasePath(UUID playerId) {
        return playerId.toString();
    }

    private String normalizeStoredWorldName(String storedWorldName) {
        if (storedWorldName == null || storedWorldName.isBlank()) {
            return null;
        }
        return storedWorldName.endsWith(".slime")
                ? storedWorldName.substring(0, storedWorldName.length() - 6)
                : storedWorldName;
    }

    // ---------------- Bunker World Creation ----------------

    /**
     * Starts creating {@code count} new bunker worlds, one every 3 seconds. A world counts once its
     * file is saved; the count is then recomputed from the files on disk.
     *
     * @return true if the batch was started
     */
    public boolean addBunkers(int count, CommandSender sender) {
        if (!(sender instanceof Player)) {
            sender.sendMessage("Only players can run this command.");
            return false;
        }

        Player player = (Player) sender;
        UUID playerId = player.getUniqueId();

        if (runningTasks.contains(playerId)) {
            player.sendMessage(ChatColor.RED + "A bunker creation task is already running.");
            return false;
        }

        runningTasks.add(playerId);

        int[] started = {0};
        int[] saved = {0};
        boolean[] failed = {false};
        Set<Integer> inProgress = new HashSet<>();

        // 'elapsed' is TaskService's tick count; the logic runs every BATCH_INTERVAL_TICKS.
        taskService.subscribe(playerId, "bunker-batch", 0, BATCH_INTERVAL_TICKS, (elapsed) -> {
            if (failed[0]) {
                sender.sendMessage(ChatColor.RED + "Bunker creation failed (see console). Created "
                        + saved[0] + "/" + count + " bunkers; stopping.");
                runningTasks.remove(playerId);
                return true;
            }

            if (started[0] >= count) {
                if (!inProgress.isEmpty()) {
                    return false; // wait for the last world to be saved
                }
                sender.sendMessage(ChatColor.GREEN + "Successfully created " + saved[0] + " bunkers. "
                        + refreshBunkerCount().total() + " bunkers exist.");
                runningTasks.remove(playerId);
                return true; // Terminate the task
            }

            Set<Integer> taken = new HashSet<>(existingBunkerIndices());
            taken.addAll(inProgress);
            int index = BunkerInventory.nextToCreate(taken);
            String worldName = "bunker_" + index;

            started[0]++;
            inProgress.add(index);
            player.sendMessage(ChatColor.GRAY + "Generating " + worldName + "... (" + started[0] + "/" + count + ")");
            createBunkerWorld(worldName, ok -> {
                inProgress.remove(index);
                if (ok) {
                    saved[0]++;
                    refreshBunkerCount();
                } else {
                    failed[0] = true;
                }
            });

            return false; // Continue to next interval
        });

        return true;
    }

    /**
     * Clones the template into a new slime world (the preview, which is never saved).
     *
     * @return false if the world could not be created
     */
    public boolean createBunkerWorld(String worldName) {
        boolean[] ok = {true};
        createBunkerWorld(worldName, result -> ok[0] = result);
        return ok[0];
    }

    /**
     * Clones the template into a new slime world, saves it, and sets up its content. A bunker world
     * (not the preview) is unloaded again once its content is in place.
     *
     * @param onSaved called with true once the world's file is saved (immediately for the preview),
     *                or false if it couldn't be created or saved. Runs on the server thread.
     */
    public void createBunkerWorld(String worldName, Consumer<Boolean> onSaved) {
        logger.info("Initializing creation for: " + worldName);
        BunkerInstance bunkerInstance = bunkerConfigManager.getBunkerInstance("main");
        String templateWorldName = bunkerConfigManager.getTemplateWorldName();
        logger.info("Using template world: " + templateWorldName);

        if (templateWorldName == null || templateWorldName.isBlank()) {
            logger.severe("Config key 'templateWorldName' is missing or empty. Cannot clone bunker world: " + worldName);
            onSaved.accept(false);
            return;
        }

        if (!tryCreateAspWorld(worldName, templateWorldName, onSaved)) {
            logger.severe("ASP bunker world creation failed for '" + worldName + "'. No legacy backend fallback remains.");
            onSaved.accept(false);
            return;
        }

        boolean isPreview = worldName.equalsIgnoreCase("bunker_preview");

        // 2. Wait for the world to be loaded using TaskService
        // Owner: null (System task), Category: unique per world
        // Delay: 5 ticks, Interval: 10 ticks (0.5s)
        taskService.subscribe(BunkerPlugin.SYSTEM_ID, "world-init-" + worldName, 5, 10, (elapsed) -> {
            World world = Bukkit.getWorld(worldName);

            if (world != null) {
                setupWorldContent(world, bunkerInstance, () -> {
                    if (!isPreview) {
                        // Nobody is in a new bunker yet: don't keep it loaded (and in memory) until restart.
                        taskService.delay(UNLOAD_AFTER_SETUP_TICKS, () -> unloadIfEmpty(worldName));
                    }
                });
                return true; // Stop the task
            }

            // 'elapsed' counts ticks, not runs
            if (elapsed >= WORLD_INIT_TIMEOUT_TICKS) {
                logger.severe("Timed out waiting for world: " + worldName);
                return true;
            }

            logger.warning("World " + worldName + " not yet visible. Retrying...");
            return false; // Keep checking
        });
    }

    private void unloadIfEmpty(String worldName) {
        World world = Bukkit.getWorld(worldName);
        if (world == null || !world.getPlayers().isEmpty()) {
            return;
        }
        if (Bukkit.unloadWorld(world, true)) {
            logger.info("Unloaded newly created bunker world " + worldName);
        }
    }

    private boolean tryCreateAspWorld(String worldName, String templateWorldName, Consumer<Boolean> onSaved) {
        try {
            var templateWorld = api.getLoadedWorld(templateWorldName);

            if (templateWorld == null) {
                logger.warning("ASP template world '" + templateWorldName + "' is not loaded.");
                return false;
            }

            boolean isPreview = worldName.equalsIgnoreCase("bunker_preview");

            var loader = isPreview
                    ? null // No loader for preview
                    : new FileLoader(new File(getDataFolder(), "slime_worlds"));

            var clonedWorld = templateWorld.clone(worldName, loader);

            var instance = api.loadWorld(clonedWorld, true);
            if (instance == null) {
                logger.warning("ASP failed to load cloned world: " + worldName);
                return false;
            }

            if (isPreview) {
                onSaved.accept(true);
            } else {
                taskService.delay(1, () -> {
                    try {
                        api.saveWorld(clonedWorld);
                        onSaved.accept(true);
                    } catch (IOException e) {
                        // Without a file the world doesn't exist after a restart, so it must not count.
                        logger.severe("Could not save new bunker world '" + worldName + "': " + e.getMessage());
                        World loaded = Bukkit.getWorld(worldName);
                        if (loaded != null) {
                            Bukkit.unloadWorld(loaded, false);
                        }
                        onSaved.accept(false);
                    }
                });
            }

            return true;
        } catch (Throwable t) {
            logger.warning("ASP bunker world creation failed for '" + worldName + "': " + t.getMessage());
            return false;
        }
    }

    private File getDataFolder() {
//        return new File("bunker_worlds");
        Plugin plugin = Bukkit.getPluginManager().getPlugin("BGSBunker");
        return plugin.getDataFolder();
    }

    public void setupWorldContent(World world, BunkerInstance bunkerInstance, Runnable onDone) {
        String worldName = world.getName();

        Location spawn = world.getSpawnLocation();
        int chunkX = spawn.getBlockX() >> 4;
        int chunkZ = spawn.getBlockZ() >> 4;

        // Force the chunk to load and STAY loaded during setup
        world.setChunkForceLoaded(chunkX, chunkZ, true);

        // Use the standard getChunkAtAsync with a small delay
        world.getChunkAtAsync(spawn).thenAccept(chunk -> taskService.delay(1, () -> {
            // 1. Apply settings first
            applyWorldSettings(world);

            // 2. WorldGuard Phase
            worldGuardService.setupBunkerFlags(world);

            // 3. Citizens/Hologram Phase (no point now since these are added on world load)
//            npcService.addNPC(worldName, bunkerInstance);
//            hologramService.addHologram(bunkerInstance, world);

            // 4. Paste the schematic, then unforce the chunk so we don't leak memory with 100 worlds
            schematicService.addSchematic(bunkerInstance, worldName, () -> {
                world.setChunkForceLoaded(chunkX, chunkZ, false);
                logger.info("Successfully initialized all systems for " + worldName);
                onDone.run();
            });
        }));
    }

    private void applyWorldSettings(World world) {
        Location newSpawn = bunkerConfigManager.getSpawnLocation();
        world.setSpawnLocation(newSpawn);
        world.setDifficulty(Difficulty.PEACEFUL);
        world.setGameRule(GameRule.DO_MOB_SPAWNING, false);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
    }

    public boolean upgradeBunkerWorld(World world, String bunkerLevel, Player player) {
        // Get the BunkerInstance for the world
        BunkerInstance bunkerInstance = bunkerConfigManager.getBunkerInstance(bunkerLevel);
        if (bunkerInstance == null) {
            logger.warning("No bunker instance found for world: " + world.getName());
            return false;
        }

        // Add schematic
        schematicService.addSchematic(bunkerInstance, world.getName());

        // Add NPC
        npcService.addNpc(world.getName(), bunkerInstance);

        // Add generator
        generatorService.createGenerator(player, world, bunkerInstance);

        // Add hologram to world
        hologramService.addHologram(bunkerInstance, world);

        // Remove holograms from world
        hologramService.removeRemovalHolograms(bunkerInstance, world.getName());

        logger.info("Bunker in world " + world.getName() + " upgraded to level " + bunkerLevel + ".");
        return true;
    }
}
