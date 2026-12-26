package com.bareminimumstudios.guardian.platform.minecraft

import java.nio.ByteBuffer
import net.minecraft.SharedConstants
import net.minecraft.world.item.Item
import com.bareminimumstudios.guardian.domain.BinaryPayload
import com.bareminimumstudios.guardian.domain.ItemStackSnapshot
import com.bareminimumstudios.guardian.domain.ResourceId
import net.minecraft.core.HolderLookup
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.*
import net.minecraft.resources.RegistryOps
import net.minecraft.world.item.ItemStack
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** Registry-aware item codec. Call capture/restore on the logical server thread only. */
object MinecraftItemSnapshotter {
    private val HEADER = byteArrayOf('G'.code.toByte(), 'I'.code.toByte(), 'T'.code.toByte(), 'M'.code.toByte(), 2) + ByteBuffer.allocate(4).putInt(SharedConstants.getCurrentVersion().dataVersion().version()).array()
    private const val MAX_ENCODED_BYTES = 1024 * 1024
    private const val MAX_DECODED_BYTES = 8L * 1024 * 1024

    /** A single inventory read can reuse canonical default-item payloads, never patched components. */
    internal class CaptureBatch(private val registries: HolderLookup.Provider) {
        private val defaults = HashMap<Item, ItemStackSnapshot>()
        fun capture(stack: ItemStack): ItemStackSnapshot {
            if (stack.isEmpty) return ItemStackSnapshot.EMPTY
            if (!stack.componentsPatch.isEmpty) return MinecraftItemSnapshotter.capture(stack, registries)
            val cached = defaults[stack.item]
            if (cached != null) return cached.copy(count = stack.count)
            val snapshot = MinecraftItemSnapshotter.capture(stack, registries)
            if (defaults.size < 256) defaults[stack.item] = snapshot
            return snapshot
        }
    }

    fun capture(stack: ItemStack, registries: HolderLookup.Provider): ItemStackSnapshot {
        if (stack.isEmpty) return ItemStackSnapshot.EMPTY
        // Disk codecs omit transient components. Reject such patches rather than claim a complete snapshot.
        val patch = stack.componentsPatch.split()
        require(patch.added().keySet().none { it.codec() == null } && patch.removed().none { it.codec() == null }) {
            "Item has a nonpersistent component patch that cannot be audited losslessly"
        }
        val tag = ItemStack.CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, registries), stack.copyWithCount(1)).orThrow
        require(tag is CompoundTag) { "Item codec did not produce a compound" }
        tag.remove("count")
        val output = ByteArrayOutputStream()
        output.write(HEADER)
        NbtIo.writeCompressed(canonical(tag) as CompoundTag, output)
        val bytes = output.toByteArray()
        require(bytes.size <= MAX_ENCODED_BYTES) { "Item snapshot exceeds the encoded size limit" }
        // Also enforce the read budget at capture time so every successful snapshot can be restored.
        decodeTag(bytes)
        return ItemStackSnapshot(ResourceId.parse(BuiltInRegistries.ITEM.getKey(stack.item).toString()), stack.count, BinaryPayload.of(bytes))
    }

    fun restore(snapshot: ItemStackSnapshot, registries: HolderLookup.Provider): ItemStack {
        if (snapshot.isEmpty) return ItemStack.EMPTY
        val bytes = checkNotNull(snapshot.itemData).copyBytes()
        val restored = ItemStack.CODEC.parse(RegistryOps.create(NbtOps.INSTANCE, registries), decodeTag(bytes)).orThrow
        require(ResourceId.parse(BuiltInRegistries.ITEM.getKey(restored.item).toString()) == snapshot.itemId) {
            "Item payload identity does not match its snapshot"
        }
        restored.count = snapshot.count
        return restored
    }

    internal fun decodeTag(bytes: ByteArray): CompoundTag {
        require(bytes.size in (HEADER.size + 1)..MAX_ENCODED_BYTES) { "Invalid item snapshot size" }
        require(bytes.copyOfRange(0, HEADER.size).contentEquals(HEADER)) { "Unsupported Guardian item payload format/version" }
        return ByteArrayInputStream(bytes, HEADER.size, bytes.size - HEADER.size).use {
            NbtIo.readCompressed(it, NbtAccounter.create(MAX_DECODED_BYTES))
        }
    }

    // Compound iteration order must not create false changes; list order remains meaningful.
    private fun canonical(tag: Tag): Tag = when (tag) {
        is CompoundTag -> CompoundTag().also { output -> tag.keySet().sorted().forEach { output.put(it, canonical(checkNotNull(tag.get(it)))) } }
        is ListTag -> ListTag().also { output -> tag.forEach { output.add(canonical(it)) } }
        else -> tag.copy()
    }
}
