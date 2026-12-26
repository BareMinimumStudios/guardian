package com.bareminimumstudios.guardian.command

import com.mojang.brigadier.CommandDispatcher
import net.minecraft.commands.CommandSourceStack
import net.minecraft.commands.Commands
import net.minecraft.network.chat.Component
import net.minecraft.commands.CommandSource
import net.minecraft.server.permissions.PermissionSet
import net.minecraft.world.phys.Vec2
import net.minecraft.world.phys.Vec3
import net.minecraft.commands.arguments.StringArgument
import net.neoforged.testframework.junit.EphemeralTestServerProvider
import kotlin.test.Test
import kotlin.test.assertEquals

class GuardedTreeTest {
    @Test fun recheckEveryParentOnExecution() {
        val server = EphemeralTestServerProvider.grabServer()
        val source = CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, server.overworld(),
            PermissionSet.NO_PERMISSIONS, Component.literal("test"), server)
        val dispatcher = CommandDispatcher<CommandSourceStack>()
        var parent = false
        var child = true
        var calls = 0
        val tree = Commands.literal("audit").requires { parent }
            .then(Commands.literal("change").requires { child }
                .then(Commands.argument("target", StringArgument.word()).executes { ++calls }))
        dispatcher.root.addChild(guardedTree(tree.build()))
        fun run() = dispatcher.execute("audit change test", source)
        assertEquals(0, run())
        parent = true
        assertEquals(1, run())
        child = false
        assertEquals(0, run())
        child = true
        parent = false
        assertEquals(0, run())
        assertEquals(1, calls)
    }
}
