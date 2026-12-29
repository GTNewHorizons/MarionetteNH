package com.gtnewhorizons.marionettenh.mixins;

import javax.annotation.Nonnull;

import com.gtnewhorizon.gtnhmixins.builders.IMixins;
import com.gtnewhorizon.gtnhmixins.builders.MixinBuilder;

public enum Mixins implements IMixins {

    RENDER_LIST(new MixinBuilder("render-list: see every special renderer draw")
        .addClientMixins("MixinTileEntityRendererDispatcher")
        .setPhase(Phase.EARLY)),
    CHAT_EVENTS(
        new MixinBuilder("events: see the chat lines client code prints itself").addClientMixins("MixinGuiNewChat")
            .setPhase(Phase.EARLY)),
    INPUT_LOCK(new MixinBuilder("input-lock: keep the game from grabbing or warping the mouse")
        .addClientMixins("MixinMouseHelper")
        .setPhase(Phase.EARLY)),
    LOGIN_RACE(new MixinBuilder("world: keep a new connection until its channel is up, so a join can't hang")
        .addCommonMixins("MixinNetworkSystem")
        .setPhase(Phase.EARLY));

    private final MixinBuilder builder;

    Mixins(MixinBuilder builder) {
        this.builder = builder;
    }

    @Nonnull
    @Override
    public MixinBuilder getBuilder() {
        return builder;
    }
}
