package com.meumod.itensdinamicos.mixin;

import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.renderer.block.model.ItemTransform;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Type;

/** Remove os limites da aba Display (translacao de -80 a 80, escala ate 4). */
@Mixin(targets = "net.minecraft.client.renderer.block.model.ItemTransform$Deserializer", remap = false)
public abstract class DisplaySemLimiteMixin {
    @Inject(method = "deserialize(Lcom/google/gson/JsonElement;Ljava/lang/reflect/Type;"
            + "Lcom/google/gson/JsonDeserializationContext;)"
            + "Lnet/minecraft/client/renderer/block/model/ItemTransform;",
            at = @At("RETURN"), cancellable = true, remap = false)
    private void itensdinamicos$semLimite(JsonElement json, Type tipo, JsonDeserializationContext contexto,
                                          CallbackInfoReturnable<ItemTransform> cir) {
        JsonObject o = json.getAsJsonObject();
        // O jogo guarda a translacao em blocos (1/16).
        cir.setReturnValue(new ItemTransform(
                itensdinamicos$vetor(o, "rotation", 0),
                itensdinamicos$vetor(o, "translation", 0).mul(0.0625F),
                itensdinamicos$vetor(o, "scale", 1)));
    }

    private static Vector3f itensdinamicos$vetor(JsonObject o, String chave, float padrao) {
        if (!o.has(chave)) return new Vector3f(padrao, padrao, padrao);
        JsonArray a = o.getAsJsonArray(chave);
        return new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
    }
}
