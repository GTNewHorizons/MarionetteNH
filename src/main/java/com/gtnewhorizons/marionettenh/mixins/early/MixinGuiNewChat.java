package com.gtnewhorizons.marionettenh.mixins.early;

import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.util.IChatComponent;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.gtnewhorizons.marionettenh.client.ChatTrace;

@Mixin(GuiNewChat.class)
public abstract class MixinGuiNewChat {

    /** Forge's chat event only fires for lines from the server, not for what client code prints itself. */
    @Inject(method = "printChatMessageWithOptionalDeletion", at = @At("HEAD"))
    private void marionette$seeLine(IChatComponent line, int id, CallbackInfo ci) {
        ChatTrace.onPrint(line);
    }
}
