package com.pointbreak22.triorb;

import com.hypixel.hytale.builtin.fallingblocks.FallingBlock;
import com.hypixel.hytale.component.AddReason;
import com.hypixel.hytale.component.Holder;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.BlockMaterial;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockType;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.RotationTuple;
import com.hypixel.hytale.math.vector.Rotation3f;
import com.hypixel.hytale.server.core.modules.entity.component.TransformComponent;
import com.hypixel.hytale.server.core.modules.physics.component.Velocity;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.chunk.BlockOperations;
import com.hypixel.hytale.server.core.universe.world.chunk.section.BlockSection;
import com.hypixel.hytale.server.core.universe.world.chunk.section.ChunkSection;
import com.hypixel.hytale.server.core.universe.world.storage.ChunkStore;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Вырывает блоки в шаре вокруг точки удара и превращает их в падающие блоки с начальной скоростью.
 * Повторяет встроенный FallingBlock.fallBlock, но до добавления сущности задаёт ей скорость.
 * Падающий блок дальше летит по встроенной физике и при касании земли снова становится блоком.
 */
final class BlockForce {

    /** Радиус в блоках по уровню заряда 0..5. */
    private static final int[] _RADIUS = {3, 5, 7, 9, 11, 13};
    /** Сколько блоков самое большее срывается одним шаром, чтобы не уронить сервер. */
    private static final int[] _MAX_BLOCKS = {30, 80, 160, 260, 390, 520};
    /** Сила толчка Red по уровню заряда, блоков в секунду. */
    private static final double[] _PUSH_SPEED = {7, 11, 15, 20, 30, 40};
    /** Множитель скорости притяжения Blue: скорость = расстояние * множитель. */
    private static final double[] _PULL_GAIN = {2.0, 2.4, 2.8, 3.2, 4.0, 4.8};
    /** Подброс вверх, чтобы блок не цеплялся за соседей и не падал сразу. */
    private static final double _LIFT = 3.0;

    private BlockForce() {
    }

    /** Удар шара: полный радиус и предел блоков по уровню заряда. */
    static void apply(World world, Vector3d center, boolean pull, int tier) {
        apply(world, center, pull, tier, _RADIUS[tier], _MAX_BLOCKS[tier]);
    }

    /** Срывает блоки в шаре радиуса r вокруг center, не больше maxBlocks; сила по уровню tier. */
    static void apply(World world, Vector3d center, boolean pull, int tier, int r, int maxBlocks) {
        int cx = (int) Math.floor(center.x);
        int cy = (int) Math.floor(center.y);
        int cz = (int) Math.floor(center.z);

        ChunkStore chunkStore = world.getChunkStore();
        Store<ChunkStore> chunkEcs = chunkStore.getStore();
        Store<EntityStore> entityEcs = world.getEntityStore().getStore();

        // Сначала ближние блоки: при ограничении по числу срываются те, что у точки удара.
        List<int[]> cells = new ArrayList<>();
        for (int dx = -r; dx <= r; dx++)
            for (int dy = -r; dy <= r; dy++)
                for (int dz = -r; dz <= r; dz++) {
                    int d2 = dx * dx + dy * dy + dz * dz;
                    if (d2 <= r * r) cells.add(new int[]{dx, dy, dz, d2});
                }
        cells.sort((a, b) -> Integer.compare(a[3], b[3]));

        int launched = 0;
        for (int[] c : cells) {
            if (launched >= maxBlocks) break;
            int x = cx + c[0], y = cy + c[1], z = cz + c[2];
            double bx = x + 0.5 - center.x, by = y + 0.5 - center.y, bz = z + 0.5 - center.z;
            double dist = Math.sqrt(bx * bx + by * by + bz * bz);
            double vx, vy, vz;
            if (dist < 0.3) {
                vx = 0; vy = pull ? 0 : _PUSH_SPEED[tier]; vz = 0;
            } else {
                double nx = bx / dist, ny = by / dist, nz = bz / dist;
                if (pull) {
                    double s = Math.min(dist * _PULL_GAIN[tier], 30);
                    vx = -nx * s; vy = -ny * s + _LIFT; vz = -nz * s;
                } else {
                    double s = _PUSH_SPEED[tier] * (1.0 - 0.5 * dist / r);
                    vx = nx * s; vy = ny * s + _LIFT; vz = nz * s;
                }
            }
            if (_Launch(chunkStore, chunkEcs, entityEcs, x, y, z, vx, vy, vz)) launched++;
        }
    }

    private static boolean _Launch(ChunkStore chunkStore, Store<ChunkStore> chunkEcs, Store<EntityStore> entityEcs,
                                   int x, int y, int z, double vx, double vy, double vz) {
        Ref<ChunkStore> sectionRef = chunkStore.getChunkSectionReferenceAtBlock(x, y, z);
        if (sectionRef == null || !sectionRef.isValid()) return false;
        BlockSection blocks = chunkEcs.getComponent(sectionRef, BlockSection.getComponentType());
        ChunkSection section = chunkEcs.getComponent(sectionRef, ChunkSection.getComponentType());
        if (blocks == null || section == null) return false;

        int id = blocks.get(x, y, z);
        BlockType type = BlockType.getAssetMap().getAsset(id);
        if (!_CanMove(type)) return false;

        int rotationIndex = blocks.getRotationIndex(x, y, z);
        RotationTuple rotation = RotationTuple.get(rotationIndex);
        Holder<EntityStore> holder = FallingBlock.generateFallingBlock(
                type, new Vector3d(x + 0.5, y + 0.5, z + 0.5), rotation, type.getFallingBlockSettings());
        if (holder == null) return false;

        if (!BlockOperations.setBlock(chunkStore, sectionRef, x, y, z, 0, BlockType.EMPTY, 0, 0, 0)) return false;
        BlockOperations.updateBlockArea(chunkStore, section, blocks, type, rotationIndex, x, y, z);

        holder.ensureAndGetComponent(Velocity.getComponentType()).set(vx, vy, vz);
        TransformComponent transform = holder.getComponent(TransformComponent.getComponentType());
        Rotation3f start = transform == null ? null : new Rotation3f(transform.getRotation());
        Ref<EntityStore> spawned = entityEcs.addEntity(holder, AddReason.SPAWN);
        if (start != null) KeepBlockRotation.remember(spawned, start, type);
        return true;
    }

    /** Можно ли лучу разрушить блок в клетке: твёрдый обычный блок (те же правила, что для полёта блоков). */
    static boolean isBreakable(World world, int x, int y, int z) {
        ChunkStore chunkStore = world.getChunkStore();
        Ref<ChunkStore> sectionRef = chunkStore.getChunkSectionReferenceAtBlock(x, y, z);
        if (sectionRef == null || !sectionRef.isValid()) return false;
        BlockSection blocks = chunkStore.getStore().getComponent(sectionRef, BlockSection.getComponentType());
        return blocks != null && _CanMove(BlockType.getAssetMap().getAsset(blocks.get(x, y, z)));
    }

    /** Загружена ли секция чанка с этой клеткой (за пределами загруженного мира луч блинка дальше не идёт). */
    static boolean isLoaded(World world, int x, int y, int z) {
        Ref<ChunkStore> sectionRef = world.getChunkStore().getChunkSectionReferenceAtBlock(x, y, z);
        return sectionRef != null && sectionRef.isValid();
    }

    /** Есть ли в клетке твёрдый блок (любой, в том числе неразрушаемый): луч в него упирается. */
    static boolean isSolid(World world, int x, int y, int z) {
        ChunkStore chunkStore = world.getChunkStore();
        Ref<ChunkStore> sectionRef = chunkStore.getChunkSectionReferenceAtBlock(x, y, z);
        if (sectionRef == null || !sectionRef.isValid()) return false;
        BlockSection blocks = chunkStore.getStore().getComponent(sectionRef, BlockSection.getComponentType());
        if (blocks == null) return false;
        BlockType type = BlockType.getAssetMap().getAsset(blocks.get(x, y, z));
        return type != null && type.getMaterial() == BlockMaterial.Solid;
    }

    /** Стирает блок без выпадения ресурсов (луч Purple). Возвращает true, если блок убран. */
    static boolean erase(World world, int x, int y, int z) {
        ChunkStore chunkStore = world.getChunkStore();
        Ref<ChunkStore> sectionRef = chunkStore.getChunkSectionReferenceAtBlock(x, y, z);
        if (sectionRef == null || !sectionRef.isValid()) return false;
        Store<ChunkStore> chunkEcs = chunkStore.getStore();
        BlockSection blocks = chunkEcs.getComponent(sectionRef, BlockSection.getComponentType());
        ChunkSection section = chunkEcs.getComponent(sectionRef, ChunkSection.getComponentType());
        if (blocks == null || section == null) return false;
        int id = blocks.get(x, y, z);
        BlockType type = BlockType.getAssetMap().getAsset(id);
        if (!_CanMove(type)) return false;
        int rotationIndex = blocks.getRotationIndex(x, y, z);
        if (!BlockOperations.setBlock(chunkStore, sectionRef, x, y, z, 0, BlockType.EMPTY, 0, 0, 0)) return false;
        BlockOperations.updateBlockArea(chunkStore, section, blocks, type, rotationIndex, x, y, z);
        return true;
    }

    /** Двигаются только твёрдые обычные блоки: не воздух, не неразрушаемые и не хранилища с содержимым. */
    private static boolean _CanMove(BlockType type) {
        if (type == null || type.getMaterial() != BlockMaterial.Solid) return false;
        String id = type.getId();
        if (id == null) return false;
        String low = id.toLowerCase(Locale.ROOT);
        return !(low.contains("bedrock") || low.contains("unbreakable") || low.contains("barrier")
                || low.contains("chest") || low.contains("bench") || low.contains("container")
                || low.contains("portal") || low.contains("spawner") || low.contains("door")
                || low.contains("bed") || low.contains("sign"));
    }
}
