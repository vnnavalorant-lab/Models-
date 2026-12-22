package com.meumod.itensdinamicos.mixin;

import com.meumod.itensdinamicos.Ajustes;
import com.meumod.itensdinamicos.Conversor;
import com.meumod.itensdinamicos.ItensDinamicos;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.resources.ClientPackSource;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

/** Adiciona o resource pack gerado; roda a cada recarregamento (inclusive F3+T). */
@Mixin(PackRepository.class)
public abstract class PacoteMixin {
    @Shadow @Final @Mutable
    private Set<RepositorySource> sources;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void itensdinamicos$adicionar(CallbackInfo ci) {
        // So o repositorio de resource packs do cliente (nao o de datapacks).
        if (sources.stream().noneMatch(s -> s instanceof ClientPackSource)) return;
        Set<RepositorySource> novas = new LinkedHashSet<>(sources);
        novas.add(consumer -> {
            Path gerado = FabricLoader.getInstance().getGameDir().resolve("itens_dinamicos_gerado");
            try {
                Ajustes.carregar(ItensDinamicos.pasta());
                for (String aviso : Conversor.gerar(ItensDinamicos.pasta(), gerado))
                    LogUtils.getLogger().warn(aviso);
            } catch (Exception e) {
                LogUtils.getLogger().error("Falha ao gerar os itens dinamicos", e);
                return;
            }
            PackLocationInfo info = new PackLocationInfo("itens_dinamicos",
                    Component.literal("Itens Dinamicos (gerado)"), PackSource.BUILT_IN, Optional.empty());
            Pack pack = Pack.readMetaAndCreate(info, new PathPackResources.PathResourcesSupplier(gerado),
                    PackType.CLIENT_RESOURCES, new PackSelectionConfig(true, Pack.Position.TOP, false));
            if (pack != null) consumer.accept(pack);
        });
        sources = novas;
    }
}
