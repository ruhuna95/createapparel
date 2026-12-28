package com.rexhub.createapparel.apparel;

import net.minecraft.nbt.CompoundTag;
import java.util.Objects;

public final class ApparelInventory extends ApparelLoadout {
    private static final String CHEST_PROFILE_TAG = "ChestProfile";
    private static final String SKIN_TONE_TAG = "SkinTone";
    private static final String FORCE_SKIN_TAG = "ForceSkin";
    private static final String ARMOR_VISIBILITY_TAG = "ArmorVisibility";
    private static final String LEGACY_BODY_MODE_OVERRIDE_TAG = "BodyModeOverride";

    private ArmProfile armProfile = ArmProfile.CLASSIC;
    private ChestProfile chestProfile = ChestProfile.FLAT;
    private SkinTone skinTone = SkinTone.NATURAL;
    private boolean forceSkin;
    private int armorVisibility;

    public ArmProfile armProfile() {
        return armProfile;
    }

    public ChestProfile chestProfile() {
        return chestProfile;
    }

    public SkinTone skinTone() {
        return skinTone;
    }

    public boolean isBodyModeEnabled() {
        return forceSkin || ApparelBodyMode.isActive(this);
    }

    public boolean forceSkin() {
        return forceSkin;
    }

    public int armorVisibility() {
        return armorVisibility;
    }

    void updateArmProfile(ArmProfile armProfile) {
        this.armProfile = Objects.requireNonNull(armProfile);
    }

    public void setChestProfile(ChestProfile chestProfile) {
        if (this.chestProfile != chestProfile) {
            this.chestProfile = Objects.requireNonNull(chestProfile);
            notifyChanged();
        }
    }

    public void setSkinTone(SkinTone skinTone) {
        if (this.skinTone != skinTone) {
            this.skinTone = Objects.requireNonNull(skinTone);
            notifyChanged();
        }
    }

    public void setForceSkin(boolean forceSkin) {
        if (this.forceSkin != forceSkin) {
            this.forceSkin = forceSkin;
            notifyChanged();
        }
    }

    public void setArmorVisibility(ArmorVisibilitySlot slot, boolean visible) {
        int updated = slot.set(armorVisibility, visible);
        if (armorVisibility != updated) {
            armorVisibility = updated;
            notifyChanged();
        }
    }

    public void copyFrom(ApparelInventory source) {
        copyContentsFrom(source);
        chestProfile = source.chestProfile;
        skinTone = source.skinTone;
        forceSkin = source.forceSkin;
        armorVisibility = source.armorVisibility;
        armProfile = source.armProfile;
    }

    @Override
    public CompoundTag serializeNBT(net.minecraft.core.HolderLookup.Provider registries) {
        CompoundTag tag = super.serializeNBT(registries);
        tag.putString(CHEST_PROFILE_TAG, chestProfile.getSerializedName());
        tag.putString(SKIN_TONE_TAG, skinTone.getSerializedName());
        tag.putBoolean(FORCE_SKIN_TAG, forceSkin);
        tag.putByte(ARMOR_VISIBILITY_TAG, (byte) armorVisibility);
        return tag;
    }

    @Override
    public void deserializeNBT(net.minecraft.core.HolderLookup.Provider registries, CompoundTag tag) {
        super.deserializeNBT(registries, tag);
        if (tag.contains(CHEST_PROFILE_TAG, CompoundTag.TAG_STRING)) {
            chestProfile = ChestProfile.fromSerializedName(tag.getString(CHEST_PROFILE_TAG));
        }
        if (tag.contains(SKIN_TONE_TAG, CompoundTag.TAG_STRING)) {
            skinTone = SkinTone.fromSerializedName(tag.getString(SKIN_TONE_TAG));
        }
        if (tag.contains(FORCE_SKIN_TAG, CompoundTag.TAG_BYTE)) {
            forceSkin = tag.getBoolean(FORCE_SKIN_TAG);
        } else {
            forceSkin = tag.getBoolean(LEGACY_BODY_MODE_OVERRIDE_TAG);
        }
        armorVisibility = tag.getByte(ARMOR_VISIBILITY_TAG) & ArmorVisibilitySlot.ALL;
    }
}
