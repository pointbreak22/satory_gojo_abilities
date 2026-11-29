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
import com.hypixel.hytale.server.core.modules.entity.component.HeadRotation;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.entity.tracker.NetworkId;
import com.hypixel.hytale.server.core.modules.interaction.InteractionModule;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.RootInteraction;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.ParticleUtil;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Шары в ладонях во время зарядки. Пока идёт зарядка (первая операция цепочки TriOrb_Primary / TriOrb_Secondary /
 * TriOrb_Ability1 ещё не закончена), каждый такт отправляются короткоживущие частицы, поэтому шар следует за рукой
 * и гаснет за десятую долю секунды после отпускания. Эффект в самой зарядке (Effects.Particles) не годится:
 * игра не убирает его после броска.
 * <p>
 * Другим игрокам частица привязана к кости ладони (пакет SpawnModelParticles). Сам заряжающий свою модель в первом
 * лице не видит, и частица на кости ему не показывается, поэтому ему шар рисуется в мире у ладони относительно
 * взгляда: вперёд, вниз и в сторону нужной руки.
 * <p>
 * Фиолетовый — склейка: 0–0.5 с синий шар в руке синего, 0.5–1.0 с красный во второй руке, 1.0–1.5 с ладони
 * сходятся, 1.5–2.0 с синий и красный тают, а между ладонями растёт фиолетовый; дальше он растёт с силой каста.
 */
public class HandOrbSystem extends EntityTickingSystem<EntityStore> {

    /** Размер частицы по уровню заряда: те же значения, что у летящего шара того же уровня. */
    private static final float[] _SIZE = {0.10f, 0.14f, 0.19f, 0.25f, 0.30f, 0.35f};
    /** Пороги уровней синего и красного, секунд удержания (как в TriOrb_Primary/Secondary.json). */
    private static final float[] _TIER_AT = {0.25f, 0.5f, 1.0f, 1.5f, 2.0f, 2.5f};
    /** Фиолетовый: когда шары слились (первый уровень) и шаг следующих уровней, секунд (как в TriOrb_Ability1.json). */
    private static final float _MERGED_AT = 2.0f, _PURPLE_STEP = 0.5f;
    /** Кости рук: синий на R-Hand, красный и фиолетовый на L-Hand (в игре L-Hand оказалась правой рукой на экране). */
    private static final String _BLUE_NODE = "R-Hand", _RED_NODE = "L-Hand";
    /** Кому слать частицы: игроки в этом радиусе. */
    private static final double _VIEW_RADIUS = 64;
    /** Положение шара для самого игрока относительно глаз, блоков; _SIDE_MERGED — ладони сошлись. */
    private static final double _EYE = 1.6, _FORWARD = 0.6, _SIDE = 0.32, _SIDE_MERGED = 0.06, _DOWN = 0.3;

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
            String id = root.getId();
            if (!"TriOrb_Primary".equals(id) && !"TriOrb_Secondary".equals(id) && !"TriOrb_Ability1".equals(id)) continue;

            NetworkId netId = chunk.getComponent(index, NetworkId.getComponentType());
            TransformComponent transform = chunk.getComponent(index, TransformComponent.getComponentType());
            if (netId == null || transform == null) return;

            float t = chain.getTimeInSeconds();
            List<_Orb> orbs = new ArrayList<>(3);
            if ("TriOrb_Primary".equals(id)) orbs.add(new _Orb("Blue", _SizeAt(t), _BLUE_NODE, -_SIDE));
            else if ("TriOrb_Secondary".equals(id)) orbs.add(new _Orb("Red", _SizeAt(t), _RED_NODE, _SIDE));
            else _PurpleOrbs(t, orbs);
            if (orbs.isEmpty()) return;

            ModelParticle[] particles = new ModelParticle[orbs.size()];
            for (int i = 0; i < particles.length; i++) {
                _Orb o = orbs.get(i);
                particles[i] = new ModelParticle("TriOrb_" + o.color + "_Dot", o.size, null, EntityPart.Entity, o.node,
                        new Vector3f(), new Direction(), false, true);
            }
            SpawnModelParticles packet = new SpawnModelParticles(netId.getId(), particles);

            List<Ref<EntityStore>> viewers = new ArrayList<>();
            SpatialResource<Ref<EntityStore>, EntityStore> players = commandBuffer.getResource(EntityModule.get().getPlayerSpatialResourceType());
            if (players != null) players.getSpatialStructure().collect(transform.getPosition(), _VIEW_RADIUS, viewers);
            Ref<EntityStore> self = chunk.getReferenceTo(index);
            for (Ref<EntityStore> viewer : viewers) {
                if (viewer == null || !viewer.isValid() || viewer.equals(self)) continue;
                PlayerRef player = commandBuffer.getComponent(viewer, PlayerRef.getComponentType());
                if (player != null) player.getPacketHandler().write(packet);
            }
            _ShowToSelf(self, transform, chunk.getComponent(index, HeadRotation.getComponentType()), orbs, commandBuffer);
            return;
        }
    }

    /** Шары склейки фиолетового в момент t. */
    private static void _PurpleOrbs(float t, List<_Orb> orbs) {
        float small = _SIZE[1];
        // Ладони сходятся с 1.0 до 1.5 с.
        double side = t < 1.0f ? _SIDE : t < 1.5f ? _Lerp(_SIDE, _SIDE_MERGED, (t - 1.0f) / 0.5f) : _SIDE_MERGED;
        // Синий и красный тают с 1.5 до 2.0 с.
        float fade = t < 1.5f ? 1f : Math.max(0f, 1f - (t - 1.5f) / 0.5f);
        if (t < _MERGED_AT) {
            orbs.add(new _Orb("Blue", small * Math.min(1f, Math.max(0.05f, t / 0.5f)) * fade, _BLUE_NODE, -side));
            if (t >= 0.5f) orbs.add(new _Orb("Red", small * Math.min(1f, Math.max(0.05f, (t - 0.5f) / 0.5f)) * fade, _RED_NODE, side));
            if (t >= 1.5f) orbs.add(new _Orb("Purple", small * Math.max(0.05f, (t - 1.5f) / 0.5f), _RED_NODE, 0));
            return;
        }
        int tier = Math.min(_SIZE.length - 1, 1 + (int) ((t - _MERGED_AT) / _PURPLE_STEP));
        orbs.add(new _Orb("Purple", _SIZE[tier], _RED_NODE, 0));
    }

    /** Шары у ладоней для самого игрока: в мире, по взгляду. */
    private static void _ShowToSelf(Ref<EntityStore> self, TransformComponent transform, HeadRotation head, List<_Orb> orbs,
                                    CommandBuffer<EntityStore> commandBuffer) {
        if (head == null) return;
        Vector3d d = new Vector3d(head.getDirection());
        if (d.lengthSquared() < 1e-6) return;
        d.normalize();
        double hl = Math.sqrt(d.x * d.x + d.z * d.z);
        // Вправо от взгляда в координатах Hytale; проверено в игре: с обратным знаком шар оказывался у другой руки.
        double rx = hl > 1e-4 ? d.z / hl : 0, rz = hl > 1e-4 ? -d.x / hl : 0;
        Vector3d p = transform.getPosition();
        List<Ref<EntityStore>> me = new ArrayList<>(1);
        me.add(self);
        for (_Orb o : orbs) {
            if (o.size <= 0.005f) continue;
            ParticleUtil.spawnParticleEffect("TriOrb_" + o.color + "_Dot",
                    p.x + d.x * _FORWARD + rx * o.side, p.y + _EYE - _DOWN + d.y * _FORWARD, p.z + d.z * _FORWARD + rz * o.side,
                    0f, 0f, 0f, o.size, null, null, me, commandBuffer);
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

    private static double _Lerp(double a, double b, float k) {
        return a + (b - a) * k;
    }

    /** Один шар: цвет, размер, кость для других игроков и сдвиг вбок (вправо +) для самого игрока. */
    private record _Orb(String color, float size, String node, double side) {
    }
}
