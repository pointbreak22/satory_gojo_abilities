package com.pointbreak22.triorb;

import com.hypixel.hytale.builtin.fallingblocks.FallingBlock;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.Rotation;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.RotationTuple;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.VariantRotation;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Блоки, сорванные шарами, кувыркаются в полёте и при падении встают с тем поворотом, с каким приземлились.
 * Но у многих блоков (земля, камень и т. п.) допустимы не все повороты: недопустимый наклон даёт блок без
 * столкновений, сквозь который можно пройти. Поэтому перед самым приземлением (над землёй ближе 1.5 блока)
 * поворот приводится к допустимому для этого блока: убирается наклон, если блок не поддерживает наклон,
 * и разворот, если не поддерживает разворот. Блоки, которые поддерживают такие повороты (брёвна и т. п.),
 * встают наклонёнными как есть.
 */
public class KeepBlockRotation extends EntityTickingSystem<EntityStore> {

    private record _Info(Rotation3f start, boolean tilt, boolean yaw) {
    }

    private static final Map<Ref<EntityStore>, _Info> _blocks = new ConcurrentHashMap<>();

    static void remember(Ref<EntityStore> ref, Rotation3f start, BlockType type) {
        if (ref == null) return;
        boolean tilt = false, yaw = false;
        VariantRotation variant = type == null ? null : type.getVariantRotation();
        if (variant != null) {
            for (RotationTuple r : variant.getRotations()) {
                if (r.pitch() != Rotation.None || r.roll() != Rotation.None) tilt = true;
                if (r.yaw() != Rotation.None) yaw = true;
            }
        }
        _blocks.put(ref, new _Info(start, tilt, yaw));
        if (_blocks.size() > 2048) _blocks.keySet().removeIf(r -> !r.isValid());
    }

    @Override
    public Query<EntityStore> getQuery() {
        return FallingBlock.getComponentType();
    }

    @Override
    public boolean isParallel(int archetypeChunkSize, int taskCount) {
        return false;
    }

    @Override
    public void tick(float dt, int index, ArchetypeChunk<EntityStore> chunk, Store<EntityStore> store, CommandBuffer<EntityStore> commandBuffer) {
        if (_blocks.isEmpty()) return;
        Safe.run("KeepBlockRotation", () -> {
            _Info info = _blocks.get(chunk.getReferenceTo(index));
            if (info == null || (info.tilt && info.yaw)) return;
            TransformComponent transform = chunk.getComponent(index, TransformComponent.getComponentType());
            if (transform == null) return;
            Vector3d p = transform.getPosition();
            World world = store.getExternalData().getWorld();
            int x = (int) Math.floor(p.x), z = (int) Math.floor(p.z);
            boolean nearGround = BlockForce.isSolid(world, x, (int) Math.floor(p.y - 1.0), z)
                    || BlockForce.isSolid(world, x, (int) Math.floor(p.y - 1.5), z);
            if (!nearGround) return;
            Rotation3f r = transform.getRotation();
            float rx = info.tilt ? r.x : info.start.x;
            float rz = info.tilt ? r.z : info.start.z;
            float ry = info.yaw ? r.y : info.start.y;
            r.set(rx, ry, rz);
        });
    }
}