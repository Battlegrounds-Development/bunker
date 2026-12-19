/*
 * COMPILE-ONLY STUB of the NextGens API (premium plugin by muhammaddaffa / blocksmithstudio).
 * NextGens is not published to any public Maven repository, so CI cannot download it.
 * This stub declares only the types and members bunker uses, with signatures matching the
 * real plugin. It is on the compile classpath only and is never packaged into the bunker jar;
 * at runtime the real NextGens plugin (plugin.yml depend: NextGens) provides these classes.
 * If bunker starts using more of the NextGens API, add the member here with the exact signature.
 */
package com.muhammaddaffa.nextgens.generators.managers;

import com.muhammaddaffa.nextgens.generators.ActiveGenerator;
import com.muhammaddaffa.nextgens.generators.Generator;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

public class GeneratorManager {

    public Generator getGenerator(String id) {
        throw new UnsupportedOperationException("compile-only stub");
    }

    public ActiveGenerator registerGenerator(Player owner, Generator generator, Block block) {
        throw new UnsupportedOperationException("compile-only stub");
    }
}
