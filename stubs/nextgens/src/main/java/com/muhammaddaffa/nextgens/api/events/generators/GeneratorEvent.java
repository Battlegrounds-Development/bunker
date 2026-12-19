/*
 * COMPILE-ONLY STUB of the NextGens API (premium plugin by muhammaddaffa / blocksmithstudio).
 * NextGens is not published to any public Maven repository, so CI cannot download it.
 * This stub declares only the types and members bunker uses, with signatures matching the
 * real plugin. It is on the compile classpath only and is never packaged into the bunker jar;
 * at runtime the real NextGens plugin (plugin.yml depend: NextGens) provides these classes.
 * If bunker starts using more of the NextGens API, add the member here with the exact signature.
 */
package com.muhammaddaffa.nextgens.api.events.generators;

import com.muhammaddaffa.nextgens.generators.Generator;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

public class GeneratorEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    public GeneratorEvent(Generator generator) {
        throw new UnsupportedOperationException("compile-only stub");
    }

    public Generator getGenerator() {
        throw new UnsupportedOperationException("compile-only stub");
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }

    @Override
    public boolean isCancelled() {
        throw new UnsupportedOperationException("compile-only stub");
    }

    @Override
    public void setCancelled(boolean cancelled) {
        throw new UnsupportedOperationException("compile-only stub");
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }
}
