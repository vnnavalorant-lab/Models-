package com.meumod.itensdinamicos;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

import java.nio.file.Path;
import java.util.Optional;

@Mod(ItensDinamicos.ID)
public final class ItensDinamicos {
    public static final String ID = "itensdinamicos";
    private static final Logger LOG = LogUtils.getLogger();

    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    /** Um unico item registrado; a aparencia e o nome mudam por componentes. */
    public static final RegistryObject<Item> ITEM = ITEMS.register("item",
            () -> new Item(new Item.Properties().setId(ITEMS.key("item"))));

    public ItensDinamicos(FMLJavaModLoadingContext context) {
        ITEMS.register(context.getModBusGroup());
        RegisterCommandsEvent.BUS.addListener(ItensCommand::register);
        AddPackFindersEvent.BUS.addListener(ItensDinamicos::addPack);
        pasta().toFile().mkdirs();
    }

    /** .minecraft/itens_dinamicos */
    public static Path pasta() {
        return FMLPaths.GAMEDIR.get().resolve("itens_dinamicos");
    }

    private static void addPack(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;

        // Roda toda vez que os recursos recarregam (inclusive com F3+T).
        event.addRepositorySource(consumer -> {
            Path gerado = FMLPaths.GAMEDIR.get().resolve("itens_dinamicos_gerado");
            try {
                for (String aviso : Conversor.gerar(pasta(), gerado)) LOG.warn(aviso);
            } catch (Exception e) {
                LOG.error("Falha ao gerar os itens dinamicos", e);
                return;
            }
            PackLocationInfo info = new PackLocationInfo("itens_dinamicos",
                    Component.literal("Itens Dinamicos (gerado)"), PackSource.BUILT_IN, Optional.empty());
            Pack pack = Pack.readMetaAndCreate(info, new PathPackResources.PathResourcesSupplier(gerado),
                    PackType.CLIENT_RESOURCES, new PackSelectionConfig(true, Pack.Position.TOP, false));
            if (pack != null) consumer.accept(pack);
        });
    }
}
