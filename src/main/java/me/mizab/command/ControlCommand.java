package me.mizab.command;

import com.mojang.brigadier.CommandDispatcher;
import me.mizab.session.SessionManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

public final class ControlCommand {
    private ControlCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
                Commands.literal("control")
                        .then(Commands.literal("stop").executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            if (!SessionManager.isControlling(player.getUUID())) {
                                context.getSource().sendFailure(Component.literal("You are not controlling anyone."));
                                return 0;
                            }
                            SessionManager.end(context.getSource().getServer(), player.getUUID(), player, "Control ended.");
                            return 1;
                        }))
                        .then(
                                Commands.argument("target", EntityArgument.entity())
                                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                                        .executes(context -> {
                                            ServerPlayer player = context.getSource().getPlayerOrException();
                                            Entity targetEntity = EntityArgument.getEntity(context, "target");
                                            String errorMessage = SessionManager.start(context.getSource().getServer(), player, targetEntity);
                                            if (errorMessage != null) {
                                                context.getSource().sendFailure(Component.literal(errorMessage));
                                                return 0;
                                            }
                                            return 1;
                                        })
                        )
        );
    }
}
