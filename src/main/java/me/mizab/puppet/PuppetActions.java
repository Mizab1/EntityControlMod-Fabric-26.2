package me.mizab.puppet;

import java.util.Optional;
import java.util.Set;
import me.mizab.inventory.InventorySync;
import me.mizab.session.Session;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.ClipContext.Block;
import net.minecraft.world.level.ClipContext.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class PuppetActions {
    private static final Set<EntityType<?>> SKELETONS = Set.of(EntityTypes.SKELETON, EntityTypes.STRAY, EntityTypes.BOGGED);

    private PuppetActions() {
    }

    public static LivingEntity pick(ServerLevel level, LivingEntity sourceEntity, ServerPlayer controller, double range) {
        Vec3 eye = sourceEntity.getEyePosition();
        Vec3 look = sourceEntity.getLookAngle();
        Vec3 end = eye.add(look.scale(range));
        AABB box = sourceEntity.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        LivingEntity best = null;
        double closestDistanceSq = range * range;

        for (Entity candidate : level.getEntities(
                sourceEntity,
                box,
                entity -> entity instanceof LivingEntity && entity.isAlive() && !entity.isSpectator() && entity != controller && !(entity instanceof Mannequin)
        )) {
            Optional<Vec3> hit = candidate.getBoundingBox().inflate(candidate.getPickRadius()).clip(eye, end);
            if (hit.isPresent()) {
                double distanceSq = eye.distanceToSqr(hit.get());
                if (distanceSq < closestDistanceSq) {
                    closestDistanceSq = distanceSq;
                    best = (LivingEntity) candidate;
                }
            }
        }

        return best;
    }

    public static void attack(ServerLevel level, LivingEntity controlledEntity, ServerPlayer controller, Session session) {
        if (controlledEntity instanceof ServerPlayer player) {
            LivingEntity victim = pick(level, controlledEntity, controller, 3.0);
            player.swing(InteractionHand.MAIN_HAND);
            if (victim != null) {
                player.attack(victim);
            }
            InventorySync.copyInventory(player.getInventory(), controller.getInventory());
            controller.inventoryMenu.broadcastChanges();
            session.lastVictimChangeCount = player.getInventory().getTimesChanged();
            session.lastControllerChangeCount = controller.getInventory().getTimesChanged();
        } else if (controlledEntity instanceof Mob mob && mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
            mob.swing(InteractionHand.MAIN_HAND);
            LivingEntity victim = pick(level, controlledEntity, controller, 3.5);
            if (victim != null) {
                mob.doHurtTarget(level, victim);
            }
        }
    }

    public static void use(ServerLevel level, LivingEntity controlledEntity, ServerPlayer controller, Session session) {
        EntityType<?> entityType = controlledEntity.getType();
        Vec3 eye = controlledEntity.getEyePosition();
        Vec3 look = controlledEntity.getLookAngle();
        if (controlledEntity instanceof ServerPlayer player) {
            player.gameMode.useItem(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
            InventorySync.copyInventory(player.getInventory(), controller.getInventory());
            controller.inventoryMenu.broadcastChanges();
            session.lastVictimChangeCount = player.getInventory().getTimesChanged();
            session.lastControllerChangeCount = controller.getInventory().getTimesChanged();
        } else if (controlledEntity instanceof Creeper creeper) {
            creeper.ignite();
        } else if (SKELETONS.contains(entityType)) {
            Arrow arrow = new Arrow(level, controlledEntity, new ItemStack(Items.ARROW), null);
            arrow.shootFromRotation(controlledEntity, controlledEntity.getXRot(), controlledEntity.getYRot(), 0.0F, 3.0F, 1.0F);
            level.addFreshEntity(arrow);
            level.playSound(null, controlledEntity.getX(), controlledEntity.getY(), controlledEntity.getZ(), SoundEvents.SKELETON_SHOOT, SoundSource.HOSTILE, 1.0F, 1.0F);
        } else if (entityType == EntityTypes.BLAZE) {
            SmallFireball smallFireball = new SmallFireball(level, controlledEntity, look);
            smallFireball.setPos(eye.x + look.x, eye.y - 0.3 + look.y, eye.z + look.z);
            level.addFreshEntity(smallFireball);
        } else if (entityType == EntityTypes.GHAST) {
            LargeFireball largeFireball = new LargeFireball(level, controlledEntity, look, 1);
            largeFireball.setPos(eye.x + look.x * 2.0, eye.y + look.y * 2.0, eye.z + look.z * 2.0);
            level.addFreshEntity(largeFireball);
        } else if (entityType == EntityTypes.ENDERMAN) {
            Vec3 end = eye.add(look.scale(32.0));
            BlockHitResult hitResult = level.clip(new ClipContext(eye, end, Block.COLLIDER, Fluid.NONE, controlledEntity));
            Vec3 teleportPos = hitResult.getLocation().subtract(look.scale(0.6));
            controlledEntity.randomTeleport(teleportPos.x, teleportPos.y, teleportPos.z, true);
        } else if (entityType == EntityTypes.CHICKEN) {
            controlledEntity.spawnAtLocation(level, new ItemStack(Items.EGG));
        } else {
            double horizontalLength = Math.sqrt(look.x * look.x + look.z * look.z);
            if (horizontalLength < 1.0E-4) {
                horizontalLength = 1.0;
            }

            Vec3 deltaMovement = controlledEntity.getDeltaMovement();
            controlledEntity.setDeltaMovement(deltaMovement.x + look.x / horizontalLength * 0.8, 0.35, deltaMovement.z + look.z / horizontalLength * 0.8);
            session.dash = 8;
        }
    }
}
