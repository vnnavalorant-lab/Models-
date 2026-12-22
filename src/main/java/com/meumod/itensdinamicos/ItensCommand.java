package com.meumod.itensdinamicos;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.RegisterCommandsEvent;

import java.util.Map;

final class ItensCommand {
    static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("itens")
                .then(Commands.literal("listar").executes(ctx -> listar(ctx.getSource())))
                .then(Commands.literal("pegar")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("nome", StringArgumentType.word())
                                .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                        Conversor.listar(ItensDinamicos.pasta()).keySet(), b))
                                .executes(ctx -> pegar(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "nome"))))));
    }

    private static int listar(CommandSourceStack source) {
        var nomes = Conversor.listar(ItensDinamicos.pasta()).keySet();
        String texto = nomes.isEmpty()
                ? "Nenhum item. Coloque .png ou .bbmodel na pasta itens_dinamicos."
                : "Itens (" + nomes.size() + "): " + String.join(", ", nomes);
        source.sendSuccess(() -> Component.literal(texto), false);
        return nomes.size();
    }

    private static int pegar(CommandSourceStack source, String nome) throws CommandSyntaxException {
        if (!Conversor.listar(ItensDinamicos.pasta()).containsKey(nome)) {
            source.sendFailure(Component.literal("Item nao encontrado: " + nome));
            return 0;
        }
        ServerPlayer player = source.getPlayerOrException();
        ItemStack stack = new ItemStack(ItensDinamicos.ITEM.get());
        stack.set(DataComponents.ITEM_MODEL, Identifier.fromNamespaceAndPath(ItensDinamicos.ID, nome));
        stack.set(DataComponents.ITEM_NAME, Component.literal(nome.replace('_', ' ')));
        if (!player.getInventory().add(stack)) player.drop(stack, false);
        return 1;
    }
}
