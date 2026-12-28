package com.rexhub.createapparel.client.screen;

import com.rexhub.createapparel.client.garment.ClientGarmentAssets.Face;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.ResolvedGarment;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.Rotation;
import com.rexhub.createapparel.client.garment.ClientGarmentAssets.Vec3;
import com.rexhub.createapparel.client.garment.FlatGarmentGeometry;
import com.rexhub.createapparel.client.garment.GarmentElementGeometry;
import com.rexhub.createapparel.client.garment.RuntimeGarmentTextureCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.joml.Vector3f;

final class ShopFacePreview {
    private ShopFacePreview() {}

    static Vec3 center(ResolvedGarment garment, Vec3 fallback) {
        var min = new Vector3f(Float.POSITIVE_INFINITY);
        var max = new Vector3f(Float.NEGATIVE_INFINITY);
        var textures = Minecraft.getInstance().getTextureManager();
        for (var part : garment.parts()) {
            var id = RuntimeGarmentTextureCache.get(part.model(), part.textures(), garment.data());
            if (!(textures.getTexture(id) instanceof DynamicTexture texture)) continue;
            var image = texture.getPixels();
            if (image == null) continue;
            for (var element : part.model().elements()) {
                var uv = element.faces().get(Face.FRONT);
                if (uv == null || uv.u0() == uv.u1() || uv.v0() == uv.v1()) continue;
                var corners = GarmentElementGeometry.faceVertices(element, Face.FRONT);
                var topLeft = rotated(corners.get(1), element.rotation());
                var right = rotated(corners.get(2), element.rotation()).sub(topLeft);
                var down = rotated(corners.get(0), element.rotation()).sub(topLeft);
                var point = new Vector3f();
                // Transparent padding on the head plane is not part of the visible accessory.
                int x0 = Math.max(0, (int) Math.min(uv.u0(), uv.u1()));
                int y0 = Math.max(0, (int) Math.min(uv.v0(), uv.v1()));
                float x1 = Math.min(image.getWidth(), Math.max(uv.u0(), uv.u1()));
                float y1 = Math.min(image.getHeight(), Math.max(uv.v0(), uv.v1()));
                for (int y = y0; y < y1; y++) {
                    for (int x = x0; x < x1; x++) {
                        if ((image.getPixelRGBA(x, y) >>> 24) < 26) continue;
                        float u = (x + .5f - uv.u0()) / (uv.u1() - uv.u0());
                        float v = (y + .5f - uv.v0()) / (uv.v1() - uv.v0());
                        point.set(topLeft).fma(u, right).fma(v, down);
                        min.min(point);
                        max.max(point);
                    }
                }
            }
        }
        if (!min.isFinite()) return fallback;
        var center = min.add(max).mul(.5f);
        return new Vec3(center.x, center.y, center.z);
    }

    private static Vector3f rotated(Vec3 point, Rotation rotation) {
        var value = FlatGarmentGeometry.rotate(point, rotation);
        return new Vector3f(value.x(), value.y(), value.z());
    }
}
