package com.pointbreak22.triorb;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractPlayerCommand;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;

/**
 * /satoru включает и выключает все способности Годжо у игрока: шары и луч с пустыми руками,
 * Бесконечность, блинк на Shift и «Необъятную бездну» на H. Выключенные способности не мешают:
 * пустая рука бьёт и взаимодействует как в обычной игре (ToggleKeySystem подменяет её действия).
 */
public class SatoruCommand extends AbstractPlayerCommand {

    public SatoruCommand() {
        super("satoru", "Turn Gojo abilities on or off");
        // Команда доступна любому игроку в любом режиме.
        requireNoPermission();
    }

    @Override
    protected void execute(CommandContext context, Store<EntityStore> store, Ref<EntityStore> ref, PlayerRef playerRef, World world) {
        boolean on = GojoMode.toggle(playerRef.getUuid());
        context.sendMessage(Message.raw(on
                ? "Satoru: ON. Empty hands: LMB Blue, RMB Red, ability key Purple; H - Unlimited Void; Shift - blink; Infinity."
                : "Satoru: OFF. Gojo abilities are disabled. /satoru to turn them on."));
    }
}
