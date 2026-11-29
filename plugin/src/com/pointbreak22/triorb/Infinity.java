package com.pointbreak22.triorb;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.spatial.SpatialResource;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.ProjectileComponent;
import com.hypixel.hytale.server.core.modules.entity.EntityModule;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.modules.interaction.Interactions;
import com.hypixel.hytale.server.core.modules.physics.component.Velocity;
import com.hypixel.hytale.server.core.modules.projectile.config.StandardPhysicsProvider;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * «Бесконечность» Годжо для игрока (всегда, с предметом в руке тоже): всё, что летит в него, бесконечно замедляется и
 * замирает рядом, а удары оружием, рукой и снарядами не наносят урона (урон от падения, воды и т. п. остаётся).
 */
final class Infinity {

    /** С какого расстояния снаряд начинает тормозить и где замирает совсем, блоков от центра игрока. */
    static final double SLOW_RADIUS = 5.0;
    static final double FREEZE_RADIUS = 1.4;

    private Infinity() {
    }

    /**
     * Активны ли у игрока Бесконечность и блинк: всегда, что бы он ни держал в руке, пока способности не выключены /satoru.
     * Шары (ЛКМ/ПКМ/способность) зависят от пустых рук отдельно: это действия пустой руки в ассет-паке.
     */
    static boolean isOn(CommandBuffer<EntityStore> commandBuffer, Ref<EntityStore> ref) {
        if (ref == null || !ref.isValid()) return false;
        if (commandBuffer.getComponent(ref, Player.getComponentType()) == null) return false;
        // Выключено командой /satoru — у игрока нет ни Бесконечности, ни блинка.
        PlayerRef player = commandBuffer.getComponent(ref, PlayerRef.getComponentType());
        return player == null || GojoMode.isEnabled(player.getUuid());
    }
    /**
     * Множитель скорости снаряда в точке pos: 1 — далеко от всех игроков с /satoro, 0 — вплотную.
     * Стрелок своему снаряду не мешает.
     */
    static double slowFactor(CommandBuffer<EntityStore> commandBuffer, Vector3d pos, UUID creator) {
        // Внутри «Необъятной бездны» чужие снаряды замирают сразу.
        if (DomainSystem.frozenAt(pos, creator)) return 0;
        SpatialResource<Ref<EntityStore>, EntityStore> players = commandBuffer.getResource(EntityModule.get().getPlayerSpatialResourceType());
        if (players == null) return 1;
        List<Ref<EntityStore>> near = new ArrayList<>();
        players.getSpatialStructure().collect(pos, SLOW_RADIUS + 2, near);
        double factor = 1;
        for (Ref<EntityStore> p : near) {
            if (!isOn(commandBuffer, p)) continue;
            PlayerRef player = commandBuffer.getComponent(p, PlayerRef.getComponentType());
            if (player != null && creator != null && creator.equals(player.getUuid())) continue;
            TransformComponent t = commandBuffer.getComponent(p, TransformComponent.getComponentType());
            if (t == null) continue;
            Vector3d c = new Vector3d(t.getPosition()).add(0, 0.9, 0);
            double d = c.distance(pos);
            if (d >= SLOW_RADIUS) continue;
            double k = Math.max(0, (d - FREEZE_RADIUS) / (SLOW_RADIUS - FREEZE_RADIUS));
            factor = Math.min(factor, k * k);
        }
        return factor;
    }

    /** Замедляет снаряды старой системы (ProjectileComponent: шары, огненные шары и т. п.). */
    static final class LegacyProjectiles extends EntityTickingSystem<EntityStore> {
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
            Safe.run("Infinity.Legacy", () -> {
                ProjectileComponent projectile = chunk.getComponent(index, ProjectileComponent.getComponentType());
                TransformComponent t = chunk.getComponent(index, TransformComponent.getComponentType());
                if (projectile == null || t == null) return;
                double k = slowFactor(commandBuffer, t.getPosition(), projectile.getCreatorUuid());
                if (k >= 1) return;
                if (projectile.getSimplePhysicsProvider() != null) {
                    Vector3d v = new Vector3d(projectile.getSimplePhysicsProvider().getVelocity()).mul(k);
                    projectile.getSimplePhysicsProvider().setVelocity(v);
                }
                _Scale(chunk.getComponent(index, Velocity.getComponentType()), k);
            });
        }
    }

    /** Замедляет снаряды новой системы (StandardPhysicsProvider: стрелы, болты и т. п.). */
    static final class StandardProjectiles extends EntityTickingSystem<EntityStore> {
        @Override
        public Query<EntityStore> getQuery() {
            return StandardPhysicsProvider.getComponentType();
        }

        @Override
        public boolean isParallel(int archetypeChunkSize, int taskCount) {
            return false;
        }

        @Override
        public void tick(float dt, int index, ArchetypeChunk<EntityStore> chunk, Store<EntityStore> store, CommandBuffer<EntityStore> commandBuffer) {
            Safe.run("Infinity.Standard", () -> {
                StandardPhysicsProvider physics = chunk.getComponent(index, StandardPhysicsProvider.getComponentType());
                TransformComponent t = chunk.getComponent(index, TransformComponent.getComponentType());
                if (physics == null || t == null) return;
                double k = slowFactor(commandBuffer, t.getPosition(), physics.getCreatorUuid());
                if (k >= 1) return;
                physics.getVelocity().mul(k);
                _Scale(chunk.getComponent(index, Velocity.getComponentType()), k);
            });
        }
    }

    private static void _Scale(Velocity velocity, double k) {
        if (velocity == null) return;
        velocity.set(velocity.getX() * k, velocity.getY() * k, velocity.getZ() * k);
    }

    /** Отменяет урон игроку с /satoro от сущностей и снарядов (кроме него самого). */
    static final class DamageFilter extends DamageEventSystem {
        @Override
        public Query<EntityStore> getQuery() {
            return PlayerRef.getComponentType();
        }

        @Override
        public SystemGroup<EntityStore> getGroup() {
            return DamageModule.get().getFilterDamageGroup();
        }

        @Override
        public void handle(int index, ArchetypeChunk<EntityStore> chunk, Store<EntityStore> store, CommandBuffer<EntityStore> commandBuffer, Damage damage) {
            Safe.run("Infinity.Damage", () -> {
                Ref<EntityStore> self = chunk.getReferenceTo(index);
                if (!isOn(commandBuffer, self)) return;
                // Пока способности включены, падение не ранит: Годжо приземляется мягко.
                if (damage.getCause() != null && "Fall".equalsIgnoreCase(damage.getCause().getId())) {
                    damage.setCancelled(true);
                    return;
                }
                if (damage.getSource() instanceof Damage.EntitySource source && !self.equals(source.getRef())) {
                    damage.setCancelled(true);
                    // Удар рукой или оружием (не снаряд): обрываем атаку моба в момент касания и даём ему «зависнуть».
                    if (!(damage.getSource() instanceof Damage.ProjectileSource)) _Halt(store, source.getRef());
                }
            });
        }
    }

    /** Длительность «зависания» моба, чей удар остановила Бесконечность (эффект TriOrb_Infinity_Halt). */
    private static final float _HALT = 0.6f;

    /**
     * Обрывает текущие атаки моба (анимация удара прерывается в момент касания) и на долю секунды
     * лишает его движения и новых атак, после чего он продолжает как обычно.
     */
    private static void _Halt(Store<EntityStore> store, Ref<EntityStore> attacker) {
        if (attacker == null || !attacker.isValid()) return;
        com.hypixel.hytale.server.core.universe.world.World world = store.getExternalData().getWorld();
        world.execute(() -> Safe.run("Infinity.Halt", () -> {
            if (!attacker.isValid()) return;
            Store<EntityStore> s = world.getEntityStore().getStore();
            com.hypixel.hytale.server.core.entity.InteractionManager manager = s.getComponent(attacker,
                    com.hypixel.hytale.server.core.modules.interaction.InteractionModule.get().getInteractionManagerComponent());
            if (manager != null)
                for (com.hypixel.hytale.server.core.entity.InteractionChain chain : new ArrayList<>(manager.getChains().values()))
                    manager.cancelChains(chain);
            com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent effects = s.getComponent(attacker,
                    com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent.getComponentType());
            com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect halt =
                    com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect.getAssetMap().getAsset("TriOrb_Infinity_Halt");
            if (effects != null && halt != null) effects.addEffect(attacker, halt, s);
        }));
    }
}