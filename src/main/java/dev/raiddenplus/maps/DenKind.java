package dev.raiddenplus.maps;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

public enum DenKind implements StringRepresentable {
    STANDARD("standard"), TERA("tera"), MAX("max"), MEGA("mega");

    static final Codec<DenKind> CODEC = StringRepresentable.fromEnum(DenKind::values);

    private final String id;

    DenKind(String id) { this.id = id; }

    @Override public String getSerializedName() { return id; }
}
