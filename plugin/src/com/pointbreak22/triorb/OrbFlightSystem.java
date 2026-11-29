package com.pointbreak22.triorb;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.server.core.entity.entities.ProjectileComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Эффект шаров Blue и Red в полёте: несколько раз в секунду тянет (Blue) или отталкивает (Red) мобов и игроков
 * рядом с летящим шаром и срывает ближайшие блоки вдоль пути.
 * Стрелок и другие снаряды не затрагиваются. Сила и радиус растут с уровнем заряда.
 */
public class OrbFlightSystem extends EntityTickingSystem<EntityStore> {

    /** Радиус действия на мобов в полёте по уровню заряда. */
    private static final double[] _ENTITY_RADIUS = {3.0, 4.5, 6.0, 8.0, 10.0, 12.0};
    /** Толчок моба за один импульс у самого шара (дальше слабее), блоков в секунду, и подброс вверх. */
    private static final double[] _ENTITY_SPEED = {6, 8, 10, 13, 17, 22};
    private static final double[] _ENTITY_LIFT = {2.0, 2.5, 3.0, 3.5, 4.0, 5.0};
    /** Радиус и предел блоков, срываемых за один импульс в полёте. */
    private static final int[] _BLOCK_RADIUS = {1, 2, 2, 3, 4, 5};
    private static final int[] _BLOCK_MAX = {3, 6, 10, 16, 24, 32};
    /** Как часто в полёте срываются блоки, секунд. */
    private static final float _BLOCK_PERIOD = 0.15f;

    private final Map<Ref<EntityStore>, float[]> _blockTimers = new ConcurrentHashMap<>();

    @Override
    public Query<EntityStore> getQuery() {
        return ProjectileComponent.getComponentType();
    }

    @Override
    public boolean isParallel(int archetypeChunkSize, int taskCount) {
        return false;
    }

    @Override
    public void tick(float dt, int index, ArchetypeChunk<EntityStore> chunk, Store<EntityStore> store, CommandBuffer<EntityStore> commandBuffer) {
        Safe.run("OrbFlightSystem", () -> _Tick(dt, index, chunk, store, commandBuffer));
    }

    private void _Tick(float dt, int index, ArchetypeChunk<EntityStore> chunk, Store<EntityStore> store, CommandBuffer<EntityStore> commandBuffer) {
        ProjectileComponent projectile = chunk.getComponent(index, ProjectileComponent.getComponentType());
        if (projectile == null) return;
        String name = projectile.getProjectileAssetName();
        if (name == null) return;
        if (name.equals("TriOrb_Domain_Marker")) {
            // Метка «Необъятной бездны»: шкала зарядки дошла до конца — поднимаем купол у стрелка.
            DomainSystem.start(EntityForce.shooterOf(projectile, store.getExternalData()));
            commandBuffer.removeEntity(chunk.getReferenceTo(index), RemoveReason.REMOVE);
            return;
        }
        if (name.startsWith("TriOrb_Purple_Tier")) {
            // Снаряд-метка фиолетового: сразу убираем и запускаем луч-репульсор у стрелка.
            Ref<EntityStore> marker = chunk.getReferenceTo(index);
            PurpleBeamSystem.start(EntityForce.shooterOf(projectile, store.getExternalData()), OrbImpactSystem.parseTier(name));
            commandBuffer.removeEntity(marker, RemoveReason.REMOVE);
            return;
        }
        boolean pull;
        if (name.startsWith("TriOrb_Blue_Tier")) pull = true;
        else if (name.startsWith("TriOrb_Red_Tier")) pull = false;
        else return;
        int tier = OrbImpactSystem.parseTier(name);

        TransformComponent transform = chunk.getComponent(index, TransformComponent.getComponentType());
        if (transform == null) return;
        Vector3d pos = transform.getPosition();
        Ref<EntityStore> self = chunk.getReferenceTo(index);
        EntityStore entityStore = store.getExternalData();
        Ref<EntityStore> shooter = EntityForce.shooterOf(projectile, entityStore);

        float[] timer = _blockTimers.computeIfAbsent(self, k -> new float[1]);
        timer[0] += dt;
        if (timer[0] >= _BLOCK_PERIOD) {
            timer[0] = 0;
            // Мобы и игроки рядом получают такой же импульс, как сорванные блоки: синий тянет к шару, красный отбрасывает.
            EntityForce.apply(commandBuffer, self, shooter, pos, _ENTITY_RADIUS[tier], pull, _ENTITY_SPEED[tier], pull ? _ENTITY_LIFT[tier] * 0.5 : _ENTITY_LIFT[tier]);
            World world = entityStore.getWorld();
            Vector3d at = new Vector3d(pos);
            world.execute(() -> Safe.run("BlockForce", () -> BlockForce.apply(world, at, pull, tier, _BLOCK_RADIUS[tier], _BLOCK_MAX[tier])));
        }
        if (_blockTimers.size() > 256) _blockTimers.keySet().removeIf(r -> !r.isValid());
    }
}
