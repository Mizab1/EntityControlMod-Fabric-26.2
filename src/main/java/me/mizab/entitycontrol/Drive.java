package me.mizab.entitycontrol;

import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attribute;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class Drive {
    static final Set<EntityType<?>> FLYERS = Set.of(
            EntityTypes.BAT,
            EntityTypes.BEE,
            EntityTypes.PARROT,
            EntityTypes.ALLAY,
            EntityTypes.VEX,
            EntityTypes.GHAST,
            EntityTypes.PHANTOM,
            EntityTypes.BLAZE,
            EntityTypes.WITHER
    );
    static final Set<EntityType<?>> AQUATIC = Set.of(
            EntityTypes.COD,
            EntityTypes.SALMON,
            EntityTypes.TROPICAL_FISH,
            EntityTypes.PUFFERFISH,
            EntityTypes.SQUID,
            EntityTypes.GLOW_SQUID,
            EntityTypes.DOLPHIN,
            EntityTypes.GUARDIAN,
            EntityTypes.ELDER_GUARDIAN,
            EntityTypes.AXOLOTL
    );
    static final Set<EntityType<?>> SKELETONS = Set.of(EntityTypes.SKELETON, EntityTypes.STRAY, EntityTypes.BOGGED);

    private Drive() {
    }

    static double attr(LivingEntity entity, Holder<Attribute> attribute, double defaultValue) {
        return entity.getAttributes().hasAttribute(attribute) ? entity.getAttributeValue(attribute) : defaultValue;
    }

    static void drive(ServerLevel level, LivingEntity entity, Session session) {
        EntityType<?> entityType = entity.getType();
        if (entity instanceof Mob mob) {
            mob.setTarget(null);
        }

        boolean fly = FLYERS.contains(entityType) || entity.isNoGravity();
        boolean swim = AQUATIC.contains(entityType) && entity.isInWater();
        boolean inWater = entity.isInWater();
        boolean inLava = entity.isInLava();

        entity.setYRot(session.yaw);
        entity.setXRot(session.pitch);
        entity.setYHeadRot(session.yaw);
        entity.setYBodyRot(session.yaw);

        double yawRad = Math.toRadians(session.yaw);
        double pitchRad = Math.toRadians(session.pitch);
        double sin = Math.sin(yawRad);
        double cos = Math.cos(yawRad);

        double speed;
        if (fly) {
            speed = Math.max(0.12, Math.min(0.35, attr(entity, Attributes.FLYING_SPEED, 0.3) * 0.5));
        } else if (swim) {
            speed = Math.max(0.08, Math.min(0.25, attr(entity, Attributes.MOVEMENT_SPEED, 0.2)));
        } else {
            speed = Math.max(0.2, Math.min(0.4, attr(entity, Attributes.MOVEMENT_SPEED, 0.2)));
        }

        if (session.sprint()) {
            speed *= 1.7;
        }

        if (session.sneak() && !fly && !swim) {
            speed *= 0.4;
        }

        double forwardMovement = session.fwd;
        double strafeMovement = session.strafe;
        double motionY = 0.0;
        double motionX;
        double motionZ;
        if (!fly && !swim) {
            motionX = -sin * forwardMovement + cos * strafeMovement;
            motionZ = cos * forwardMovement + sin * strafeMovement;
        } else {
            double cosPitch = Math.cos(pitchRad);
            motionX = -sin * cosPitch * forwardMovement + cos * strafeMovement;
            motionY = -Math.sin(pitchRad) * forwardMovement;
            motionZ = cos * cosPitch * forwardMovement + sin * strafeMovement;
        }

        double length = Math.sqrt(motionX * motionX + motionY * motionY + motionZ * motionZ);
        if (length > 1.0) {
            motionX /= length;
            motionY /= length;
            motionZ /= length;
        }

        motionX *= speed;
        motionY *= speed;
        motionZ *= speed;

        Vec3 deltaMovement = entity.getDeltaMovement();
        Vec3 out;
        if (!fly && !swim) {
            double frictionFactor = entity.onGround() ? 0.6 : 0.2;
            double nextX = deltaMovement.x + (motionX - deltaMovement.x) * frictionFactor;
            double nextZ = deltaMovement.z + (motionZ - deltaMovement.z) * frictionFactor;
            if (session.dash > 0) {
                session.dash--;
                nextX = deltaMovement.x * 0.97;
                nextZ = deltaMovement.z * 0.97;
            }

            double nextY = deltaMovement.y;
            if (!inWater && !inLava) {
                if (entity.onGround() && (session.dash <= 0 || !(deltaMovement.y > 0.0))) {
                    nextY = session.jump() ? attr(entity, Attributes.JUMP_STRENGTH, 0.42) : -0.0784;
                } else {
                    nextY = (nextY - 0.08) * 0.98;
                    if (entityType == EntityTypes.CHICKEN && session.jump() && nextY < -0.05) {
                        nextY = -0.05;
                    }
                }
            } else {
                nextY = nextY * 0.8 + (session.jump() ? 0.06 : -0.015);
            }

            if ((entityType == EntityTypes.SPIDER || entityType == EntityTypes.CAVE_SPIDER) && entity.horizontalCollision && (forwardMovement != 0.0 || strafeMovement != 0.0)) {
                nextY = 0.2;
            }

            out = new Vec3(nextX, nextY, nextZ);
        } else {
            if (session.jump()) {
                motionY += 0.2;
            }

            if (session.sneak()) {
                motionY -= 0.2;
            }

            out = new Vec3(deltaMovement.x * 0.5 + motionX * 0.5, deltaMovement.y * 0.5 + motionY * 0.5, deltaMovement.z * 0.5 + motionZ * 0.5);
            if (fly) {
                entity.resetFallDistance();
            }
        }

        entity.setDeltaMovement(out);
        entity.move(MoverType.SELF, out);
    }

    static LivingEntity pick(ServerLevel level, LivingEntity sourceEntity, ServerPlayer controller, double range) {
        Vec3 eye = sourceEntity.getEyePosition();
        Vec3 look = sourceEntity.getLookAngle();
        Vec3 end = eye.add(look.scale(range));
        AABB box = sourceEntity.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        LivingEntity best = null;
        double closestDistanceSq = range * range;

        for (Entity candidate : level.getEntities(
                sourceEntity, box, entity -> entity instanceof LivingEntity && entity.isAlive() && !entity.isSpectator() && entity != controller && !(entity instanceof Mannequin)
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

    static void syncPlayerInventory(ServerPlayer player, ServerPlayer controller, Session session) {
        EntityControl.copyInventory(player.getInventory(), controller.getInventory());
        controller.inventoryMenu.broadcastChanges();
        session.lastVictimChangeCount = player.getInventory().getTimesChanged();
        session.lastControllerChangeCount = controller.getInventory().getTimesChanged();
    }

    static void abortBreaking(ServerLevel level, ServerPlayer player, Session session) {
        if (session.breakingPos != null) {
            player.gameMode.handleBlockBreakAction(
                    session.breakingPos,
                    ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK,
                    Direction.UP,
                    level.getMaxY(),
                    0
            );
            session.breakingPos = null;
            session.breakingProgress = 0.0F;
        }
    }

    static void tickPlayerAttack(ServerLevel level, ServerPlayer player, ServerPlayer controller, Session session) {
        if (session.breakCd > 0) {
            session.breakCd--;
        }

        if (!session.attack() || player.isUsingItem()) {
            abortBreaking(level, player, session);
            if (!session.attack()) {
                session.breakCd = 0;
            }
            return;
        }

        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Vec3 blockEnd = eye.add(look.scale(player.blockInteractionRange()));
        BlockHitResult blockHit = level.clip(new ClipContext(eye, blockEnd, Block.OUTLINE, Fluid.NONE, player));
        double entityReach = player.entityInteractionRange();
        if (blockHit.getType() == HitResult.Type.BLOCK) {
            entityReach = Math.min(entityReach, eye.distanceTo(blockHit.getLocation()));
        }

        LivingEntity victim = pick(level, player, controller, entityReach);
        if (victim != null) {
            abortBreaking(level, player, session);
            if (session.attackCd <= 0) {
                player.swing(InteractionHand.MAIN_HAND);
                player.attack(victim);
                syncPlayerInventory(player, controller, session);
                session.attackCd = 8;
            }
            return;
        }

        if (blockHit.getType() != HitResult.Type.BLOCK) {
            abortBreaking(level, player, session);
            if (session.attackCd <= 0) {
                player.swing(InteractionHand.MAIN_HAND);
                session.attackCd = 8;
            }
            return;
        }

        BlockPos targetPos = blockHit.getBlockPos();
        BlockState state = level.getBlockState(targetPos);
        if (state.isAir()) {
            abortBreaking(level, player, session);
            return;
        }

        if (!targetPos.equals(session.breakingPos)) {
            abortBreaking(level, player, session);
            if (session.breakCd > 0) {
                return;
            }
            player.gameMode.handleBlockBreakAction(
                    targetPos,
                    ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,
                    blockHit.getDirection(),
                    level.getMaxY(),
                    0
            );
            player.swing(InteractionHand.MAIN_HAND);
            session.attackCd = 5;
            if (level.getBlockState(targetPos).isAir()) {
                session.breakCd = 5;
                syncPlayerInventory(player, controller, session);
            } else {
                session.breakingPos = targetPos;
                session.breakingProgress = state.getDestroyProgress(player, level, targetPos);
            }
            return;
        }

        if (session.attackCd <= 0) {
            player.swing(InteractionHand.MAIN_HAND);
            session.attackCd = 5;
        }

        session.breakingProgress += state.getDestroyProgress(player, level, targetPos);
        if (session.breakingProgress >= 1.0F) {
            player.gameMode.handleBlockBreakAction(
                    targetPos,
                    ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK,
                    blockHit.getDirection(),
                    level.getMaxY(),
                    0
            );
            session.breakingPos = null;
            session.breakingProgress = 0.0F;
            session.breakCd = 5;
            syncPlayerInventory(player, controller, session);
        }
    }

    static void attack(ServerLevel level, LivingEntity controlledEntity, ServerPlayer controller, Session session) {
        if (controlledEntity instanceof ServerPlayer player) {
            LivingEntity victim = pick(level, controlledEntity, controller, 3.0);
            player.swing(InteractionHand.MAIN_HAND);
            if (victim != null) {
                player.attack(victim);
            }
            syncPlayerInventory(player, controller, session);
        } else if (controlledEntity instanceof Mob mob && mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
            mob.swing(InteractionHand.MAIN_HAND);
            LivingEntity victim = pick(level, controlledEntity, controller, 3.5);
            if (victim != null) {
                mob.doHurtTarget(level, victim);
            }
        }
    }

    static void use(ServerLevel level, LivingEntity controlledEntity, ServerPlayer controller, Session session) {
        EntityType<?> entityType = controlledEntity.getType();
        Vec3 eye = controlledEntity.getEyePosition();
        Vec3 look = controlledEntity.getLookAngle();
        if (controlledEntity instanceof ServerPlayer player) {
            if (controller.containerMenu != controller.inventoryMenu) {
                return;
            }
            if (!player.isUsingItem()) {
                Vec3 end = eye.add(look.scale(player.blockInteractionRange()));
                BlockHitResult blockHit = level.clip(new ClipContext(eye, end, Block.OUTLINE, Fluid.NONE, player));
                boolean used = false;
                if (blockHit.getType() == HitResult.Type.BLOCK) {
                    boolean wasShift = player.isShiftKeyDown();
                    ServerPlayer prevRedirect = EntityControl.menuRedirectController;
                    player.setShiftKeyDown(session.sneak());
                    EntityControl.menuRedirectController = controller;
                    try {
                        for (InteractionHand hand : InteractionHand.values()) {
                            ItemStack stack = player.getItemInHand(hand);
                            InteractionResult result = player.gameMode.useItemOn(player, level, stack, hand, blockHit);
                            if (result.consumesAction()) {
                                player.swing(hand);
                                used = true;
                                break;
                            }
                        }
                    } finally {
                        EntityControl.menuRedirectController = prevRedirect;
                        player.setShiftKeyDown(wasShift);
                    }
                }
                if (!used) {
                    for (InteractionHand hand : InteractionHand.values()) {
                        ItemStack stack = player.getItemInHand(hand);
                        if (!stack.isEmpty()) {
                            InteractionResult result = player.gameMode.useItem(player, level, stack, hand);
                            if (result.consumesAction()) {
                                player.swing(hand);
                                break;
                            }
                        }
                    }
                }
            }
            syncPlayerInventory(player, controller, session);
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
