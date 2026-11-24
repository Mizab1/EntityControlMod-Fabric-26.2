package me.mizab.puppet;

import java.util.Set;
import me.mizab.session.Session;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

public final class PuppetMotion {
    private static final Set<EntityType<?>> FLYERS = Set.of(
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
    private static final Set<EntityType<?>> AQUATIC = Set.of(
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

    private PuppetMotion() {
    }

    public static double attr(LivingEntity entity, Holder<Attribute> attribute, double defaultValue) {
        return entity.getAttributes().hasAttribute(attribute) ? entity.getAttributeValue(attribute) : defaultValue;
    }

    public static void move(ServerLevel level, LivingEntity entity, Session session) {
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
}
