package com.bareminimumstudios.guardian.checkpoint

import com.bareminimumstudios.guardian.command.serverSuggestions
import com.mojang.brigadier.suggestion.Suggestions
import com.bareminimumstudios.guardian.GuardianRuntime
import com.bareminimumstudios.guardian.command.CheckpointCommandFilters
import com.bareminimumstudios.guardian.permission.PermissionService
import net.minecraft.commands.arguments.StringArgument
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.commands.suggestions.SuggestionContext
import net.minecraft.network.chat.Component
import java.util.UUID

/** Separate backup authority; these commands never fall back to transfer history or radius queries. */
internal object InventoryCheckpointCommands {
    fun node(permissions:PermissionService,runtime:()->GuardianRuntime?) = Commands.literal("inventory")
        .requires { permissions.has(it,"guardian.inventory",3) }
        .executes { context -> result(runtime()?.checkpoints()?.list(context.source,"")) }
        .then(Commands.literal("list")
            .executes { context -> result(runtime()?.checkpoints()?.list(context.source,"")) }
            .then(Commands.argument("filters",StringArgument.greedyString())
                .serverSuggestions { sender,builder ->
                    val start=builder.input.lastIndexOf(' ').plus(1).coerceAtLeast(builder.start)
                    val choices=if(runtime()?.checkpoints()?.permitted(sender)==true)
                        CheckpointCommandFilters.suggestions(builder.input.substring(start),sender.server.playerList.players.map { it.gameProfile.name }) else emptyList()
                    SuggestionContext.suggest(choices,builder.createOffset(start))
                }
                .executes { context -> result(runtime()?.checkpoints()?.list(context.source,StringArgument.getString(context,"filters"))) }))
        .then(Commands.literal("snapshot").requires { permissions.has(it,"guardian.inventory.snapshot",3) }
            .then(Commands.argument("player",StringArgument.greedyString())
                .serverSuggestions { sender,builder ->
                    val choices=if(runtime()?.checkpoints()?.permitted(sender)==true)
                        sender.server.playerList.players.map { "u:${it.gameProfile.name}" } else emptyList()
                    SuggestionContext.suggest(choices,builder)
                }
                .executes { context -> result(runtime()?.checkpoints()?.capture(context.source,StringArgument.getString(context,"player"))) }))
        .then(Commands.literal("view").then(Commands.argument("checkpoint",StringArgument.word())
            .serverSuggestions { sender,builder -> runtime()?.checkpoints()?.suggestIds(sender,builder) ?: Suggestions.empty() }
            .executes { context -> id(context.source,StringArgument.getString(context,"checkpoint")) { result(runtime()?.checkpoints()?.view(context.source,it)) } }))
        .then(Commands.literal("restore").requires { permissions.has(it,"guardian.inventory.restore",4) }
            .executes { context -> context.source.sendSystemMessage(Component.literal("Use /guardian inventory restore preview <checkpoint>, apply <checkpoint>, confirm <token>, reconcile, repair <operation UUID>, or cancel. Full snapshot replacement can recreate items moved elsewhere."));0 }
            .then(Commands.literal("preview").then(Commands.argument("checkpoint",StringArgument.word())
                .serverSuggestions { sender,builder -> runtime()?.checkpoints()?.suggestIds(sender,builder) ?: Suggestions.empty() }
                .executes { context -> id(context.source,StringArgument.getString(context,"checkpoint")) { result(runtime()?.checkpoints()?.preview(context.source,it)) } }))
            .then(Commands.literal("apply").then(Commands.argument("checkpoint",StringArgument.word())
                .serverSuggestions { sender,builder -> runtime()?.checkpoints()?.suggestIds(sender,builder) ?: Suggestions.empty() }
                .executes { context -> id(context.source,StringArgument.getString(context,"checkpoint")) { value ->
                    val current=runtime();val service=current?.checkpoints()
                    if(service?.permitted(context.source,true)!=true)0 else result(current.onlineItems()?.requestCheckpointRestore(context.source,value,service.limits))
                } }))
            .then(Commands.literal("confirm").then(Commands.argument("token",StringArgument.word())
                .serverSuggestions { sender,builder -> SuggestionContext.suggest(runtime()?.onlineItems()?.confirmationSuggestions(sender) ?: emptyList(),builder) }
                .executes { context -> result(runtime()?.onlineItems()?.confirmCheckpointRestore(context.source,StringArgument.getString(context,"token"))) }))
            .then(Commands.literal("reconcile").executes { context -> if(runtime()?.checkpoints()?.permitted(context.source,true)==true)result(runtime()?.onlineItems()?.reconcile(context.source)) else 0 })
            .then(Commands.literal("repair").then(Commands.argument("operation",StringArgument.word()).executes { context -> if(runtime()?.checkpoints()?.permitted(context.source,true)==true)result(runtime()?.onlineItems()?.reconcile(context.source,StringArgument.getString(context,"operation"))) else 0 }))
            .then(Commands.literal("cancel").executes { context -> if(runtime()?.checkpoints()?.permitted(context.source,true)==true)result(runtime()?.onlineItems()?.cancel(context.source)) else 0 }))

    private fun result(value:Boolean?)=if(value==true)1 else 0
    private fun id(source:CommandSourceStack,value:String,run:(UUID)->Int):Int {
        val id=runCatching { UUID.fromString(value).also { require(it.toString().equals(value,true)) } }.getOrNull()
        if(id==null) { source.sendFailure(Component.literal("Use a full checkpoint UUID from /guardian inventory list."));return 0 }
        return run(id)
    }
}
