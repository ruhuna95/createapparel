package com.rexhub.createapparel.client.screen;

import com.rexhub.createapparel.client.garment.ClientGarmentAssets;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.Vec3;
import com.rexhub.createapparel.init.ModItems;
import net.minecraft.world.item.Item;

public final class ShopPreviewChecks {
    private ShopPreviewChecks() {}

    public static void checkFaceCenters() {
        check(ModItems.GLASSES.get(), 26.40625f);
        check(ModItems.SUNGLASSES.get(), 26.40625f);
        check(ModItems.MASK.get(), 24.28125f);
    }

    private static void check(Item item, float expectedY) {
        var garment = ClientGarmentAssets.INSTANCE.resolve(item.getDefaultInstance()).orElseThrow();
        var center = ShopFacePreview.center(garment, new Vec3(0, 28, 0));
        if (Math.abs(center.x()) > .001f || Math.abs(center.y() - expectedY) > .001f || Math.abs(center.z() + 4.25f) > .001f)
            throw new AssertionError("Unexpected shop face center for " + item + ": " + center);
    }
}
