package com.bareminimumstudios.guardian.platform.minecraft

import com.bareminimumstudios.guardian.domain.*
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecartContainer

/** Immutable audit views only. This does not grant an entity inventory any rollback capability. */
object MinecartInventorySnapshotter {
    fun owner(cart:AbstractMinecartContainer,level:ServerLevel):ItemSlotOwner.EntityContainer? {
        if(cart.level()!==level || cart.isRemoved || level.getEntity(cart.uuid)!==cart)return null
        val p=cart.blockPosition()
        return ItemSlotOwner.EntityContainer(ResourceId.parse(level.dimension().identifier().toString()),cart.uuid,ResourceId.parse(BuiltInRegistries.ENTITY_TYPE.getKey(cart.type).toString()),BlockPosition(p.x,p.y,p.z))
    }
}
