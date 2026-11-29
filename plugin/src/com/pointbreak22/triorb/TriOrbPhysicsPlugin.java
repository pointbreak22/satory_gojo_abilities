package com.pointbreak22.triorb;

import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;

import java.util.logging.Level;

/**
 * Серверная часть мода TriOrb. Шары Blue и Red из ассет-пака двигают сущности взрывом с отдачей,
 * а этот плагин при их попадании вырывает блоки вокруг точки удара и запускает их падающими блоками:
 * Blue тянет к точке удара, Red отбрасывает от неё.
 */
public class TriOrbPhysicsPlugin extends JavaPlugin {

    public TriOrbPhysicsPlugin(JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        getEntityStoreRegistry().registerSystem(new OrbImpactSystem());
        getEntityStoreRegistry().registerSystem(new OrbFlightSystem());
        getEntityStoreRegistry().registerSystem(new HandOrbSystem());
        getEntityStoreRegistry().registerSystem(new PurpleBeamSystem());
        getEntityStoreRegistry().registerSystem(new BlinkSystem());
        getEntityStoreRegistry().registerSystem(new ToggleKeySystem());
        getEntityStoreRegistry().registerSystem(new KeepBlockRotation());
        DomainSystem.init(getDataDirectory());
        GojoMode.init(getDataDirectory());
        getCommandRegistry().registerCommand(new SatoruCommand());
        getEntityStoreRegistry().registerSystem(new DomainSystem());
        getEntityStoreRegistry().registerSystem(new Infinity.LegacyProjectiles());
        getEntityStoreRegistry().registerSystem(new Infinity.StandardProjectiles());
        getEntityStoreRegistry().registerSystem(new Infinity.DamageFilter());
        getLogger().at(Level.INFO).log("TriOrb loaded: Blue, Red, Purple, Unlimited Void (H), Infinity, blink (Shift); /satoru toggles");
    }

    @Override
    protected void start() {
        Safe.run("start", () -> {
            com.hypixel.hytale.server.core.modules.interaction.interaction.UnarmedInteractions empty =
                    com.hypixel.hytale.server.core.modules.interaction.interaction.UnarmedInteractions.getAssetMap().getAsset("Empty");
            getLogger().at(Level.INFO).log("TriOrb: empty hands LMB = " + (empty == null ? null : empty.getInteractions().get(com.hypixel.hytale.protocol.InteractionType.Primary)));
        });
    }
}
