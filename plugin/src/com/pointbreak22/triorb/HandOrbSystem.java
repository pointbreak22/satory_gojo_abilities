package com.pointbreak22.triorb;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.spatial.SpatialResource;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.Direction;
import com.hypixel.hytale.protocol.EntityPart;
import com.hypixel.hytale.protocol.InteractionState;
import com.hypixel.hytale.protocol.ModelParticle;
import com.hypixel.hytale.protocol.packets.entities.SpawnModelParticles;
import com.hypixel.hytale.server.core.entity.InteractionChain;
import com.hypixel.hytale.server.core.entity.InteractionManager;
import com.hypixel.hytale.server.core.modules.entity.EntityModule;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.modules.interaction.InteractionModule;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.RootInteraction;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Шар в правой ладони во время зарядки Blue (ЛКМ) и Red (ПКМ). Пока идёт зарядка (первая операция цепочки
 * TriOrb_Primary / TriOrb_Secondary ещё не закончена), каждый такт игрокам рядом отправляется короткоживущая
 * частица, привязанная к кости R-Hand персонажа (пакет SpawnModelParticles), поэтому шар следует за ладонью
 * при любой анимации. Размер растёт с временем удержания ровно как у летящего шара того же уровня.
 * Как только кнопку отпустили, новые частицы не отправляются и шар гаснет за десятую долю секунды.
 * Эффект в самой зарядке (Effects.Particles) не годится: игра не убирает его после броска.
 */
public class HandOrbSystem extends EntityTickingSystem<EntityStore> {

    /** Размер частицы по уровню заряда: те же значения, что у частиц летящего шара TriOrb_*_Fly_TN. */
    private static final float[] _SIZE = {0.10f, 0.14f, 0.19f, 0.25f, 0.30f, 0.35f};
    /** Пороги уровней, секунд удержания (как в TriOrb_Primary/Secondary.json). */
    private static final float[] _TIER_AT = {0.25f, 0.5f, 1.0f, 1.5f, 2.0f, 2.5f};
    /** За сколько секунд шар вырастает из точки до первого уровня. */
    private static final float _APPEAR = 0.25f;
    /** Кость персонажа, к которой привязан шар (синий — к R-Hand, красный и фиолетовый — к L-Hand: в игре L-Hand оказалась правой рукой на экране). */
    private static final String _NODE = "R-Hand";
    /** Кому слать частицы: игроки в этом радиусе. */
    private static final double _VIEW_RADIUS = 64;

    @Override
    public Query<EntityStore> getQuery() {
        return InteractionModule.get().getInteractionManagerComponent();
    }

    @Override
    public boolean isParallel(int archetypeChunkSize, int taskCount) {
        return false;
    }

    @Override
    public void tick(float dt, int index, ArchetypeChunk<EntityStore> chunk, Store<EntityStore> store, CommandBuffer<EntityStore> commandBuffer) {
        Safe.run("HandOrbSystem", () -> _Tick(index, chunk, commandBuffer));
    }

    private void _Tick(int index, ArchetypeChunk<EntityStore> chunk, CommandBuffer<EntityStore> commandBuffer) {
        InteractionManager manager = chunk.getComponent(index, InteractionModule.get().getInteractionManagerComponent());
        if (manager == null || manager.getChains().isEmpty()) return;

        for (InteractionChain chain : manager.getChains().values()) {
            if (chain.getServerState() != InteractionState.NotFinished || chain.getOperationIndex() != 0) continue;
            RootInteraction root = chain.getInitialRootInteraction();
            if (root == null) continue;
            String color;
            if ("TriOrb_Primary".equals(root.getId())) color = "Blue";
            else if ("TriOrb_Secondary".equals(root.getId())) color = "Red";
            else if ("TriOrb_Ability1".equals(root.getId())) color = "Purple";
            else continue;

            NetworkId netId = chunk.getComponent(index, NetworkId.getComponentType());
            TransformComponent transform = chunk.getComponent(index, TransformComponent.getComponentType());
            if (netId == null || transform == null) return;

            ModelParticle particle = new ModelParticle("TriOrb_" + color + "_Dot", _SizeAt(chain.getTimeInSeconds()), null,
                    EntityPart.Entity, "Blue".equals(color) ? "R-Hand" : "L-Hand", new Vector3f(), new Direction(), false, true);
            SpawnModelParticles packet = new SpawnModelParticles(netId.getId(), new ModelParticle[]{particle});

            List<Ref<EntityStore>> viewers = new ArrayList<>();
            SpatialResource<Ref<EntityStore>, EntityStore> players = commandBuffer.getResource(EntityModule.get().getPlayerSpatialResourceType());
            if (players != null) players.getSpatialStructure().collect(transform.getPosition(), _VIEW_RADIUS, viewers);
            Ref<EntityStore> self = chunk.getReferenceTo(index);
            if (!viewers.contains(self)) viewers.add(self);
            for (Ref<EntityStore> viewer : viewers) {
                if (viewer == null || !viewer.isValid()) continue;
                PlayerRef player = commandBuffer.getComponent(viewer, PlayerRef.getComponentType());
                if (player != null) player.getPacketHandler().write(packet);
            }
            return;
        }
    }

    private static float _SizeAt(float t) {
        // До 0.25 с это может быть обычный клик рукой: шар только начинает проступать.
        if (t < _TIER_AT[0]) return _SIZE[0] * Math.max(0.05f, t / _TIER_AT[0]);
        int tier = 0;
        for (int i = _TIER_AT.length - 1; i >= 0; i--) {
            if (t >= _TIER_AT[i]) {
                tier = i;
                break;
            }
        }
        return _SIZE[tier];
    }
}
