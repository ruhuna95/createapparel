package com.rexhub.createapparel.client.advertisement;

import com.rexhub.createapparel.apparel.ArmProfile;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PhotoSkinTest {
    @Test
    void fallbackNeverReplacesResolvedTextureOrArmType() {
        var id = new UUID(12, 34);
        var skin = new PhotoRenderCache.Skin(id);
        for (var model : PlayerSkin.Model.values()) {
            var texture = ResourceLocation.withDefaultNamespace("skins/" + model.name().toLowerCase(java.util.Locale.ROOT));
            assertTrue(skin.accept(new PlayerSkin(texture, "https://textures.minecraft.net/texture/test",
                    null, null, model, true)));
            assertFalse(skin.accept(null));
            assertFalse(skin.accept(DefaultPlayerSkin.get(id)));
            assertEquals(texture, skin.texture());
            assertEquals(model == PlayerSkin.Model.SLIM ? ArmProfile.SLIM : ArmProfile.CLASSIC, skin.arms());
        }
    }
}
