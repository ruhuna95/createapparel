package com.rexhub.createapparel.client.garment;

import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class PartBend {
    private final float x, y, z, halfHeight, shearX, shearZ;
    private final boolean limb;
    private final Matrix4f rotation;

    PartBend(float x, float y, float z, float height, boolean limb, float axis, float angle) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.halfHeight = Math.abs(height) * .5F;
        this.limb = limb;
        float ax = (float) Math.cos(axis);
        float az = (float) Math.sin(axis) * (limb ? 1 : -1);
        float tangent = (float) Math.tan(angle * .5F);
        shearX = -az * tangent;
        shearZ = ax * tangent;
        rotation = new Matrix4f().translation(x, y, z).rotate(angle, ax, 0, az).translate(-x, -y, -z);
    }

    boolean sameTransform(PartBend other) {
        return limb == other.limb && Float.compare(x, other.x) == 0 && Float.compare(y, other.y) == 0
                && Float.compare(z, other.z) == 0 && Float.compare(halfHeight, other.halfHeight) == 0
                && Float.compare(shearX, other.shearX) == 0 && Float.compare(shearZ, other.shearZ) == 0
                && rotation.equals(other.rotation);
    }

    public float jointY() {
        return y;
    }

    public void transform(Vector3f point) {
        float offset = point.y - y;
        float weight = Math.max(0, 1 - Math.abs(offset) / halfHeight);
        float shear = (point.x - x) * shearX + (point.z - z) * shearZ;
        // The two halves meet on the angle bisector. Beyond the cube, keep the end rigid.
        boolean moving = limb ? offset > 0 : offset < 0;
        point.y += (moving ? weight : -weight) * shear;
        if (moving) rotation.transformPosition(point);
    }
}
