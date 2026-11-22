package me.mizab;

import java.util.Optional;
import java.util.Set;
import net.minecraft.core.Holder;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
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

    static double attr(LivingEntity e, Holder<Attribute> a, double def) {
        return e.getAttributes().hasAttribute(a) ? e.getAttributeValue(a) : def;
    }

    static void drive(ServerLevel level, LivingEntity e, Session s) {
        EntityType<?> ty = e.getType();
        if (e instanceof Mob m) {
            m.setTarget(null);
        }

        boolean fly = FLYERS.contains(ty) || e.isNoGravity();
        boolean swim = AQUATIC.contains(ty) && e.isInWater();
        boolean inWater = e.isInWater();
        boolean inLava = e.isInLava();

        e.setYRot(s.yaw);
        e.setXRot(s.pitch);
        e.setYHeadRot(s.yaw);
        e.setYBodyRot(s.yaw);

        double yawRad = Math.toRadians(s.yaw);
        double pitchRad = Math.toRadians(s.pitch);
        double sin = Math.sin(yawRad);
        double cos = Math.cos(yawRad);

        double speed;
        if (fly) {
            speed = Math.max(0.12, Math.min(0.35, attr(e, Attributes.FLYING_SPEED, 0.3) * 0.5));
        } else if (swim) {
            speed = Math.max(0.08, Math.min(0.25, attr(e, Attributes.MOVEMENT_SPEED, 0.2)));
        } else {
            speed = Math.max(0.1, Math.min(0.4, attr(e, Attributes.MOVEMENT_SPEED, 0.2)));
        }

        if (s.sprint()) {
            speed *= 1.3;
        }

        if (s.sneak() && !fly && !swim) {
            speed *= 0.4;
        }

        double f = s.fwd;
        double st = s.strafe;
        double my = 0.0;
        double mx;
        double mz;
        if (!fly && !swim) {
            mx = -sin * f + cos * st;
            mz = cos * f + sin * st;
        } else {
            double cp = Math.cos(pitchRad);
            mx = -sin * cp * f + cos * st;
            my = -Math.sin(pitchRad) * f;
            mz = cos * cp * f + sin * st;
        }

        double len = Math.sqrt(mx * mx + my * my + mz * mz);
        if (len > 1.0) {
            mx /= len;
            my /= len;
            mz /= len;
        }

        mx *= speed;
        my *= speed;
        mz *= speed;

        Vec3 dm = e.getDeltaMovement();
        Vec3 out;
        if (!fly && !swim) {
            double k = e.onGround() ? 0.6 : 0.2;
            double nx = dm.x + (mx - dm.x) * k;
            double nz = dm.z + (mz - dm.z) * k;
            if (s.dash > 0) {
                s.dash--;
                nx = dm.x * 0.97;
                nz = dm.z * 0.97;
            }

            double ny = dm.y;
            if (!inWater && !inLava) {
                if (e.onGround() && (s.dash <= 0 || !(dm.y > 0.0))) {
                    ny = s.jump() ? attr(e, Attributes.JUMP_STRENGTH, 0.42) : -0.0784;
                } else {
                    ny = (ny - 0.08) * 0.98;
                    if (ty == EntityTypes.CHICKEN && s.jump() && ny < -0.05) {
                        ny = -0.05;
                    }
                }
            } else {
                ny = ny * 0.8 + (s.jump() ? 0.06 : -0.015);
            }

            if ((ty == EntityTypes.SPIDER || ty == EntityTypes.CAVE_SPIDER) && e.horizontalCollision && (f != 0.0 || st != 0.0)) {
                ny = 0.2;
            }

            out = new Vec3(nx, ny, nz);
        } else {
            if (s.jump()) {
                my += 0.2;
            }

            if (s.sneak()) {
                my -= 0.2;
            }

            out = new Vec3(dm.x * 0.5 + mx * 0.5, dm.y * 0.5 + my * 0.5, dm.z * 0.5 + mz * 0.5);
            if (fly) {
                e.resetFallDistance();
            }
        }

        e.setDeltaMovement(out);
        e.move(MoverType.SELF, out);
    }

    static LivingEntity pick(ServerLevel level, LivingEntity t, ServerPlayer controller, double range) {
        Vec3 eye = t.getEyePosition();
        Vec3 look = t.getLookAngle();
        Vec3 end = eye.add(look.scale(range));
        AABB box = t.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
        LivingEntity best = null;
        double bd = range * range;

        for (Entity x : level.getEntities(
                t, box, o -> o instanceof LivingEntity && o.isAlive() && !o.isSpectator() && o != controller && !(o instanceof Mannequin)
        )) {
            Optional<Vec3> hit = x.getBoundingBox().inflate(x.getPickRadius()).clip(eye, end);
            if (hit.isPresent()) {
                double d = eye.distanceToSqr(hit.get());
                if (d < bd) {
                    bd = d;
                    best = (LivingEntity) x;
                }
            }
        }

        return best;
    }

    static void attack(ServerLevel level, LivingEntity t, ServerPlayer controller) {
        if (t instanceof ServerPlayer v) {
            LivingEntity victim = pick(level, t, controller, 3.0);
            v.swing(InteractionHand.MAIN_HAND);
            if (victim != null) {
                v.attack(victim);
            }
        } else if (t instanceof Mob m && m.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)) {
            m.swing(InteractionHand.MAIN_HAND);
            LivingEntity victim = pick(level, t, controller, 3.5);
            if (victim != null) {
                m.doHurtTarget(level, victim);
            }
        }
    }

    static void use(ServerLevel level, LivingEntity t, ServerPlayer controller, Session s) {
        EntityType<?> ty = t.getType();
        Vec3 eye = t.getEyePosition();
        Vec3 look = t.getLookAngle();
        if (t instanceof ServerPlayer v) {
            v.gameMode.useItem(v, v.level(), v.getMainHandItem(), InteractionHand.MAIN_HAND);
        } else if (t instanceof Creeper c) {
            c.ignite();
        } else if (SKELETONS.contains(ty)) {
            Arrow a = new Arrow(level, t, new ItemStack(Items.ARROW), null);
            a.shootFromRotation(t, t.getXRot(), t.getYRot(), 0.0F, 3.0F, 1.0F);
            level.addFreshEntity(a);
            level.playSound(null, t.getX(), t.getY(), t.getZ(), SoundEvents.SKELETON_SHOOT, SoundSource.HOSTILE, 1.0F, 1.0F);
        } else if (ty == EntityTypes.BLAZE) {
            SmallFireball b = new SmallFireball(level, t, look);
            b.setPos(eye.x + look.x, eye.y - 0.3 + look.y, eye.z + look.z);
            level.addFreshEntity(b);
        } else if (ty == EntityTypes.GHAST) {
            LargeFireball b = new LargeFireball(level, t, look, 1);
            b.setPos(eye.x + look.x * 2.0, eye.y + look.y * 2.0, eye.z + look.z * 2.0);
            level.addFreshEntity(b);
        } else if (ty == EntityTypes.ENDERMAN) {
            Vec3 end = eye.add(look.scale(32.0));
            BlockHitResult h = level.clip(new ClipContext(eye, end, Block.COLLIDER, Fluid.NONE, t));
            Vec3 p = h.getLocation().subtract(look.scale(0.6));
            t.randomTeleport(p.x, p.y, p.z, true);
        } else if (ty == EntityTypes.CHICKEN) {
            t.spawnAtLocation(level, new ItemStack(Items.EGG));
        } else {
            double hl = Math.sqrt(look.x * look.x + look.z * look.z);
            if (hl < 1.0E-4) {
                hl = 1.0;
            }

            Vec3 dm = t.getDeltaMovement();
            t.setDeltaMovement(dm.x + look.x / hl * 0.8, 0.35, dm.z + look.z / hl * 0.8);
            s.dash = 8;
        }
    }
}