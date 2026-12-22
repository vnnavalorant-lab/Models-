package com.meumod.itensdinamicos;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;

import java.nio.file.Path;

public final class ItensDinamicos implements ModInitializer {
    public static final String ID = "itensdinamicos";
    /** Um unico item registrado; a aparencia e o nome mudam por componentes. */
    public static Item ITEM;

    @Override
    public void onInitialize() {
        ResourceKey<Item> chave = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(ID, "item"));
        ITEM = Registry.register(BuiltInRegistries.ITEM, chave, new Item(new Item.Properties().setId(chave)));
        CommandRegistrationCallback.EVENT.register(
                (dispatcher, registros, ambiente) -> ItensCommand.register(dispatcher));
        pasta().toFile().mkdirs();
    }

    /** .minecraft/itens_dinamicos */
    public static Path pasta() {
        return FabricLoader.getInstance().getGameDir().resolve("itens_dinamicos");
    }
}
