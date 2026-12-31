package dev.raiddenplus.megafight;

import dev.raiddenplus.compat.BakedMesh;
import dev.raiddenplus.compat.RaidRender;
import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

// Parts of the arena that never change can stay on the graphics card
final class StaticArenaMesh {
    // Our shader moves it so it rounds the same way as the parts drawn every frame
    private final BakedMesh mesh = new BakedMesh(true);
    private @Nullable MegaArena builtArena;
    private double builtRadius;

    void submit(int order, RenderType type, ArenaCurtain.Place place, Consumer<ArenaMesh.Sink> builder) {
        if (mesh.isEmpty() || builtArena != place.look() || builtRadius != place.radius()) {
            builtArena = place.look();
            builtRadius = place.radius();
            mesh.rebuild(vertices -> builder.accept(ArenaCurtain.createFixedSink(vertices)));
        }
        RaidRender.submit(order, type, mesh, 0, 0, 0);
    }
}
