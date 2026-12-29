package com.gtnewhorizons.marionettenh.client;

import java.util.function.Consumer;

import net.minecraft.util.IChatComponent;

/** Hands on every line the chat window prints, from its mixin. */
public final class ChatTrace {

    private static volatile Consumer<IChatComponent> listener;

    private ChatTrace() {}

    static void listen(Consumer<IChatComponent> to) {
        listener = to;
    }

    public static void onPrint(IChatComponent line) {
        Consumer<IChatComponent> to = listener;
        if (to == null || line == null) return;
        try {
            to.accept(line);
        } catch (RuntimeException e) {
            // A line that can't be read out must still be printed
        }
    }
}
