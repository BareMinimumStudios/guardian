package com.bareminimumstudios.guardian.command

import com.mojang.brigadier.builder.RequiredArgumentBuilder
import com.mojang.brigadier.tree.CommandNode
import net.minecraft.commands.suggestions.CustomSuggestion
import net.minecraft.server.permissions.PermissionProviderCheck
import com.mojang.brigadier.suggestion.Suggestions
import com.mojang.brigadier.suggestion.SuggestionsBuilder
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.suggestions.SuggestionProviders
import net.minecraft.server.level.ServerPlayer
import java.util.concurrent.CompletableFuture

/** Only offer private history suggestions for the actual player requesting completion. */
internal fun <T> RequiredArgumentBuilder<CommandSourceStack, T>.serverSuggestions(
    complete: (CommandSourceStack, SuggestionsBuilder) -> CompletableFuture<Suggestions>
) = suggests(SuggestionProviders.serverOnly { server, context, builder ->
    val player = context.source.entity() as? ServerPlayer
    if (player == null || server.playerList.getPlayer(player.uuid) !== player) Suggestions.empty()
    else complete(player.createCommandSourceStack(), builder)
})

/**
 * 26.4 serializes command visibility into the client tree. Guardian permissions
 * depend on the requesting player. Enforce the complete path at execution and
 * completion, even for children without a requirement of their own.
 */
internal fun guardedTree(
    node: CommandNode<CommandSourceStack>,
    parent: (CommandSourceStack) -> Boolean = { true }
): CommandNode<CommandSourceStack> {
    check(node.redirect == null) { "Guardian redirects require a separate permission check" }
    val allowed = { source: CommandSourceStack -> parent(source) && node.canUse(source) }
    val builder = node.createBuilder()
    builder.requires(PermissionProviderCheck.ALWAYS_PASS.cast<CommandSourceStack>())
    node.command?.let { command ->
        builder.executes { context ->
            if (allowed(context.source)) command.run(context) else 0
        }
    }
    if (builder is RequiredArgumentBuilder<CommandSourceStack, *>) {
        builder.suggestionsProvider?.let { provider ->
            val original = CustomSuggestion.unwrapOrThrow(provider)
            builder.suggests(SuggestionProviders.serverOnly { server, context, suggestions ->
                val player = context.source.entity() as? ServerPlayer
                if (player == null || server.playerList.getPlayer(player.uuid) !== player ||
                    !allowed(player.createCommandSourceStack())) Suggestions.empty()
                else original.generate(context, suggestions)
            })
        }
    }
    for (child in node.children) builder.then(guardedTree(child, allowed))
    return builder.build()
}
