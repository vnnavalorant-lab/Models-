package com.meumod.itensdinamicos.client;

import com.meumod.itensdinamicos.ItensDinamicos;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.SpecialGuiElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/** Registra a tecla que abre o painel (padrao: I). */
public final class ItensDinamicosClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        SpecialGuiElementRegistry.register(ctx -> new PreviaRenderer(ctx.vertexConsumers()));
        KeyMapping.Category categoria = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath(ItensDinamicos.ID, "geral"));
        KeyMapping abrir = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.itensdinamicos.painel", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I, categoria));
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (abrir.consumeClick()) {
                if (mc.screen == null) mc.setScreen(new PainelScreen());
            }
        });
    }
}
