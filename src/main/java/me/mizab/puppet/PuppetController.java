package me.mizab.puppet;

import me.mizab.session.Session;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

public final class PuppetController {
    private PuppetController() {
    }

    public static void drive(ServerLevel level, LivingEntity entity, Session session) {
        PuppetMotion.move(level, entity, session);
    }

    public static void attack(ServerLevel level, LivingEntity controlledEntity, ServerPlayer controller, Session session) {
        PuppetActions.attack(level, controlledEntity, controller, session);
    }

    public static void use(ServerLevel level, LivingEntity controlledEntity, ServerPlayer controller, Session session) {
        PuppetActions.use(level, controlledEntity, controller, session);
    }
}
