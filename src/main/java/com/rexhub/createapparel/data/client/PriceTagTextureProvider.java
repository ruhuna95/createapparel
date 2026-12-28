package com.rexhub.createapparel.data.client;

import com.google.common.hash.HashCode;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.CompletableFuture;

public record PriceTagTextureProvider(PackOutput output) implements DataProvider {
    @Override
    public CompletableFuture<?> run(CachedOutput cache) {
        var image = new BufferedImage(18, 24, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 24; y++) {
            int inset = Math.max(0, 4 - y);
            for (int x = inset; x < 18 - inset; x++) {
                int edge = Math.min(x, 17 - x) - inset;
                int color = 0xFFFFE9B6;
                if (edge == 0 || y == 0 || y == 23) color = 0xFF644430;
                else if (y == 22 || x == 16) color = 0xFFC7955A;
                else if (edge == 1 || y == 1) color = 0xFFFFF9DE;
                else if (y == 21 || x == 15) color = 0xFFF3D496;
                if (x >= 7 && x <= 10 && y >= 1 && y <= 4) color = 0xFFC88F48;
                if (x >= 8 && x <= 9 && y >= 2 && y <= 3) color = 0xFF67442E;
                image.setRGB(x, y, color);
            }
        }
        try (var bytes = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", bytes);
            byte[] data = bytes.toByteArray();
            var path = output.getOutputFolder().resolve("assets/createapparel/textures/gui/price_tag.png");
            cache.writeIfNeeded(path, data, HashCode.fromBytes(MessageDigest.getInstance("SHA-1").digest(data)));
            return CompletableFuture.completedFuture(null);
        } catch (IOException | NoSuchAlgorithmException error) {
            return CompletableFuture.failedFuture(error);
        }
    }

    @Override public String getName() { return "Create: Apparel price tag"; }
}
