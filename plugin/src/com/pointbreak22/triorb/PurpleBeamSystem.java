package com.pointbreak22.triorb;

import com.hypixel.hytale.builtin.fallingblocks.FallingBlock;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.spatial.SpatialResource;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.ChangeVelocityType;
import com.hypixel.hytale.server.core.entity.entities.ProjectileComponent;
import com.hypixel.hytale.server.core.modules.entity.EntityModule;
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageCause;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageSystems;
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
 * Луч-репульсор фиолетовой способности. Отпускание кнопки выпускает невидимый снаряд-метку
 * TriOrb_Purple_TierN; OrbFlightSystem в первый же такт убирает его и вызывает start(). Дальше луч живёт
 * у игрока: идёт из правой руки туда, куда он смотрел в момент выстрела (дальше направление не меняется), вгрызается в первый твёрдый блок на пути
 * (стирает блоки в радиусе без выпадения), бьёт и отталкивает мобов вдоль луча.
 * Длительность, длина, радиус, скорость сверления и урон растут с уровнем заряда.
 */
public class PurpleBeamSystem extends EntityTickingSystem<EntityStore> {

    /** Длительность луча, секунд. */
    private static final float[] _DURATION = {0.6f, 1.2f, 2.0f, 3.0f, 4.5f, 6.0f};
    /** Длина луча, блоков. */
    private static final double[] _RANGE = {16, 24, 32, 48, 72, 96};
    /** Радиус стирания блоков вокруг точки упора (0 — один блок). */
    private static final int[] _RADIUS = {0, 1, 1, 3, 4, 4};
    /** Раз в сколько секунд луч стирает слой у точки упора (меньше — быстрее сверлит). */
    private static final float[] _DIG_PERIOD = {0.2f, 0.12f, 0.08f, 0.08f, 0.06f, 0.04f};
    /** Урон мобам за удар и как часто бьёт. */
    private static final float[] _DAMAGE = {4, 6, 9, 14, 21, 28};
    private static final float _HIT_PERIOD = 0.25f;
    /** Толчок мобов вдоль луча, прирост скорости в секунду. */
    private static final double[] _PUSH = {20, 30, 40, 55, 80, 110};
    /** Толщина луча (масштаб частицы) и шаг точек луча. */
    private static final float[] _WIDTH = {0.05f, 0.07f, 0.1f, 0.42f, 0.46f, 0.5f};
    private static final double _STEP = 0.4;
    /** Откуда идёт луч: от глаз вперёд, вправо и вниз к вытянутой правой руке. */
    private static final double _EYE = 1.6, _FORWARD = 0.8, _RIGHT = 0.3, _DOWN = 0.3;

    private static final Map<Ref<EntityStore>, _Beam> _beams = new ConcurrentHashMap<>();

    private static final class _Beam {
        final int tier;
        float left;
        float digTimer;
        float hitTimer;
        /** Начало и направление луча, снятые в момент выстрела: дальше луч не следует за прицелом. */
        Vector3d origin;
        Vector3d dir;

        _Beam(int tier) {
            this.tier = tier;
            this.left = _DURATION[tier];
        }
    }

    /** Запускает луч уровня tier у игрока shooter (вызывается при появлении снаряда-метки). */
    static void start(Ref<EntityStore> shooter, int tier) {
        if (shooter != null) _beams.put(shooter, new _Beam(tier));
    }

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
        if (_beams.isEmpty()) return;
        Safe.run("PurpleBeamSystem", () -> _Tick(dt, index, chunk, store, commandBuffer));
    }

    private void _Tick(float dt, int index, ArchetypeChunk<EntityStore> chunk, Store<EntityStore> store, CommandBuffer<EntityStore> commandBuffer) {
        Ref<EntityStore> self = chunk.getReferenceTo(index);
        _Beam beam = _beams.get(self);
        if (beam == null) return;
        beam.left -= dt;
        if (beam.left <= 0 || !self.isValid()) {
            _beams.remove(self);
            return;
        }
        int t = beam.tier;
        TransformComponent transform = chunk.getComponent(index, TransformComponent.getComponentType());
        HeadRotation head = chunk.getComponent(index, HeadRotation.getComponentType());
        if (transform == null || head == null) return;

        if (beam.origin == null) {
            Vector3d d = new Vector3d(head.getDirection());
            if (d.lengthSquared() < 1e-6) return;
            d.normalize();
            double hl = Math.sqrt(d.x * d.x + d.z * d.z);
            double rx = hl > 1e-4 ? -d.z / hl : 0, rz = hl > 1e-4 ? d.x / hl : 0;
            Vector3d p = transform.getPosition();
            beam.dir = d;
            beam.origin = new Vector3d(
                    p.x + d.x * _FORWARD + rx * _RIGHT,
                    p.y + _EYE - _DOWN + d.y * _FORWARD,
                    p.z + d.z * _FORWARD + rz * _RIGHT);
        }
        Vector3d dir = beam.dir;
        Vector3d origin = beam.origin;
        World world = store.getExternalData().getWorld();

        // Длина луча до первого твёрдого блока; там луч сверлит.
        double length = _RANGE[t];
        int hx = 0, hy = 0, hz = 0;
        boolean hit = false;
        for (double s = 0.5; s <= _RANGE[t]; s += 0.5) {
            int x = (int) Math.floor(origin.x + dir.x * s);
            int y = (int) Math.floor(origin.y + dir.y * s);
            int z = (int) Math.floor(origin.z + dir.z * s);
            if (BlockForce.isSolid(world, x, y, z)) {
                length = s;
                hx = x;
                hy = y;
                hz = z;
                hit = true;
                break;
            }
        }

        beam.digTimer += dt;
        if (hit && beam.digTimer >= _DIG_PERIOD[t]) {
            beam.digTimer = 0;
            int r = _RADIUS[t];
            int cx = hx, cy = hy, cz = hz;
            world.execute(() -> Safe.run("PurpleBeam.erase", () -> {
                for (int dx = -r; dx <= r; dx++)
                    for (int dy = -r; dy <= r; dy++)
                        for (int dz = -r; dz <= r; dz++)
                            if (dx * dx + dy * dy + dz * dz <= r * r) BlockForce.erase(world, cx + dx, cy + dy, cz + dz);
            }));
        }

        _HitEntities(commandBuffer, self, origin, dir, length, t, dt, beam);
        _Draw(commandBuffer, origin, dir, length, t);
    }

    private static void _HitEntities(CommandBuffer<EntityStore> commandBuffer, Ref<EntityStore> self, Vector3d origin, Vector3d dir,
                                     double length, int t, float dt, _Beam beam) {
        beam.hitTimer += dt;
        boolean strike = beam.hitTimer >= _HIT_PERIOD;
        if (strike) beam.hitTimer = 0;

        double reach = _RADIUS[t] + 1.2;
        Vector3d mid = new Vector3d(origin).fma(length / 2, dir);
        List<Ref<EntityStore>> found = new ArrayList<>();
        SpatialResource<Ref<EntityStore>, EntityStore> entities = commandBuffer.getResource(EntityModule.get().getEntitySpatialResourceType());
        if (entities != null) entities.getSpatialStructure().collect(mid, length / 2 + reach, found);
        SpatialResource<Ref<EntityStore>, EntityStore> players = commandBuffer.getResource(EntityModule.get().getPlayerSpatialResourceType());
        if (players != null) players.getSpatialStructure().collect(mid, length / 2 + reach, found);

        int cause = DamageCause.getAssetMap().getIndex("Elemental");
        for (Ref<EntityStore> ref : found) {
            if (ref == null || !ref.isValid() || ref.equals(self)) continue;
            if (commandBuffer.getComponent(ref, ProjectileComponent.getComponentType()) != null) continue;
            if (commandBuffer.getComponent(ref, FallingBlock.getComponentType()) != null) continue;
            TransformComponent tr = commandBuffer.getComponent(ref, TransformComponent.getComponentType());
            if (tr == null) continue;
            Vector3d q = new Vector3d(tr.getPosition()).add(0, 0.9, 0).sub(origin);
            double along = q.dot(dir);
            if (along < 0 || along > length + 1) continue;
            double side = new Vector3d(q).fma(-along, dir).length();
            if (side > reach) continue;

            Velocity v = commandBuffer.getComponent(ref, Velocity.getComponentType());
            if (v != null) {
                double k = _PUSH[t] * dt;
                EntityForce.push(commandBuffer, ref, new Vector3d(dir.x * k, dir.y * k + k * 0.2, dir.z * k));
            }
            if (strike && cause >= 0)
                DamageSystems.executeDamage(ref, commandBuffer, new Damage(new Damage.EntitySource(self), cause, _DAMAGE[t]));
        }
    }

    private static void _Draw(CommandBuffer<EntityStore> commandBuffer, Vector3d origin, Vector3d dir, double length, int t) {
        List<Ref<EntityStore>> viewers = new ArrayList<>();
        SpatialResource<Ref<EntityStore>, EntityStore> players = commandBuffer.getResource(EntityModule.get().getPlayerSpatialResourceType());
        if (players == null) return;
        players.getSpatialStructure().collect(origin, 64 + length, viewers);
        if (viewers.isEmpty()) return;
        for (double s = 0; s <= length; s += _STEP) {
            ParticleUtil.spawnParticleEffect("TriOrb_Purple_Beam", origin.x + dir.x * s, origin.y + dir.y * s, origin.z + dir.z * s,
                    0f, 0f, 0f, _WIDTH[t], null, null, viewers, commandBuffer);
        }
    }
}
