package com.gtnewhorizons.marionettenh.command.table;

import static com.gtnewhorizons.marionettenh.command.ArgSpec.integer;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.number;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.string;

import com.gtnewhorizons.marionettenh.command.ArgSpec;

/** Arguments more than one group of commands takes. */
final class SharedArgs {

    private SharedArgs() {}

    static final ArgSpec TIMEOUT_30 = number("timeout", "Give up after this many seconds.").def(30L);

    /** A client fills in its player's before it asks the server, see ServerSideCommands. */
    static final ArgSpec DIM = integer(
        "dim",
        "Dimension. Default is the player's, or the overworld for a command sent straight to a server.");

    static final ArgSpec ROOT_PLAYER = string(
        "player",
        "With root player on the server, which one. Default is you, or the only player on a server.");

    /**
     * Where the world ends. Past it the client's collision walks every chunk on the way, and a tp to 1e300 froze the
     * game for good.
     */
    static final long WORLD_EDGE = 30_000_000L;
    /** Far beyond any build height, still small enough to fall from. */
    static final long WORLD_HEIGHT = 1_000_000L;

}
