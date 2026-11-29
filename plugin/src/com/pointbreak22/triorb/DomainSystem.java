package com.pointbreak22.triorb;

import com.hypixel.hytale.builtin.fallingblocks.FallingBlock;
import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.spatial.SpatialResource;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.entityeffect.config.EntityEffect;
import com.hypixel.hytale.server.core.entity.InteractionChain;
import com.hypixel.hytale.server.core.entity.InteractionManager;
import com.hypixel.hytale.server.core.entity.effect.EffectControllerComponent;
import com.hypixel.hytale.server.core.modules.entity.EntityModule;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.interaction.InteractionModule;
import com.hypixel.hytale.server.core.modules.interaction.interaction.config.RootInteraction;
import com.hypixel.hytale.server.core.modules.physics.component.Velocity;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.ParticleUtil;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.ChunkSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Расширение территории «Необъятная бездна» (клавиша 4-й способности: удержание 3 с со шкалой, TriOrb_Domain; при полной шкале снаряд-метка TriOrb_Domain_Marker).
 * Вокруг игрока на 15 секунд встаёт купол радиусом 50 блоков из чёрных блоков: снаружи тёмная сфера,
 * сквозь которую не видно, что внутри; внутри — тьма со вспыхивающими белыми звёздами и вихрями.
 * Все сущности и снаряды внутри, кроме создателя, замирают. Купол ставится только в пустые клетки и
 * затем убирается; список поставленных блоков пишется в файл, чтобы убрать их и после аварийного выхода.
 */
public class DomainSystem extends EntityTickingSystem<EntityStore> {

    static final String ROOT = "TriOrb_Domain";
    private static final int _RADIUS = 50;
    private static final float _DURATION = 15f;
    private static final String _BLOCK = "TriOrb_Void_Block";
    /** Блок купола из прошлых версий: тоже убирается, если остался в мире. */
    private static final String _OLD_BLOCK = "Build_Black_Cube";
    private static final int _PER_TICK = 4000;
    private static final float _FREEZE_PERIOD = 0.4f;

    private static Path _pendingFile;
    private static final List<int[]> _pendingRestore = new ArrayList<>();

    private static final class _Domain {
        final Ref<EntityStore> caster;
        java.util.UUID casterUuid;
        final Vector3d center;
        final List<int[]> shell;
        final List<int[]> placed = new ArrayList<>();
        /** Где каждый моб был, когда попал под купол: его держат в этой точке до конца бездны. */
        final Map<Ref<EntityStore>, Vector3d> pinned = new ConcurrentHashMap<>();
        int buildIndex;
        int restoreIndex;
        float left = _DURATION;
        float freezeTimer;
        float fxTimer;
        boolean restoring;

        _Domain(Ref<EntityStore> caster, Vector3d center, List<int[]> shell) {
            this.caster = caster;
            this.center = center;
            this.shell = shell;
        }
    }

    private static final Map<Ref<EntityStore>, _Domain> _domains = new ConcurrentHashMap<>();
    private final Map<Ref<EntityStore>, Integer> _lastChain = new ConcurrentHashMap<>();
    private final Random _rng = new Random();

    /** Файл со списком незаубранных блоков купола; при старте читаем и убираем их в первом же такте. */
    static void init(Path dataDirectory) {
        Safe.run("Domain.init", () -> {
            try {
                _Load(dataDirectory);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
    }

    private static void _Load(Path dataDirectory) throws IOException {
        {
            _pendingFile = dataDirectory.resolve("domain_blocks.txt");
            if (Files.exists(_pendingFile)) {
                for (String line : Files.readAllLines(_pendingFile, StandardCharsets.UTF_8)) {
                    String[] p = line.trim().split(" ");
                    if (p.length == 3) _pendingRestore.add(new int[]{Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])});
                }
            }
        }
    }

    /** Находится ли точка внутри действующей бездны (снаряды её создателя не замирают): там всё замирает. */
    static boolean frozenAt(Vector3d pos, java.util.UUID creator) {
        for (_Domain d : _domains.values()) {
            if (d.restoring || (creator != null && creator.equals(d.casterUuid))) continue;
            if (d.center.distanceSquared(pos) <= (double) _RADIUS * _RADIUS) return true;
        }
        return false;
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
        Safe.run("DomainSystem", () -> _Tick(dt, index, chunk, store, commandBuffer));
    }

    private void _Tick(float dt, int index, ArchetypeChunk<EntityStore> chunk, Store<EntityStore> store, CommandBuffer<EntityStore> commandBuffer) {
        Ref<EntityStore> self = chunk.getReferenceTo(index);
        World world = store.getExternalData().getWorld();

        if (!_pendingRestore.isEmpty()) {
            List<int[]> cells = new ArrayList<>(_pendingRestore);
            _pendingRestore.clear();
            world.execute(() -> Safe.run("Domain.restoreOld", () -> {
                for (int[] c : cells) _Erase(world, c[0], c[1], c[2]);
                _SavePending(List.of());
            }));
        }

        _CheckCast(index, chunk, self);
        _Domain domain = _domains.get(self);
        if (domain == null) return;

        // Стройка и уборка купола порциями, чтобы не подвесить игру.
        if (!domain.restoring) {
            if (domain.buildIndex < domain.shell.size()) {
                int from = domain.buildIndex, to = Math.min(domain.shell.size(), from + _PER_TICK);
                domain.buildIndex = to;
                List<int[]> part = domain.shell.subList(from, to);
                boolean last = to == domain.shell.size();
                world.execute(() -> Safe.run("Domain.build", () -> {
                    for (int[] c : part) if (_Place(world, c[0], c[1], c[2])) domain.placed.add(c);
                    if (last) _SavePending(domain.placed);
                }));
            }
            domain.left -= dt;
            _FreezeInside(commandBuffer, domain, dt);
            _Effects(commandBuffer, domain, dt);
            if (domain.left <= 0) domain.restoring = true;
        } else {
            int from = domain.restoreIndex, to = Math.min(domain.placed.size(), from + _PER_TICK);
            domain.restoreIndex = to;
            List<int[]> part = new ArrayList<>(domain.placed.subList(from, to));
            boolean last = to >= domain.placed.size();
            world.execute(() -> Safe.run("Domain.restore", () -> {
                for (int[] c : part) _Erase(world, c[0], c[1], c[2]);
                if (last) _SavePending(List.of());
            }));
            if (last) _domains.remove(self);
        }
    }

    private static final java.util.Set<Ref<EntityStore>> _requested = ConcurrentHashMap.newKeySet();

    /** Шкала зарядки дошла до конца (снаряд-метка TriOrb_Domain_Marker): поднять купол у игрока. */
    static void start(Ref<EntityStore> caster) {
        if (caster != null) _requested.add(caster);
    }

    private void _CheckCast(int index, ArchetypeChunk<EntityStore> chunk, Ref<EntityStore> self) {
        if (!_requested.remove(self) || _domains.containsKey(self)) return;
        TransformComponent t = chunk.getComponent(index, TransformComponent.getComponentType());
        if (t == null) return;
        Vector3d c = new Vector3d(Math.floor(t.getPosition().x) + 0.5, Math.floor(t.getPosition().y) + 1.0, Math.floor(t.getPosition().z) + 0.5);
        _Domain domain = new _Domain(self, c, _Shell(c));
        PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
        domain.casterUuid = player == null ? null : player.getUuid();
        _domains.put(self, domain);
    }
    /** Клетки сферической оболочки толщиной в блок, сверху вниз по слоям (купол «опускается»). */
    private static List<int[]> _Shell(Vector3d c) {
        List<int[]> cells = new ArrayList<>();
        int cx = (int) Math.floor(c.x), cy = (int) Math.floor(c.y), cz = (int) Math.floor(c.z);
        double inner = (_RADIUS - 0.9) * (_RADIUS - 0.9), outer = (_RADIUS + 0.1) * (_RADIUS + 0.1);
        for (int dy = _RADIUS; dy >= -_RADIUS; dy--)
            for (int dx = -_RADIUS; dx <= _RADIUS; dx++)
                for (int dz = -_RADIUS; dz <= _RADIUS; dz++) {
                    double d2 = dx * dx + dy * dy + dz * dz;
                    if (d2 >= inner && d2 <= outer) cells.add(new int[]{cx + dx, cy + dy, cz + dz});
                }
        return cells;
    }

    /** Ставит чёрный блок купола только в пустую клетку. */
    private static boolean _Place(World world, int x, int y, int z) {
        ChunkStore chunkStore = world.getChunkStore();
        Ref<ChunkStore> sectionRef = chunkStore.getChunkSectionReferenceAtBlock(x, y, z);
        if (sectionRef == null || !sectionRef.isValid()) return false;
        Store<ChunkStore> ecs = chunkStore.getStore();
        BlockSection blocks = ecs.getComponent(sectionRef, BlockSection.getComponentType());
        ChunkSection section = ecs.getComponent(sectionRef, ChunkSection.getComponentType());
        if (blocks == null || section == null || blocks.get(x, y, z) != 0) return false;
        BlockType black = BlockType.getAssetMap().getAsset(_BLOCK);
        int id = BlockType.getAssetMap().getIndex(_BLOCK);
        if (black == null || id <= 0) return false;
        if (!BlockOperations.setBlock(chunkStore, sectionRef, x, y, z, id, black, 0, 0, 0)) return false;
        BlockOperations.updateBlockArea(chunkStore, section, blocks, black, 0, x, y, z);
        return true;
    }

    /** Убирает блок купола (только если в клетке всё ещё чёрный блок купола). */
    private static void _Erase(World world, int x, int y, int z) {
        ChunkStore chunkStore = world.getChunkStore();
        Ref<ChunkStore> sectionRef = chunkStore.getChunkSectionReferenceAtBlock(x, y, z);
        if (sectionRef == null || !sectionRef.isValid()) return;
        Store<ChunkStore> ecs = chunkStore.getStore();
        BlockSection blocks = ecs.getComponent(sectionRef, BlockSection.getComponentType());
        ChunkSection section = ecs.getComponent(sectionRef, ChunkSection.getComponentType());
        if (blocks == null || section == null) return;
        int id = blocks.get(x, y, z);
        String key = id == BlockType.getAssetMap().getIndex(_BLOCK) ? _BLOCK : id == BlockType.getAssetMap().getIndex(_OLD_BLOCK) ? _OLD_BLOCK : null;
        if (key == null) return;
        BlockType black = BlockType.getAssetMap().getAsset(key);
        if (!BlockOperations.setBlock(chunkStore, sectionRef, x, y, z, 0, BlockType.EMPTY, 0, 0, 0)) return;
        BlockOperations.updateBlockArea(chunkStore, section, blocks, black, 0, x, y, z);
    }

    private static void _SavePending(List<int[]> cells) {
        if (_pendingFile == null) return;
        try {
            if (cells.isEmpty()) {
                Files.deleteIfExists(_pendingFile);
                return;
            }
            Files.createDirectories(_pendingFile.getParent());
            StringBuilder sb = new StringBuilder();
            for (int[] c : cells) sb.append(c[0]).append(' ').append(c[1]).append(' ').append(c[2]).append('\n');
            Files.writeString(_pendingFile, sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            // Не удалось записать список: купол всё равно уберётся по таймеру, файл нужен только на случай вылета.
        }
    }

    /** Замораживает всех внутри, кроме создателя: скорость в ноль и эффект «зависания» без движения и атак. */
    private static void _FreezeInside(CommandBuffer<EntityStore> commandBuffer, _Domain d, float dt) {
        d.freezeTimer -= dt;
        boolean refreshEffect = d.freezeTimer <= 0;
        if (refreshEffect) d.freezeTimer = _FREEZE_PERIOD;
        List<Ref<EntityStore>> found = new ArrayList<>();
        SpatialResource<Ref<EntityStore>, EntityStore> entities = commandBuffer.getResource(EntityModule.get().getEntitySpatialResourceType());
        if (entities != null) entities.getSpatialStructure().collect(d.center, _RADIUS, found);
        SpatialResource<Ref<EntityStore>, EntityStore> players = commandBuffer.getResource(EntityModule.get().getPlayerSpatialResourceType());
        if (players != null) players.getSpatialStructure().collect(d.center, _RADIUS, found);
        EntityEffect halt = refreshEffect ? EntityEffect.getAssetMap().getAsset("TriOrb_Void_Frozen") : null;
        EntityEffect dark = refreshEffect ? EntityEffect.getAssetMap().getAsset("TriOrb_Void_Dark") : null;
        if (dark != null && d.caster.isValid()) {
            EffectControllerComponent ce = commandBuffer.getComponent(d.caster, EffectControllerComponent.getComponentType());
            if (ce != null) ce.addEffect(d.caster, dark, commandBuffer);
        }
        for (Ref<EntityStore> ref : found) {
            if (ref == null || !ref.isValid() || ref.equals(d.caster)) continue;
            // Игрокам внутри — тёмная пелена на экране.
            if (dark != null && commandBuffer.getComponent(ref, PlayerRef.getComponentType()) != null) {
                EffectControllerComponent pe = commandBuffer.getComponent(ref, EffectControllerComponent.getComponentType());
                if (pe != null) pe.addEffect(ref, dark, commandBuffer);
            }
            if (commandBuffer.getComponent(ref, FallingBlock.getComponentType()) != null) continue;
            Velocity v = commandBuffer.getComponent(ref, Velocity.getComponentType());
            if (v != null) v.setZero();
            // Мобы ходят своим ИИ и сами набирают скорость, поэтому каждый такт возвращаем их в точку,
            // где их застал купол: внутри бездны они стоят на месте.
            if (commandBuffer.getComponent(ref, PlayerRef.getComponentType()) == null) {
                TransformComponent tr = commandBuffer.getComponent(ref, TransformComponent.getComponentType());
                if (tr != null) tr.setPosition(d.pinned.computeIfAbsent(ref, k -> new Vector3d(tr.getPosition())));
                // И не дают ударить: всё, что моб начал (замах, атака), обрывается сразу.
                InteractionManager manager = commandBuffer.getComponent(ref, InteractionModule.get().getInteractionManagerComponent());
                if (manager != null && !manager.getChains().isEmpty())
                    for (InteractionChain chain : new ArrayList<>(manager.getChains().values())) manager.cancelChains(chain);
            }
            if (halt != null) {
                EffectControllerComponent effects = commandBuffer.getComponent(ref, EffectControllerComponent.getComponentType());
                if (effects != null) effects.addEffect(ref, halt, commandBuffer);
            }
        }
    }

    /** Внутри купола: белые звёзды и вихри вокруг создателя (их видят игроки внутри). */
    private void _Effects(CommandBuffer<EntityStore> commandBuffer, _Domain d, float dt) {
        d.fxTimer -= dt;
        if (d.fxTimer > 0) return;
        d.fxTimer = 0.15f;
        List<Ref<EntityStore>> viewers = new ArrayList<>();
        SpatialResource<Ref<EntityStore>, EntityStore> players = commandBuffer.getResource(EntityModule.get().getPlayerSpatialResourceType());
        if (players == null) return;
        players.getSpatialStructure().collect(d.center, _RADIUS, viewers);
        if (viewers.isEmpty()) return;
        TransformComponent ct = d.caster.isValid() ? commandBuffer.getComponent(d.caster, TransformComponent.getComponentType()) : null;
        Vector3d focus = ct == null ? d.center : new Vector3d(ct.getPosition()).add(0, 1.6, 0);
        for (int i = 0; i < 14; i++) {
            double r = 6 + _rng.nextDouble() * 34;
            double a = _rng.nextDouble() * Math.PI * 2, b = (_rng.nextDouble() - 0.35) * Math.PI * 0.6;
            ParticleUtil.spawnParticleEffect("TriOrb_Void_Star", focus.x + Math.cos(a) * Math.cos(b) * r, focus.y + Math.sin(b) * r,
                    focus.z + Math.sin(a) * Math.cos(b) * r, 0f, 0f, 0f, 0.05f + _rng.nextFloat() * 0.12f, null, null, viewers, commandBuffer);
        }
        for (int i = 0; i < 3; i++) {
            double r = 10 + _rng.nextDouble() * 25, a = _rng.nextDouble() * Math.PI * 2;
            ParticleUtil.spawnParticleEffect("TriOrb_Void_Wisp", focus.x + Math.cos(a) * r, focus.y + (_rng.nextDouble() - 0.3) * 10,
                    focus.z + Math.sin(a) * r, 0f, 0f, 0f, 1.2f + _rng.nextFloat(), null, null, viewers, commandBuffer);
        }
    }
}
