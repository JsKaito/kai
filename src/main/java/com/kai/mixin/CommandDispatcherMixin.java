package com.kai.mixin;

import com.kai.features.qol.TabCompletion;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/**
 * The chat's command suggestions, like SkyHanni's MixinCommandDispatcher: for /ahs, /bz, /call, /gfs... the mod's
 * own suggestions replace the server's (Hypixel gives none for those).
 */
@Mixin(value = CommandDispatcher.class, remap = false)
public abstract class CommandDispatcherMixin<S> {
    @Inject(
        method = "getCompletionSuggestions(Lcom/mojang/brigadier/ParseResults;I)Ljava/util/concurrent/CompletableFuture;",
        at = @At("HEAD"),
        cancellable = true
    )
    private void kai$suggestions(ParseResults<S> parse, int cursor, CallbackInfoReturnable<CompletableFuture<Suggestions>> cir) {
        String input = parse.getReader().getString();
        if (cursor < 0 || cursor > input.length()) return;
        SuggestionsBuilder builder = TabCompletion.suggest(input.substring(0, cursor));
        if (builder != null) cir.setReturnValue(builder.buildFuture());
    }
}
