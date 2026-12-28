package com.rexhub.createapparel.client.advertisement;

import com.mojang.logging.LogUtils;
import com.rexhub.createapparel.advertisement.AdvertisementScenes;
import com.rexhub.createapparel.apparel.ArmProfile;
import com.rexhub.createapparel.photo.AdvertisingPhotoData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.world.level.block.entity.SkullBlockEntity;

import java.util.Map;
import java.util.UUID;

final class OfflineSkinChecks {
    private static final UUID ID = UUID.fromString(System.getProperty("apparel.photoSkin"));
    private static PhotoRenderCache.Skin first;

    @SuppressWarnings("unchecked")
    static boolean ready(Minecraft mc, String phase) throws Exception {
        if (mc.getConnection().getPlayerInfo(ID) != null) throw new AssertionError("Expected an absent player");
        var source = AdvertisementScenes.DEFAULTS.getFirst().displayPhoto();
        var photo = new AdvertisingPhotoData(ID, ID, ID, source.appearance(), source.age(),
                source.garments(), source.pose(), source.layout());
        PhotoRenderCache.image(photo, 1, 1);
        var field = PhotoRenderCache.class.getDeclaredField("SKINS");
        field.setAccessible(true);
        var skin = ((Map<UUID, PhotoRenderCache.Skin>) field.get(null)).get(ID);
        var profile = SkullBlockEntity.fetchGameProfile(ID).getNow(null);
        if (profile == null) return false;
        var expected = mc.getSkinManager().getOrLoad(profile.orElseThrow()).getNow(null);
        if (expected == null || !expected.texture().equals(skin.texture())) return false;
        if (!expected.secure() || expected.textureUrl() == null
                || (expected.model() == PlayerSkin.Model.SLIM) != (skin.arms() == ArmProfile.SLIM))
            throw new AssertionError("Profile does not match the cached skin");
        if (skin.accept(DefaultPlayerSkin.get(ID)) || skin.accept(null) || !expected.texture().equals(skin.texture()))
            throw new AssertionError("Lost valid skin on failed refresh");
        if (first == null) first = skin;
        if (phase.equals("reload") && skin != first || phase.equals("reconnect") && skin == first)
            throw new AssertionError("Unexpected skin cache lifetime");
        if (!FashionClientChecks.capture(photo, 1, 1, "offline-skin-" + phase + ".png")) return false;
        LogUtils.getLogger().info("PHOTO_SKIN_OK phase={} model={} texture={}", phase, skin.arms(), skin.texture());
        return true;
    }
}
