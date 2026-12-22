package com.meumod.itensdinamicos.mixin;

import com.meumod.itensdinamicos.ItensDinamicos;
import com.meumod.itensdinamicos.MalhaRenderer;
import com.mojang.serialization.MapCodec;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Registra o tipo "itensdinamicos:malha". */
@Mixin(value = SpecialModelRenderers.class, remap = false)
public abstract class RegistrarMalhaMixin {
    @Shadow @Final
    private static ExtraCodecs.LateBoundIdMapper<Identifier, MapCodec<? extends SpecialModelRenderer.Unbaked>> ID_MAPPER;

    @Inject(method = "bootstrap", at = @At("TAIL"), remap = false)
    private static void itensdinamicos$registrar(CallbackInfo ci) {
        ID_MAPPER.put(Identifier.fromNamespaceAndPath(ItensDinamicos.ID, "malha"), MalhaRenderer.Unbaked.CODEC);
    }
}
