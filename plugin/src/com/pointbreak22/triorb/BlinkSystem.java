package com.pointbreak22.triorb;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.spatial.SpatialResource;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.FlyMode;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.protocol.MovementStates;
import com.hypixel.hytale.protocol.SavedMovementStates;
import com.hypixel.hytale.protocol.packets.player.SetMovementStates;
import com.hypixel.hytale.server.core.entity.entities.player.movement.MovementManager;
import com.hypixel.hytale.server.core.entity.movement.MovementStatesComponent;
import com.hypixel.hytale.server.core.modules.entity.EntityModule;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.teleport.Teleport;
import com.hypixel.hytale.server.core.modules.interaction.Interactions;
import com.hypixel.hytale.server.core.modules.physics.component.Velocity;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.ParticleUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Блинк на ускорение (Shift), всегда, с предметом в руке тоже. В момент начала ускорения игрок мгновенно переносится:
 * <ul>
 * <li>смотрит на землю (луч взгляда упирается в блок до 200 блоков) — встаёт на этот блок, полёт выключается,
 * обычная ходьба;</li>
 * <li>смотрит в воздух или небо — переносится по взгляду до 200 блоков по горизонтали и не выше 20 вверх,
 * и включается полёт как в творческом режиме (режим игры остаётся выживанием).</li>
 * </ul>
 */
public class BlinkSystem extends EntityTickingSystem<EntityStore> {

    private static final double _MAX_HORIZONTAL = 200;
    private static final double _MAX_UP = 20;
    private static final double _EYE = 1.6;
    private static final double _STEP = 0.25;
    private static final float _COOLDOWN = 0.4f;

    private final Map<Ref<EntityStore>, Boolean> _wasSprinting = new ConcurrentHashMap<>();
    private final Map<Ref<EntityStore>, float[]> _cooldown = new ConcurrentHashMap<>();

    @Override
    public Query<EntityStore> getQuery() {
        return PlayerRef.getComponentType();
    }

    @Override
    public boolean isParallel(int archetypeChunkSize, int taskCount) {
        return false;
    }

    @Override
    public void tick(float dt, int index, ArchetypeChunk<EntityStore> chunk, Store<EntityStore> store, CommandBuffer<EntityStore> commandBuffer) {
        Safe.run("BlinkSystem", () -> _Tick(dt, index, chunk, store, commandBuffer));
    }

    private void _Tick(float dt, int index, ArchetypeChunk<EntityStore> chunk, Store<EntityStore> store, CommandBuffer<EntityStore> commandBuffer) {
        Ref<EntityStore> self = chunk.getReferenceTo(index);
        float[] cd = _cooldown.computeIfAbsent(self, k -> new float[1]);
        if (cd[0] > 0) cd[0] -= dt;

        MovementStatesComponent states = chunk.getComponent(index, EntityModule.get().getMovementStatesComponentType());
        MovementStates ms = states == null ? null : states.getMovementStates();
        boolean sprinting = ms != null && ms.sprinting;
        Boolean was = _wasSprinting.put(self, sprinting);
        if (!sprinting || Boolean.TRUE.equals(was) || cd[0] > 0) return;

        // Блинк доступен всегда (Infinity.isOn: любой игрок).
        if (!Infinity.isOn(commandBuffer, self)) return;

        TransformComponent transform = chunk.getComponent(index, TransformComponent.getComponentType());
        HeadRotation head = chunk.getComponent(index, HeadRotation.getComponentType());
        if (transform == null || head == null) return;
        Vector3d dir = new Vector3d(head.getDirection());
        if (dir.lengthSquared() < 1e-6) return;
        dir.normalize();

        World world = store.getExternalData().getWorld();
        Vector3d feet = new Vector3d(transform.getPosition());
        Vector3d eye = new Vector3d(feet).add(0, _EYE, 0);

        double hl = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
        double maxT = hl > 1e-4 ? _MAX_HORIZONTAL / hl : _MAX_UP;
        if (dir.y > 1e-4) maxT = Math.min(maxT, _MAX_UP / dir.y);

        Vector3d lastFree = new Vector3d(eye);
        Vector3d target = null;
        boolean ground = false;
        for (double s = _STEP; s <= maxT; s += _STEP) {
            int x = (int) Math.floor(eye.x + dir.x * s), y = (int) Math.floor(eye.y + dir.y * s), z = (int) Math.floor(eye.z + dir.z * s);
            if (!BlockForce.isLoaded(world, x, y, z)) break;
            if (BlockForce.isSolid(world, x, y, z)) {
                target = _StandOn(world, x, y, z, lastFree);
                ground = true;
                break;
            }
            lastFree.set(eye.x + dir.x * s, eye.y + dir.y * s, eye.z + dir.z * s);
        }
        if (target == null) {
            // Воздух или небо: точка по взгляду (ноги на высоту глаз ниже последней свободной точки).
            target = new Vector3d(lastFree).sub(0, _EYE, 0);
            if (target.distanceSquared(feet) < 1) return;
        }

        cd[0] = _COOLDOWN;
        _Effect(commandBuffer, feet);
        _Effect(commandBuffer, target);
        commandBuffer.putComponent(self, Teleport.getComponentType(), Teleport.createForPlayer(target, transform.getRotation()));
        Velocity v = chunk.getComponent(index, Velocity.getComponentType());
        if (v != null) v.setZero();

        MovementManager movement = chunk.getComponent(index, MovementManager.getComponentType());
        PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
        if (movement != null && player != null) {
            movement.getSettings().fly = ground ? movement.getDefaultSettings().fly : FlyMode.Allowed;
            movement.update(player.getPacketHandler());
            if (!ground) player.getPacketHandler().write(new SetMovementStates(new SavedMovementStates(true)));
        }
    }

    /** Место, где встать на блок (x, y, z): над ним, если там две свободные клетки, иначе последняя свободная точка луча. */
    private static Vector3d _StandOn(World world, int x, int y, int z, Vector3d lastFree) {
        for (int up = 1; up <= 4; up++) {
            if (!BlockForce.isSolid(world, x, y + up, z) && !BlockForce.isSolid(world, x, y + up + 1, z))
                return new Vector3d(x + 0.5, y + up, z + 0.5);
        }
        return new Vector3d(lastFree).sub(0, _EYE, 0);
    }

    private static void _Effect(CommandBuffer<EntityStore> commandBuffer, Vector3d at) {
        List<Ref<EntityStore>> viewers = new ArrayList<>();
        SpatialResource<Ref<EntityStore>, EntityStore> players = commandBuffer.getResource(EntityModule.get().getPlayerSpatialResourceType());
        if (players == null) return;
        players.getSpatialStructure().collect(at, 64, viewers);
        if (viewers.isEmpty()) return;
        for (int i = 0; i < 4; i++)
            ParticleUtil.spawnParticleEffect("TriOrb_Purple_Beam", at.x, at.y + 0.5 * i, at.z, 0f, 0f, 0f, 0.12f, null, null, viewers, commandBuffer);
    }
}
