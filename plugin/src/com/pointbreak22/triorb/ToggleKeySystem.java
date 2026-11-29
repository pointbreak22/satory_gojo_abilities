package com.pointbreak22.triorb;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.modules.interaction.Interactions;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

/**
 * Привязки действий игрока к способностям Годжо (запись на самом игроке важнее действий предмета и пустой руки).
 * <ul>
 * <li>Способности включены (/satoru): 4-я способность (H) — «Необъятная бездна»; шары и луч даёт пустая рука
 * (Server/Item/Unarmed/Interactions/Empty.json), на игроке ничего не записано.</li>
 * <li>Выключены: H ничего не делает; пока руки пустые, ЛКМ — обычный удар и взаимодействие, ПКМ и
 * клавиша способности ничего не делают; с предметом в руке — действия предмета.</li>
 * </ul>
 * Заодно снимает старые привязки TriOrb_Toggle и шары режима /satoro от прошлых версий.
 */
public class ToggleKeySystem extends EntityTickingSystem<EntityStore> {

    private static final String _TOGGLE = "TriOrb_Toggle";
    private static final String _PLAIN = "TriOrb_Plain_Primary";
    private static final String _NOTHING = "TriOrb_Nothing";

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
        Safe.run("ToggleKeySystem", () -> {
            Interactions interactions = chunk.getComponent(index, Interactions.getComponentType());
            if (interactions == null) {
                commandBuffer.ensureAndGetComponent(chunk.getReferenceTo(index), Interactions.getComponentType())
                        .setInteractionId(InteractionType.Ability4, DomainSystem.ROOT);
                return;
            }
            PlayerRef playerRef = chunk.getComponent(index, PlayerRef.getComponentType());
            boolean enabled = playerRef == null || GojoMode.isEnabled(playerRef.getUuid());

            _Set(interactions, InteractionType.Ability4, enabled ? DomainSystem.ROOT : _NOTHING);

            for (InteractionType key : new InteractionType[]{InteractionType.Ability2, InteractionType.Ability3})
                if (_TOGGLE.equals(interactions.getInteractionId(key))) interactions.removeInteractionId(key);

            Player player = chunk.getComponent(index, Player.getComponentType());
            boolean emptyHands = player != null && player.getInventory() != null && ItemStack.isEmpty(player.getInventory().getItemInHand());
            if (!enabled && emptyHands) {
                _Set(interactions, InteractionType.Primary, _PLAIN);
                _Set(interactions, InteractionType.Secondary, _NOTHING);
                _Set(interactions, InteractionType.Ability1, _NOTHING);
            } else {
                _Clear(interactions, InteractionType.Primary, _PLAIN, "TriOrb_Primary");
                _Clear(interactions, InteractionType.Secondary, _NOTHING, "TriOrb_Secondary");
                _Clear(interactions, InteractionType.Ability1, _NOTHING, "TriOrb_Ability1");
            }
        });
    }

    private static void _Set(Interactions interactions, InteractionType type, String id) {
        if (!id.equals(interactions.getInteractionId(type))) interactions.setInteractionId(type, id);
    }

    /** Снимает привязку, только если она наша (чужие привязки не трогаем). */
    private static void _Clear(Interactions interactions, InteractionType type, String ours, String old) {
        String id = interactions.getInteractionId(type);
        if (ours.equals(id) || old.equals(id)) interactions.removeInteractionId(type);
    }
}
