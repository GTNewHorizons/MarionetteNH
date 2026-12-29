package com.gtnewhorizons.marionettenh.command.table;

import static com.gtnewhorizons.marionettenh.command.ArgSpec.bool;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.choice;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.integer;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.number;
import static com.gtnewhorizons.marionettenh.command.ArgSpec.string;
import static com.gtnewhorizons.marionettenh.command.table.SharedArgs.DIM;

import java.util.Arrays;
import java.util.List;

import com.gtnewhorizons.marionettenh.command.CommandSpec;
import com.gtnewhorizons.marionettenh.command.CommandTable;

/** Reading and changing the world on the server side. */
public final class WorldSpecs {

    private WorldSpecs() {}

    public static final List<CommandSpec> ALL = Arrays.asList(
        CommandSpec
            .of(
                "command",
                CommandTable.WORLD,
                "Run a server command as the console and get its output back directly. No player needed.")
            .arg(string("text", "Command, with or without the leading slash.").required())
            .returns(
                "result and output, the lines it printed. A warning when op or deop would pick the wrong UUID on an"
                    + " offline server. Fails when the command answered in red with result 0, the way vanilla and"
                    + " Forge say it failed: code unknown_command, no_permission, command_usage or command_failed,"
                    + " with output, result and the translation key.")
            .onDedicated()
            .example("marionette command --text \"/setblock 10 4 10 minecraft:stone\"")
            .build(),
        CommandSpec.of(
            "op",
            CommandTable.WORLD,
            "Op or deop a player with the UUID they really join with, which on an offline server is not the one vanilla op looks up.")
            .arg(string("player", "Player name.").required())
            .arg(bool("remove", "Deop instead.").def(Boolean.FALSE))
            .arg(number("timeout", "Wait this many seconds for the player to join first. 0 does it now.").def(0L))
            .returns(
                "player, uuid, online, onlineMode, op, and removed, older entries for that name with another UUID.")
            .onDedicated()
            .example("marionette op --player Developer --timeout 120")
            .build(),
        CommandSpec
            .of(
                "push-packet",
                CommandTable.WORLD,
                "Send a player's client a payload written by hand on a mod's FML channel, the way any server they join"
                    + " could, to prove what the client's handler accepts. The other direction of send-packet.")
            .arg(string("player", "Player name.").required())
            .arg(string("channel", "FML channel name.").required())
            .arg(string("parts", "JSON array of the payload in order, as send-packet takes it.").required())
            .arg(
                integer("count", "How many times to send it.").def(1L)
                    .range(1, 1000))
            .returns("channel, bytes (payload size), sent, and hex, the payload's first 256 bytes.")
            .onDedicated()
            .example(
                "marionette push-packet --player Developer --channel examplemod --parts '[\"byte:1\",\"utf:hello\"]'")
            .build(),
        CommandSpec.of(
            "weather",
            CommandTable.WORLD,
            "Set the weather and time of day, and hold them so rain or nightfall can't spoil a run of screenshots. With neither, holds what's there now.")
            .arg(choice("set", "Weather to switch to.", "clear", "rain", "thunder"))
            .arg(integer("time", "Time of day in ticks, 0 to 23999. 6000 is noon, 18000 midnight.").range(0, 23999))
            .arg(
                bool(
                    "hold",
                    "Keep it this way: the daylight cycle stops and the weather timers can't run out. false lets both run again.")
                        .def(Boolean.TRUE))
            .returns(
                "weather, time, held, and per dimension raining, thundering and the ticks left on each timer. A client snaps its own sky to match instead of fading."
                    + " With time, timeNow read back a few ticks later, and a warning when something set it back.")
            .onDedicated()
            .example("marionette weather --set clear --time 6000")
            .build(),
        CommandSpec
            .of(
                "safe",
                CommandTable.WORLD,
                "Make a test player safe in one go: creative, flying, full health, peaceful in every dimension, mob"
                    + " spawning off, and every hostile mob within the radius gone. Run it before driving a player,"
                    + " after a dimension change or respawn, and whenever state looks off. Same in a dev run, a full"
                    + " pack and on a dedicated server, no field names to get right.")
            .arg(string("player", "Player name. Default is the only player on."))
            .arg(
                integer("radius", "Kill hostile mobs this many blocks round the player.").def(64L)
                    .range(0, 256))
            .arg(
                bool(
                    "fly",
                    "Turn flying on when the player is in the air. On the ground the game turns it off by itself.")
                        .def(Boolean.TRUE))
            .returns(
                "player, gameMode, flying, onGround, health, difficulty, mobSpawning, killed (the mobs it removed), dimension,"
                    + " x, y, z, airBelow and overVoid, and warnings when there is no ground under the player. A client answers once its own state shows it too, or warns after 10 seconds. Fails with dead when they have to respawn first.")
            .onDedicated()
            .example("marionette safe")
            .build(),
        CommandSpec.of(
            "drop-connection",
            CommandTable.WORLD,
            "Cut a player's connection from the server's end, the way a lost network does, with whatever window they"
                + " have open left open. The server then runs its normal log out code. world --leave doesn't in"
                + " singleplayer, it stops the server instead, so use this to test what a log out saves.")
            .arg(string("player", "Player name. Default is the only player on."))
            .arg(
                choice(
                    "how",
                    "close ends it cleanly. reset breaks it off, so the client gets a connection error. silence is a"
                        + " pulled cable: nothing gets through any more and neither end is told, until each times out"
                        + " by itself after about 20 seconds. Those two need a dedicated server.",
                    "close",
                    "reset",
                    "silence").def("close"))
            .returns(
                "player, how, window (the container class they had open) and closed, false after silence. In"
                    + " singleplayer the world stops straight after, so load it again with world.")
            .onDedicated()
            .example("marionette drop-connection")
            .example("marionette @server drop-connection --player Developer --how silence")
            .build(),
        CommandSpec.of(
            "net-lag",
            CommandTable.WORLD,
            "Give a connection the lag of a real one, singleplayer included, for the bugs that need a slow answer:"
                + " double clicks, windows that close too late, ghost blocks and items. Every packet waits, and they"
                + " stay in order. With no arguments it says what's set. It lasts until off or the player leaves.")
            .arg(
                integer(
                    "ms",
                    "How long each packet waits. Both ways wait by default, so an answer takes twice this longer.")
                        .range(0, 10_000))
            .arg(
                integer("jitter", "Up to this many ms more, different for every packet. They then arrive in bunches.")
                    .range(0, 10_000))
            .arg(
                choice("way", "Lag only what this side has received, or sent.", "both", "received", "sent").def("both"))
            .arg(bool("off", "Take the lag away. Whatever is still waiting goes through at once.").def(Boolean.FALSE))
            .arg(
                choice(
                    "side",
                    "Which end does the waiting. client is this client's own connection, server is every player's, or"
                        + " the one player's. Default is client in a client, and server with player.",
                    "client",
                    "server"))
            .arg(string("player", "On the server, only this player's connection."))
            .returns(
                "side, and connections with player, ms and jitter, and while there's lag way and held (packets waiting"
                    + " right now).")
            .onDedicated()
            .example("marionette net-lag --ms 150 --jitter 50")
            .example("marionette @server net-lag --player Developer --ms 300 --way sent")
            .example("marionette net-lag --off")
            .build(),
        CommandSpec.of(
            "hurt",
            CommandTable.WORLD,
            "Damage or kill a player through the game's own damage code, armour, charms, graves and all. For death and"
                + " respawn bugs. The game's /kill only works on whoever sends it, and only for an operator.")
            .arg(string("player", "Player name. Default is the only player on."))
            .arg(number("amount", "Half hearts, before armour. Left out, enough to kill."))
            .arg(
                choice(
                    "source",
                    "What did it. Creative players only take outOfWorld, the void, which nothing protects from.",
                    "outOfWorld",
                    "generic",
                    "fall",
                    "lava",
                    "onFire",
                    "drown",
                    "starve",
                    "magic",
                    "wither",
                    "cactus").def("outOfWorld"))
            .returns(
                "player, source, taken, healthBefore, health and dead. taken is false when something cancelled it, as the"
                    + " game does for 3 seconds after joining or respawning, except for fall and outOfWorld. A dead"
                    + " player's client opens the death screen, click-at --text Respawn leaves it.")
            .onDedicated()
            .example("marionette hurt --source fall --amount 5")
            .build(),
        CommandSpec.of(
            "chunk-load",
            CommandTable.WORLD,
            "Hold chunks loaded with a Forge chunk ticket, so machines keep running on a server with nobody online."
                + " A dimension with no players and no tickets stops ticking entities and tile entities a minute after"
                + " it empties, and one ticket keeps every loaded chunk in that dimension ticking. Tickets are saved"
                + " with the world and come back after a restart, until released.")
            .arg(integer("x", "Block x inside the chunk to hold, with z. Default is where the player stands."))
            .arg(integer("z", "Block z, with x."))
            .arg(DIM)
            .arg(
                integer("radius", "Also hold this many chunks out on every side.").def(0L)
                    .range(0, 8))
            .arg(
                bool(
                    "release",
                    "Let the chunks go instead. Without x and z, everything Marionette holds, in every dimension.")
                        .def(Boolean.FALSE))
            .arg(bool("list", "Only list what Marionette holds.").def(Boolean.FALSE))
            .atMostOneOf("release", "list")
            .returns(
                "dim, chunk (the centre chunk), forced and alreadyHeld, or released, and held: per dimension the"
                    + " tickets and chunks Marionette holds.")
            .onDedicated()
            .example("marionette chunk-load --x -1560 --z 350 --radius 1")
            .build(),
        CommandSpec.of(
            "chunk",
            CommandTable.WORLD,
            "Look at one chunk on the server without loading it: whether it's loaded and what keeps it so. Unload it,"
                + " send it to the client again, or note what loads it. For bugs that need a chunk to go away and come"
                + " back.")
            .arg(integer("x", "Block x inside the chunk, with z. Default is where the player stands."))
            .arg(integer("z", "Block z, with x."))
            .arg(DIM)
            .arg(
                bool(
                    "unload",
                    "Save and unload it the way the game does, then wait to see whether something loads it again."
                        + " Refused with chunk_in_use while a player has it in view or a ticket holds it.")
                            .def(Boolean.FALSE))
            .arg(
                integer("settle-ticks", "With unload, how long to watch for it coming back.").def(20L)
                    .range(0, 1200))
            .arg(
                number(
                    "timeout",
                    "With unload, give up after this many seconds. A pack with Hodgepodge holds on to a chunk for 30"
                        + " seconds after generating it, one that was saved before goes at once.").def(45L))
            .arg(
                bool(
                    "resend",
                    "Send it to every player who has it in view, tile entities included, as if they had just come near.")
                        .def(Boolean.FALSE))
            .arg(
                bool("follow", "Keep a log of each time it loads, with the code that asked for it, and unloads.")
                    .def(Boolean.FALSE))
            .arg(bool("forget", "Stop following it.").def(Boolean.FALSE))
            .atMostOneOf("unload", "resend", "follow", "forget")
            .returns(
                "loaded, populated, tiles, unloading, keptBy (players, tickets by mod, spawn) and log when it's"
                    + " followed. With unload: unloaded, loadedNow and log, where a load has the stack that asked for"
                    + " it. With resend: players and sent.")
            .onDedicated()
            .example("marionette chunk --x 3000 --z 3000 --unload")
            .build(),
        CommandSpec.of(
            "block",
            CommandTable.WORLD,
            "Read a block and its tile entity from the server, and in a client compare it with what the client has.")
            .arg(integer("x", "Block x. Default is what the crosshair is on."))
            .arg(integer("y", "Block y."))
            .arg(integer("z", "Block z."))
            .arg(DIM)
            .arg(bool("nbt", "Include tile entity NBT.").def(Boolean.TRUE))
            .arg(
                bool("load", "Load the chunk if it isn't. With false, an unloaded one fails with not_loaded.")
                    .def(Boolean.TRUE))
            .returns(
                "block, meta, tile class, nbt, a gt summary when it's a GT machine and parts for a multipart, with ProjectRed wires and gates decoded: colour, signal or bundled channels, connections as directions, gate type, front and which inputs and outputs are on. In a client also client and sync, the NBT keys that differ between the two sides. A container's Items usually do, since a client is only sent those through an open screen.")
            .onDedicated()
            .example("marionette block --x 10 --y 4 --z 10")
            .build(),
        CommandSpec
            .of(
                "scan",
                CommandTable.WORLD,
                "Count the blocks in a cube and list its tile entities. Doesn't load chunks.")
            .arg(integer("x", "Centre x. Default is the player."))
            .arg(integer("y", "Centre y."))
            .arg(integer("z", "Centre z."))
            .arg(DIM)
            .arg(
                integer("radius", "Half the side of the cube.").def(8L)
                    .range(0, 64))
            .arg(
                integer("limit", "Most block types and most tile entities to list.").def(60L)
                    .range(1, 2000))
            .returns("counts by block@meta, tiles with positions, and how many columns were in unloaded chunks.")
            .onDedicated()
            .example("marionette scan --radius 16")
            .build(),
        CommandSpec
            .of(
                "peek",
                CommandTable.WORLD,
                "Read any field or call a getter on a live object by path. Replaces writing a one-off probe class.")
            .arg(
                bool("load", "Load the chunk if it isn't. With false, an unloaded one fails with not_loaded.")
                    .def(Boolean.TRUE))
            .arg(
                string(
                    "path",
                    "Dotted path such as mMetaTileEntity.mEfficiency, list[0] or getStackInSlot(1). Call arguments are numbers, true or false, null, \"quoted text\", enum names, fluid:amount or a quoted modid:name@meta{nbt}*count for an item, and a varargs method takes its extra arguments as they are, like openRecipeGui(\"id\") or format(\"key\", 5). For a method that wants a live object there are @player, @player:Name, @world, @world:dim, @tile:x:y:z, @tile:x:y:z:dim, @server, @class:full.Name and @root, each with a path after it if need be: canInteractWith(@player), get(@root.field) or @class:full.Name#FIELD. 5b, 5s and 5L are a byte, short and long for a map key. Empty shows the root."))
            .arg(
                choice("root", "Where the path starts.", "tile", "world", "server", "player", "mc", "screen", "class")
                    .def("tile"))
            .arg(string("class", "For root class, the class whose static members to read."))
            .arg(choice("side", "Which thread and world to read.", "server", "client").def("server"))
            .arg(
                integer("depth", "How many levels of object fields to expand.").def(1L)
                    .range(0, 4))
            .arg(integer("x", "Block x. Default is what the crosshair is on."))
            .arg(integer("y", "Block y."))
            .arg(integer("z", "Block z."))
            .arg(DIM)
            .arg(SharedArgs.ROOT_PLAYER)
            .returns(
                "value and its class. In the pack vanilla members have SRG names like field_71439_g, mod members keep theirs.")
            .onDedicated()
            .example("marionette peek --path mMetaTileEntity.mEfficiency")
            .build(),
        CommandSpec
            .of(
                "poke",
                CommandTable.WORLD,
                "Set a field on a live object by path: flip a config flag, force a machine's state, change a"
                    + " constant a test depends on. The write half of peek.")
            .arg(
                string(
                    "path",
                    "Dotted path to a field, array slot, list element or map value, such as mMetaTileEntity.mEfficiency or stacks[2]."))
            .arg(
                string(
                    "value",
                    "New value as text: a number, true or false, a string, an enum constant's name, a fluid as name:amount (water:1000), an item as modid:name@meta{nbt}*count, or null."))
            .arg(
                bool(
                    "undo",
                    "Put everything poked on this side back to what it was before its first poke, newest first."))
            .arg(bool("list", "List what --undo would put back."))
            .exactlyOneOf("path", "undo", "list")
            .arg(
                choice("root", "Where the path starts.", "tile", "world", "server", "player", "mc", "screen", "class")
                    .def("tile"))
            .arg(string("class", "For root class, the class whose static members to set."))
            .arg(choice("side", "Which thread and world to write on.", "server", "client").def("server"))
            .arg(
                integer("depth", "How many levels of object fields to expand in before and after.").def(1L)
                    .range(0, 4))
            .arg(integer("x", "Block x. Default is what the crosshair is on."))
            .arg(integer("y", "Block y."))
            .arg(integer("z", "Block z."))
            .arg(DIM)
            .arg(SharedArgs.ROOT_PLAYER)
            .returns(
                "owner, type, before and after. A warning for a static final field, whose users may have the old value compiled in."
                    + " --list: pokes, each path and its value before. --undo: undone, and gone for owners that no longer"
                    + " exist.")
            .onDedicated()
            .example("marionette poke --root class --class com.example.Config --path debugRender --value true")
            .build(),
        CommandSpec.of(
            "fill",
            CommandTable.WORLD,
            "Fill a box with a block, which 1.7.10 has no command for. Clears a test area or builds a floor or room in one go.")
            .arg(integer("x", "One corner's x.").required())
            .arg(integer("y", "One corner's y.").required())
            .arg(integer("z", "One corner's z.").required())
            .arg(integer("x2", "The opposite corner's x.").required())
            .arg(integer("y2", "The opposite corner's y.").required())
            .arg(integer("z2", "The opposite corner's z.").required())
            .arg(string("block", "Block as modid:name or modid:name@meta. air clears.").def("minecraft:air"))
            .arg(string("replace", "Only replace blocks whose id@meta matches this regex."))
            .arg(bool("hollow", "Only the outer shell gets the block, the inside becomes air.").def(Boolean.FALSE))
            .arg(DIM)
            .arg(
                bool(
                    "update",
                    "Then tell the blocks placed and their neighbours, as placing by hand does, so torches drop"
                        + " and redstone reacts.").def(Boolean.FALSE))
            .returns(
                "dim, block, meta, volume and changed. Neighbours aren't updated without update, so a torch stays up with its wall gone.")
            .onDedicated()
            .example("marionette fill --x 0 --y 4 --z 0 --x2 15 --y2 20 --z2 15")
            .build(),
        CommandSpec
            .of(
                "entities",
                CommandTable.WORLD,
                "List the entities in a cube, and optionally remove them. scan only sees blocks.")
            .arg(integer("x", "Centre x. Default is the player."))
            .arg(integer("y", "Centre y."))
            .arg(integer("z", "Centre z."))
            .arg(DIM)
            .arg(number("radius", "Half the side of the cube.").def(16L))
            .arg(string("class", "Only entities whose class or registered name matches this regex."))
            .arg(bool("nbt", "Include each entity's NBT.").def(Boolean.FALSE))
            .arg(bool("kill", "Remove the matching entities, players excepted.").def(Boolean.FALSE))
            .arg(
                integer("limit", "Most entities to list.").def(100L)
                    .range(1, 5000))
            .returns(
                "count, byClass and entities with id, class, type, name, position, health, the stack of a dropped item and nbt. killed with kill.")
            .onDedicated()
            .example("marionette entities --class EntityItem --kill")
            .build(),
        CommandSpec.of(
            "tp",
            CommandTable.WORLD,
            "Move a player anywhere, other dimensions included, with no portal or rocket. With only a dimension it goes to where a portal brings you there (the End's platform), else that world's spawn.")
            .arg(
                number("x", "World x, with z. Default is the dimension's spawn.")
                    .range(-SharedArgs.WORLD_EDGE, SharedArgs.WORLD_EDGE))
            .arg(
                number(
                    "y",
                    "World y. Default is the highest spot with a floor and room to stand, under the roof in the nether. Fails with no_ground over the void rather than dropping the player.")
                        .range(-SharedArgs.WORLD_HEIGHT, SharedArgs.WORLD_HEIGHT))
            .arg(number("z", "World z, with x.").range(-SharedArgs.WORLD_EDGE, SharedArgs.WORLD_EDGE))
            .arg(integer("dim", "Dimension to go to. Default is where the player is."))
            .arg(number("yaw", "Yaw in degrees."))
            .arg(number("pitch", "Pitch in degrees.").range(-90, 90))
            .arg(string("player", "Player name. Default is you, or the only player on a server."))
            .returns(
                "player, from, dim, x, y, z, yaw and pitch. In a client it answers once the client is in the new world.")
            .onDedicated()
            .example("marionette tp --dim -1")
            .build(),
        CommandSpec.of(
            "give",
            CommandTable.WORLD,
            "Put an exact stack in an exact slot, NBT included, and optionally in the hand. /give only finds the first free slot.")
            .arg(string("item", "Item as modid:name or modid:name@meta, as items prints it.").required())
            .arg(
                integer("count", "Stack size.").def(1L)
                    .range(1, 64 * 36))
            .arg(string("nbt", "Tag as /give writes it, such as {display:{Name:\"Test\"}}. A byte array is [B;1,2,3]."))
            .arg(integer("hotbar", "Hotbar slot 0 to 8 to put it in, which also selects it.").range(0, 8))
            .arg(integer("slot", "Inventory slot 0 to 35 to put it in, 0 to 8 being the hotbar.").range(0, 35))
            .arg(string("player", "Player name. Default is you, or the only player on a server."))
            .atMostOneOf("hotbar", "slot")
            .returns(
                "player, item, and slot and replaced when a slot was named, otherwise added and noRoomFor. With hotbar also"
                    + " held, whether the server has that slot selected, and clientKnows, whether the client has caught"
                    + " up with it (it waits up to 2s for that). A warning when they have a screen open.")
            .onDedicated()
            .example("marionette give --item gregtech:gt.metaitem.01@32600 --hotbar 0")
            .build(),
        CommandSpec.of(
            "use-item",
            CommandTable.WORLD,
            "Right-click a block face with an item as a fake player on the server. Places multiparts like ProjectRed wires and gates, and anything else with its own placement logic, with no player in the world.")
            .arg(string("item", "Item as modid:name or modid:name@meta, as items prints it.").required())
            .arg(integer("x", "Clicked block x.").required())
            .arg(integer("y", "Clicked block y.").required())
            .arg(integer("z", "Clicked block z.").required())
            .arg(
                choice(
                    "side",
                    "Face clicked. A wire on the floor is placed by clicking the up face of the block under it.",
                    "down",
                    "up",
                    "north",
                    "south",
                    "west",
                    "east").def("up"))
            .arg(
                number("yaw", "Player yaw in degrees, for placement that follows the player's facing. 0 faces south.")
                    .def(0L))
            .arg(
                number("pitch", "Player pitch in degrees.").def(0L)
                    .range(-90, 90))
            .arg(bool("sneak", "Sneak, so the clicked block isn't activated first.").def(Boolean.FALSE))
            .arg(DIM)
            .returns(
                "used, consumed, the clicked block and placedAt, the block next to the clicked face, with block, meta and tile class.")
            .onDedicated()
            .example(
                "marionette use-item --item ProjRed|Transmission:projectred.transmission.wire@9 --x 47 --y 95 --z 16 --dim 180")
            .build(),
        CommandSpec.of(
            "redstone",
            CommandTable.WORLD,
            "Redstone power at a block as machines and conduits see it: what reaches it from each side and what it gives out. With a second corner, every powered block in the box.")
            .arg(integer("x", "Block x, or one corner.").required())
            .arg(integer("y", "Block y.").required())
            .arg(integer("z", "Block z.").required())
            .arg(integer("x2", "Opposite corner x, to list every powered block in a box."))
            .arg(integer("y2", "Opposite corner y."))
            .arg(integer("z2", "Opposite corner z."))
            .arg(DIM)
            .returns(
                "For a block: powered, power (strongest input), strongPower, inputs per side with the block it comes from, and outputs per side. For a box: powered blocks with their power.")
            .onDedicated()
            .example("marionette redstone --x 28 --y 92 --z 11 --dim 180")
            .build(),
        CommandSpec.of("inv", CommandTable.WORLD, "List the slots of any tile entity's inventory, NBT included.")
            .arg(integer("x", "Block x.").required())
            .arg(integer("y", "Block y.").required())
            .arg(integer("z", "Block z.").required())
            .arg(DIM)
            .arg(integer("from", "First slot to list."))
            .arg(integer("to", "Last slot to list."))
            .arg(bool("all", "Include empty slots.").def(Boolean.FALSE))
            .arg(
                bool("load", "Load the chunk if it isn't. With false, an unloaded one fails with not_loaded.")
                    .def(Boolean.TRUE))
            .arg(
                choice(
                    "side",
                    "Also list the slots open from this side.",
                    "down",
                    "up",
                    "north",
                    "south",
                    "west",
                    "east"))
            .returns(
                "tile, size, stackLimit, filled, and slots, each with slot and item (id, meta, count and nbt). sideSlots with"
                    + " --side.")
            .onDedicated()
            .example("marionette inv --x 28 --y 92 --z 9 --dim 180")
            .build(),
        CommandSpec.of(
            "inv-set",
            CommandTable.WORLD,
            "Put an exact stack, NBT included, in one slot of any tile entity's inventory, or empty it. Resets a machine between test runs without a player.")
            .arg(integer("x", "Block x.").required())
            .arg(integer("y", "Block y.").required())
            .arg(integer("z", "Block z.").required())
            .arg(integer("slot", "Slot number, as inv lists them.").required())
            .arg(string("item", "Item as modid:name or modid:name@meta."))
            .arg(
                integer("count", "Stack size. The inventory's own limit is not applied.").def(1L)
                    .range(1, 1000000))
            .arg(string("nbt", "Tag as /give writes it, such as {heat:0}. A byte array is [B;1,2,3]."))
            .arg(bool("clear", "Empty the slot."))
            .arg(DIM)
            .exactlyOneOf("item", "clear")
            .returns("slot, before and after.")
            .onDedicated()
            .example(
                "marionette inv-set --x 28 --y 92 --z 9 --dim 180 --slot 0 --item gregtech:gt.540k_Space_Coolantcell --nbt {heat:0}")
            .build(),
        CommandSpec.of(
            "watch",
            CommandTable.WORLD,
            "Record a value every server tick and write a line only when it changes, to read a race between machines tick by tick afterwards. Lines are: server tick, watch name, value. Keeps going through tick-warp's extra ticks.")
            .arg(
                string(
                    "path",
                    "What to record, a peek path from the root, such as heat or getStackInSlot(4). Empty records the root itself."))
            .arg(bool("power", "Record the redstone power at x y z instead of a path.").def(Boolean.FALSE))
            .arg(
                choice("root", "Where the path starts, as in peek.", "tile", "world", "server", "player", "class")
                    .def("tile"))
            .arg(string("class", "For root class, the class whose static members to read."))
            .arg(integer("x", "Block x for root tile or power."))
            .arg(integer("y", "Block y."))
            .arg(integer("z", "Block z."))
            .arg(DIM)
            .arg(
                string(
                    "name",
                    "Name in the log and for --stop. Default w1, w2 and so on. Reusing a name replaces that watch."))
            .arg(
                integer("depth", "How deep to expand an object value, as in peek.").def(0L)
                    .range(0, 4))
            .arg(
                integer("every", "Only look every this many ticks.").def(1L)
                    .range(1, 72000))
            .arg(string("file", "Log file, relative to the game folder.").def("marionette/watch.log"))
            .arg(
                integer("max-lines", "Stop writing after this many lines.").def(200000L)
                    .range(1, 100000000))
            .arg(bool("stop", "Stop the watch called --name, or every watch.").def(Boolean.FALSE))
            .arg(SharedArgs.ROOT_PLAYER)
            .returns(
                "Adding: name, file and the first value. --stop: what stopped with its line counts. Neither path nor power: every running watch.")
            .onDedicated()
            .example("marionette watch --name heat --dim 180 --x 28 --y 92 --z 9 --path heat")
            .build(),
        CommandSpec.of(
            "record",
            CommandTable.WORLD,
            "Write a CSV row for every server tick until stopped, for a long run or a graph where perf's few seconds are too short. Columns: tick, ms since the start, tickMs, heapMb, gcCount and gcMs since the last row, players, then one for each watch running when it starts and one for each --threads regex. A recording doesn't count as using the game, so for a long one use keep.")
            .arg(bool("start", "Start recording with the defaults.").def(Boolean.FALSE))
            .arg(
                string(
                    "file",
                    "CSV file, relative to the game folder. Default is marionette/record.csv. Written over."))
            .arg(
                string(
                    "threads",
                    "Comma separated regexes of thread names. Each gets a cpuMs column, the CPU time its threads"
                        + " used in that tick. On Windows that only moves in 15.6 ms steps, so add up a few seconds."))
            .arg(
                integer("max-rows", "Stop after this many ticks.").def(1000000L)
                    .range(1, 10000000))
            .arg(bool("stop", "Stop recording.").def(Boolean.FALSE))
            .atMostOneOf("start", "stop")
            .returns(
                "file, rows, watches, threads with how many match, and tickMs with mean, p50, p95, p99 and max so far. With no start, file or threads: the same for what's being recorded, and recording.")
            .onDedicated()
            .example("marionette record --start --threads \"Server thread\"")
            .build(),
        CommandSpec.of(
            "snapshot",
            CommandTable.WORLD,
            "Save a box of blocks and tile entities to a file, to put back with restore. Without a name, lists the saved ones.")
            .arg(string("name", "Snapshot name, letters, digits, dot, dash and underscore."))
            .arg(integer("x", "One corner's x."))
            .arg(integer("y", "One corner's y."))
            .arg(integer("z", "One corner's z."))
            .arg(integer("x2", "The opposite corner's x."))
            .arg(integer("y2", "The opposite corner's y."))
            .arg(integer("z2", "The opposite corner's z."))
            .arg(DIM)
            .returns(
                "name, file, dim, from, to, volume, blocks (not air), tiles and bytes. Without a name: dir and snapshots.")
            .onDedicated()
            .example("marionette snapshot --name gates --dim 180 --x 26 --y 90 --z 3 --x2 48 --y2 101 --z2 20")
            .build(),
        CommandSpec.of(
            "restore",
            CommandTable.WORLD,
            "Put a snapshot back: every block, its meta and its tile entity, multipart tiles included. Blocks that hang off a neighbour are placed again until they stay, without dropping items. Neighbours are updated at the end and again two ticks later, once tile entities have set themselves up, and the reply waits for that. Entities are not touched.")
            .arg(string("name", "Snapshot name.").required())
            .arg(integer("x", "Put it here instead, lowest corner x."))
            .arg(integer("y", "Lowest corner y."))
            .arg(integer("z", "Lowest corner z."))
            .arg(integer("dim", "Dimension. Default is the one it was saved in."))
            .returns(
                "name, dim, from, to, blocksChanged, tilesRestored, and tilesFailed, missingBlocks or blocksThatWouldNotStay when something couldn't go back.")
            .onDedicated()
            .example("marionette restore --name gates")
            .build(),
        CommandSpec
            .of("items", CommandTable.WORLD, "Find items by display name or registry id, including every GT meta item.")
            .arg(string("search", "Regex on the display name, case insensitive."))
            .arg(string("id", "Regex on the registry name."))
            .arg(
                integer("limit", "Most items to return.").def(30L)
                    .range(1, 100000))
            .arg(
                integer("offset", "Skip this many matches first, for paging through a long list.").def(0L)
                    .range(0, Integer.MAX_VALUE))
            .atMostOneOf("search", "id")
            .returns(
                "matched (every match, before offset and limit) and items with key (id@meta, which is what recipes"
                    + " matches on), id, meta and name.")
            .example("marionette items --search \"Electric Piston\"")
            .build(),
        CommandSpec.of("recipes", CommandTable.WORLD, "Look recipes up in the live game and return them directly.")
            .arg(string("output", "Regex on the outputs, matched against id@meta and fluid names."))
            .arg(string("input", "Regex on the inputs."))
            .arg(string("map", "Regex on the GT recipe map name."))
            .arg(
                choice(
                    "source",
                    "Which recipes. fast is everything except NEI's handlers.",
                    "fast",
                    "all",
                    "vanilla",
                    "furnace",
                    "gt",
                    "nei").def("fast"))
            .arg(
                integer("limit", "Most recipes to return.").def(30L)
                    .range(1, 2000))
            .returns("recipes, matched (the total before limit) and problems.")
            .onDedicated()
            .example("marionette recipes --output gt.metaitem.01@32642")
            .build());
}
