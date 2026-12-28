package com.rexhub.createapparel.client.garment;

import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedGarment;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.Vec3;
import com.rexhub.createapparel.client.garment.RuntimeGarmentTextureCache.TextureReference;
import com.rexhub.createapparel.garment.HangerGarments;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;

public record HangerGarment(ResolvedGarment garment, Vec3 attachment, float depth, double lift,
                            List<TextureReference> textures) {
    private static final int CAPACITY = 256;
    private static final LinkedHashMap<Key, HangerGarment> CACHE = new LinkedHashMap<>(32, .75F, true);

    private record Key(Item item, @Nullable CompoundTag tag) {}

    @Nullable
    public static HangerGarment prepare(ItemStack stack) {
        if (stack.isEmpty()) return null;
        var tag = com.rexhub.createapparel.item.ItemData.read(stack);
        var found = CACHE.get(new Key(stack.getItem(), tag));
        if (found != null) return found;
        var garment = ClientGarmentAssets.INSTANCE.resolve(stack).orElse(null);
        if (garment == null) return null;
        var parts = garment.parts();
        var prepared = new HangerGarment(garment, FlatGarmentGeometry.hangerAttachmentPoint(parts),
                FlatGarmentGeometry.cachedHanger(parts).scaleZ(), HangerGarments.displayLift(garment.definition()),
                parts.stream().map(part -> RuntimeGarmentTextureCache.reference(
                        part.model(), part.textures(), garment.data())).toList());
        if (CACHE.size() >= CAPACITY) CACHE.remove(CACHE.keySet().iterator().next());
        CACHE.put(new Key(stack.getItem(), tag == null ? null : tag.copy()), prepared);
        return prepared;
    }

    static void clear() {
        CACHE.clear();
    }
}
