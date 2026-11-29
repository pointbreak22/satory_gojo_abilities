package com.pointbreak22.triorb;

import com.hypixel.hytale.builtin.fallingblocks.FallingBlock;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.ResourceType;
import com.hypixel.hytale.component.spatial.SpatialResource;
import com.hypixel.hytale.protocol.ChangeVelocityType;
import com.hypixel.hytale.server.core.entity.entities.ProjectileComponent;
import com.hypixel.hytale.server.core.modules.entity.EntityModule;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.physics.component.Velocity;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import com.hypixel.hytale.server.core.asset.type.projectile.config.Projectile;
import com.hypixel.hytale.server.core.entity.ExplosionConfig;
import com.hypixel.hytale.server.core.entity.knockback.KnockbackComponent;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.server.combat.Knockback;
import com.hypixel.hytale.server.core.modules.splitvelocity.VelocityConfig;
import org.joml.Vector3d;

import java.lang.reflect.Field;

import java.util.ArrayList;
import java.util.List;

/**
 * Притяжение и отталкивание мобов и игроков вокруг точки. Стрелок (тот, кто пустил шар),
 * снаряды и падающие блоки не затрагиваются.
 */
final class EntityForce {

    private EntityForce() {
    }

    /** Добавляет скорость: speedNear у самой точки, к краю радиуса до 40% от неё; lift — подброс вверх. */
    static void apply(CommandBuffer<EntityStore> commandBuffer, Ref<EntityStore> self, Ref<EntityStore> shooter,
                      Vector3d center, double radius, boolean pull, double speedNear, double lift) {
        List<Ref<EntityStore>> found = new ArrayList<>();
        EntityModule module = EntityModule.get();
        _Collect(commandBuffer, module.getEntitySpatialResourceType(), center, radius, found);
        _Collect(commandBuffer, module.getPlayerSpatialResourceType(), center, radius, found);

        for (Ref<EntityStore> ref : found) {
            if (ref == null || !ref.isValid() || ref.equals(self) || ref.equals(shooter)) continue;
            // Сатору (стрелок и любой игрок в режиме /satoro) защищён Бесконечностью: его не тянет и не отбрасывает.
            if (Infinity.isOn(commandBuffer, ref)) continue;
            if (commandBuffer.getComponent(ref, ProjectileComponent.getComponentType()) != null) continue;
            if (commandBuffer.getComponent(ref, FallingBlock.getComponentType()) != null) continue;
            TransformComponent t = commandBuffer.getComponent(ref, TransformComponent.getComponentType());
            if (t == null) continue;
            Vector3d p = t.getPosition();
            double dx = p.x - center.x, dy = p.y + 0.9 - center.y, dz = p.z - center.z;
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (d < 0.05 || d > radius) continue;
            double k = speedNear * (1.0 - 0.6 * d / radius) / d * (pull ? -1 : 1);
            push(commandBuffer, ref, new Vector3d(dx * k, dy * k + lift, dz * k));
        }
    }

    /** Ссылка на сущность, выпустившую снаряд, или null. */
    static Ref<EntityStore> shooterOf(ProjectileComponent projectile, EntityStore entityStore) {
        return projectile.getCreatorUuid() == null ? null : entityStore.getRefFromUUID(projectile.getCreatorUuid());
    }

    private static void _Collect(CommandBuffer<EntityStore> commandBuffer,
                                 ResourceType<EntityStore, SpatialResource<Ref<EntityStore>, EntityStore>> type,
                                 Vector3d pos, double radius, List<Ref<EntityStore>> out) {
        if (type == null) return;
        SpatialResource<Ref<EntityStore>, EntityStore> spatial = commandBuffer.getResource(type);
        if (spatial == null) return;
        spatial.getSpatialStructure().collect(pos, radius, out);
    }

    private static volatile VelocityConfig _config;

    /**
     * Толкает сущность так же, как игра при отдаче от взрыва: через KnockbackComponent (его применяет
     * встроенная система и к мобам, и к игрокам). Простая добавка скорости мобов не двигает:
     * их движение ведёт ИИ, а отдачу он учитывает.
     */
    static void push(CommandBuffer<EntityStore> commandBuffer, Ref<EntityStore> ref, Vector3d velocity) {
        KnockbackComponent knockback = new KnockbackComponent();
        knockback.setVelocity(velocity);
        knockback.setVelocityType(ChangeVelocityType.Add);
        knockback.setVelocityConfig(_Config());
        knockback.setPreMultiplier(1f);
        knockback.setDuration(0f);
        commandBuffer.putComponent(ref, KnockbackComponent.getComponentType(), knockback);
    }

    /** Настройки затухания отдачи берём из снаряда TriOrb_Red_Tier0 (как у отдачи взрыва в игре). */
    private static VelocityConfig _Config() {
        VelocityConfig c = _config;
        if (c != null) return c;
        try {
            Projectile red = Projectile.getAssetMap().getAsset("TriOrb_Red_Tier0");
            ExplosionConfig explosion = red == null ? null : red.getExplosionConfig();
            if (explosion != null) {
                Field f = ExplosionConfig.class.getDeclaredField("knockback");
                f.setAccessible(true);
                Knockback k = (Knockback) f.get(explosion);
                if (k != null) c = k.getVelocityConfig();
            }
        } catch (Throwable ignored) {
            c = null;
        }
        if (c == null) c = new VelocityConfig();
        _config = c;
        return c;
    }
}