package com.pointbreak22.triorb;

import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.RemoveReason;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.RefSystem;
import com.hypixel.hytale.server.core.entity.entities.ProjectileComponent;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;

/**
 * Ловит исчезновение снарядов TriOrb_Blue_TierN и TriOrb_Red_TierN (снаряд удаляется сразу после
 * попадания, DeadTime = 0) и запускает в точке удара эффект для блоков.
 */
public class OrbImpactSystem extends RefSystem<EntityStore> {

    private static final String _BLUE = "TriOrb_Blue_Tier";
    private static final String _RED = "TriOrb_Red_Tier";
    /** Радиус действия удара на мобов по уровню заряда (как прежний EntityDamageRadius). */
    private static final double[] _HIT_RADIUS = {4, 8, 12, 16, 24, 32};
    /** Скорость, которую получает моб у самой точки удара, блоков в секунду. */
    private static final double[] _HIT_SPEED = {10, 16, 22, 28, 42, 56};

    @Override
    public Query<EntityStore> getQuery() {
        return ProjectileComponent.getComponentType();
    }

    @Override
    public void onEntityAdded(Ref<EntityStore> ref, AddReason reason, Store<EntityStore> store, CommandBuffer<EntityStore> commandBuffer) {
    }

    @Override
    public void onEntityRemove(Ref<EntityStore> ref, RemoveReason reason, Store<EntityStore> store, CommandBuffer<EntityStore> commandBuffer) {
        Safe.run("OrbImpactSystem", () -> _OnRemove(ref, reason, store, commandBuffer));
    }

    private void _OnRemove(Ref<EntityStore> ref, RemoveReason reason, Store<EntityStore> store, CommandBuffer<EntityStore> commandBuffer) {
        if (reason != RemoveReason.REMOVE) return;
        ProjectileComponent projectile = store.getComponent(ref, ProjectileComponent.getComponentType());
        if (projectile == null) return;
        String name = projectile.getProjectileAssetName();
        if (name == null) return;

        boolean pull;
        int tier;
        if (name.startsWith(_BLUE)) {
            pull = true;
            tier = parseTier(name);
        } else if (name.startsWith(_RED)) {
            pull = false;
            tier = parseTier(name);
        } else {
            return;
        }

        TransformComponent transform = store.getComponent(ref, TransformComponent.getComponentType());
        if (transform == null) return;
        Vector3d center = new Vector3d(transform.getPosition());
        // Мобы и игроки вокруг точки удара; стрелок исключён (отдача взрыва в JSON для Blue и Red выключена).
        Ref<EntityStore> shooter = EntityForce.shooterOf(projectile, store.getExternalData());
        EntityForce.apply(commandBuffer, ref, shooter, center, _HIT_RADIUS[tier], pull, _HIT_SPEED[tier], pull ? 2.0 : 5.0);

        World world = store.getExternalData().getWorld();
        // Блоки меняем после текущего прохода систем, чтобы не трогать хранилище во время удаления сущности.
        world.execute(() -> Safe.run("BlockForce", () -> BlockForce.apply(world, center, pull, tier)));
    }

    /** Уровень заряда из имени снаряда вида TriOrb_Blue_TierN (последний символ). */
    static int parseTier(String name) {
        int t = name.charAt(name.length() - 1) - '0';
        return t < 0 || t > 5 ? 0 : t;
    }
}
