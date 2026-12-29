package dev.tork.dominion;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** Original two-seat vehicles. Driver input is validated and simulated on the logical server. */
public final class Machine extends Entity implements Control.Pilotable {
    private static final EntityDataAccessor<Integer> FLAGS =
            SynchedEntityData.defineId(Machine.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> TURRET =
            SynchedEntityData.defineId(Machine.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> PITCH =
            SynchedEntityData.defineId(Machine.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> STATUS =
            SynchedEntityData.defineId(Machine.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FIRE =
            SynchedEntityData.defineId(Machine.class, EntityDataSerializers.INT);
    Vehicle unit;
    Colony city;
    Entity target;
    private double velocity, vertical;
    private float rotor, bladeSpeed, wheel, travel;
    private int shotSeen, recoilAt = -10;

    public float rotation(float partial) {
        return rotor + bladeSpeed * partial;
    }

    public float wheel(float partial) {
        return wheel + travel * partial;
    }

    public float recoil(float partial) {
        return Math.max(0, 1 - (tickCount - recoilAt + partial) / 6f);
    }

    private int controls, lastInput = -100, lastShot = -100, damageUntil, spent;

    public Machine(EntityType<? extends Machine> type, Level level) {
        super(type, level);
        blocksBuilding = true;
    }

    void bind(Colony c, Vehicle hull) {
        city = c;
        unit = hull;
        hull.entity = getUUID();
        setYRot(hull.yaw);
        setCustomName(Component.literal(hull.model.title));
        sync(false);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(FLAGS, 0);
        b.define(TURRET, 0f);
        b.define(PITCH, 0f);
        b.define(STATUS, 0);
        b.define(FIRE, 0);
    }

    // Minecraft 26.4 rejects all riders on a non-serializable type. The ledger owns parked
    // machines. When a player logs out in a seat, vanilla writes just this reference with them.
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(ValueInput data) {
        if (!(level() instanceof ServerLevel w) || w != w.getServer().overworld()) return;
        String link = data.getStringOr("Colony", "");
        if (link.isEmpty()) return;
        Colony c;
        try {
            c = DominionData.get(w.getServer()).cities.get(java.util.UUID.fromString(link));
        } catch (IllegalArgumentException ex) {
            return;
        }
        if (c == null) return;
        var vehicle = c.vehicle(data.getIntOr("HullId", -1));
        if (vehicle == null
                || vehicle.enemy
                || vehicle.deployed
                || vehicle.remaining != 0
                || vehicle.hp <= 0
                || airborne() != (vehicle.model == Vehicle.Model.HELI)
                || vehicle.pos.distance(new Point(blockPosition())) > 5) return;
        if (vehicle.entity != null
                && w.getEntity(vehicle.entity) instanceof Machine m
                && !m.isRemoved()) return;
        bind(c, vehicle);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput data) {
        if (city != null && unit != null) {
            data.putString("Colony", city.id.toString());
            data.putInt("HullId", unit.id);
        }
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith(Entity other) {
        return !isPassengerOfSameVehicle(other);
    }

    @Override
    public boolean causeFallDamage(double fallDistance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    protected boolean canAddPassenger(Entity rider) {
        return getPassengers().size() < 2;
    }

    @Override
    protected void positionRider(Entity passenger, Entity.MoveFunction setPos) {
        int seat = getPassengers().indexOf(passenger);
        float offset = seat == 1 ? .46f : -.46f;
        double angle = Math.toRadians(getYRot());
        double fore = airborne() ? .26 : -.58;
        setPos.accept(
                passenger,
                getX() + offset * Math.cos(angle) - fore * Math.sin(angle),
                getY() + (airborne() ? .61 : 1.04),
                getZ() + offset * Math.sin(angle) + fore * Math.cos(angle));
        passenger.resetFallDistance();
    }

    public boolean airborne() {
        return getType() == Dominion.HELICOPTER;
    }

    public boolean enemy() {
        return (entityData.get(FLAGS) & 1) != 0;
    }

    public boolean running() {
        return (entityData.get(FLAGS) & 2) != 0;
    }

    public float turret() {
        return entityData.get(TURRET);
    }

    public float elevation() {
        return entityData.get(PITCH);
    }

    public int hull() {
        return entityData.get(STATUS) & 255;
    }

    public int fuel() {
        return (entityData.get(STATUS) >>> 8) & 255;
    }

    public int rounds() {
        return (entityData.get(STATUS) >>> 16) & 255;
    }

    public int fired() {
        return entityData.get(FIRE);
    }

    private void sync(boolean moving) {
        entityData.set(FLAGS, (unit.enemy ? 1 : 0) + (moving ? 2 : 0));
        entityData.set(TURRET, unit.turret);
        entityData.set(STATUS, (int) Math.ceil(unit.hp) | (unit.fuel << 8) | (unit.ammo << 16));
    }

    @Override
    public InteractionResult interact(Player p, InteractionHand hand, Vec3 at) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (p instanceof ServerPlayer sp) {
            if (city == null
                    || unit == null
                    || unit.enemy
                    || city.office(sp.getUUID()) == null
                    || !city.office(sp.getUUID()).army()) {
                sp.sendOverlayMessage(Component.literal("Нет допуска к машине"));
                return InteractionResult.FAIL;
            }
            if (!canAddPassenger(p)) {
                sp.sendOverlayMessage(Component.literal("Все места заняты"));
                return InteractionResult.FAIL;
            }
            if (sp.startRiding(this, true, false))
                sp.sendOverlayMessage(
                        Component.literal(
                                airborne()
                                        ? "WASD · Пробел вверх · X вниз · V огонь"
                                        : "WASD · мышь прицел · V огонь · Shift выход"));
        }
        return InteractionResult.SUCCESS;
    }

    private ServerPlayer pilot() {
        for (var p : getPassengers())
            if (p instanceof ServerPlayer sp
                    && city.office(sp.getUUID()) != null
                    && city.office(sp.getUUID()).army()) return sp;
        return null;
    }

    @Override
    public void order(ServerPlayer p, int bits) {
        if (city == null
                || unit == null
                || unit.enemy
                || p != pilot()
                || p.getVehicle() != this
                || lastInput == tickCount) return;
        controls = bits & 127;
        lastInput = tickCount;
    }

    @Override
    public boolean hurtServer(ServerLevel w, DamageSource source, float dmg) {
        if (unit == null
                || city == null
                || city.traditional
                || !w.getGameRules().get(WorldConflict.Options.MODERN)
                || !city.awake
                || damageUntil > tickCount
                || isInvulnerableToBase(source)) return false;
        Entity attacker = source.getEntity();
        if (attacker != null && hasPassenger(attacker)) return false;
        if (attacker instanceof Player player
                && !unit.enemy
                && city.members.containsKey(player.getUUID())) return false;
        unit.hp = Math.max(0, unit.hp - Math.min(60f, dmg) * (airborne() ? 1 : .77f));
        damageUntil = tickCount + 5;
        w.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 1, getZ(), 8, 1, .6, 1, .05);
        if (unit.hp == 0) {
            ejectPassengers();
            w.sendParticles(
                    ParticleTypes.EXPLOSION, getX(), getY() + 1, getZ(), 4, .65, .3, .65, .12);
            playSound(SoundEvents.GENERIC_EXPLODE, 1, .8f);
            city.fleet.remove(unit);
            if (!unit.enemy) city.machineLosses++;
            city.tell(
                    (unit.enemy ? "Разбита машина врага · " : "Потеря техники · ")
                            + unit.model.title);
            discard();
        }
        return true;
    }

    static float turn(float old, float next, float speed) {
        return old + Math.clamp((float) Math.IEEEremainder(next - old, 360), -speed, speed);
    }

    private boolean down(int key) {
        return (controls & key) != 0 && tickCount - lastInput < 9;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel w)) {
            if (fired() != shotSeen) {
                shotSeen = fired();
                recoilAt = tickCount;
            }
            bladeSpeed += ((running() ? .64f : 0) - bladeSpeed) * .14f;
            rotor += bladeSpeed;
            double facing = Math.toRadians(getYRot());
            travel =
                    (float)
                            ((getDeltaMovement().z * Math.cos(facing)
                                            - getDeltaMovement().x * Math.sin(facing))
                                    * -3.55);
            wheel += travel;
            return;
        }
        if (unit == null
                || city == null
                || city.traditional
                || !w.getGameRules().get(WorldConflict.Options.MODERN)
                || !city.fleet.contains(unit)
                || !getUUID().equals(unit.entity)) {
            discard();
            return;
        }
        if (unit.deployed) {
            ejectPassengers();
            discard();
            return;
        }
        if (!city.awake) return;
        ServerPlayer driver = pilot();
        for (var rider : java.util.List.copyOf(getPassengers()))
            if (rider instanceof ServerPlayer p) {
                var office = city.office(p.getUUID());
                if (office == null || !office.army()) p.stopRiding();
            }
        boolean air = airborne();
        boolean auto =
                driver == null
                        && (unit.enemy
                                || unit.driver != 0
                                        && getPassengers().stream()
                                                .anyMatch(e -> e instanceof Citizen));
        double throttle = 0, lift = 0;
        Vec3 fireAt = null;
        if (unit.fuel > 0) {
            if (driver != null) {
                float steer = (down(8) ? 1 : 0) - (down(4) ? 1 : 0);
                setYRot(getYRot() + steer * (air ? 3.5f : 3f));
                throttle = (down(1) ? 1 : 0) - (down(2) ? .7 : 0);
                lift = (down(16) ? 1 : 0) - (down(32) ? 1 : 0);
                unit.turret = turn(unit.turret, driver.getYRot(), 8);
                entityData.set(PITCH, Math.clamp(driver.getXRot(), -20f, air ? 72f : 24f));
                if (down(64)
                        && unit.ammo > 0
                        && tickCount - lastShot >= (air ? 15 : 35)
                        && Math.abs(Math.IEEEremainder(unit.turret - driver.getYRot(), 360)) < 9)
                    fireAt = Combat.aim(w, this, driver);
            } else if (auto) {
                if (tickCount % 10 == 0) target = Combat.nearest(w, this, city, unit.enemy, 35);
                if (target != null
                        && (!Combat.opponent(target, city, unit.enemy)
                                || distanceToSqr(target) > 46 * 46)) target = null;
                if (!unit.enemy && city.order == Colony.Order.RETURN) target = null;
                Point goal = unit.enemy ? city.hall().origin : city.rally;
                boolean park = !unit.enemy && target == null;
                if (!unit.enemy && city.order == Colony.Order.FOLLOW) {
                    var leader = w.getServer().getPlayerList().getPlayer(city.commander);
                    if (leader != null
                            && leader.level() == w
                            && new Point(leader.blockPosition()).distance(city.hall().origin) < 180)
                        goal = new Point(leader.blockPosition());
                    park = false;
                }
                if (!unit.enemy && city.order == Colony.Order.DEFEND && target == null)
                    goal = unit.pos;
                if (!unit.enemy && city.order == Colony.Order.RETURN) {
                    var depot = city.best(unit.model.factory);
                    goal =
                            depot == null
                                    ? city.hall().door()
                                    : air
                                            ? depot.origin
                                            : depot.origin.local(
                                                    depot.turn, 0, 0, depot.kind.r + 3);
                }
                Vec3 dest =
                        target != null
                                ? target.getBoundingBox().getCenter()
                                : Vec3.atBottomCenterOf(goal.pos());
                double dx = dest.x - getX(), dz = dest.z - getZ(), distance = Math.hypot(dx, dz);
                float desired = (float) Math.toDegrees(Math.atan2(-dx, dz));
                boolean advance = distance > (target == null ? (park ? 2 : 7) : 13);
                if (advance || target != null) {
                    unit.turret = turn(unit.turret, desired, 6);
                    if (horizontalCollision && !air) desired += 70;
                    setYRot(turn(getYRot(), desired, 3.8f));
                    if (advance && Math.abs(Math.IEEEremainder(desired - getYRot(), 360)) < 45)
                        throttle = .63;
                }
                if (target != null) {
                    entityData.set(
                            PITCH,
                            (float) Math.toDegrees(Math.atan2(getEyeY() - dest.y, distance)));
                    if (Math.abs(Math.IEEEremainder(unit.turret - desired, 360)) < 9
                            && Combat.clear(w, this, getEyePosition(), dest)) fireAt = dest;
                } else if (unit.enemy && tickCount % 80 == 0) Siege.bombard(w, this, city);
                if (air) {
                    var s = Construction.surface(w, (int) getX(), (int) getZ());
                    double floor = s == null ? city.hall().origin.y() : s.y();
                    double desiredY = (park && !advance ? floor : Math.max(floor, dest.y) + 9);
                    lift = Math.clamp((desiredY - getY()) * .4, -.78, .93);
                }
            }
        }
        if (air && city.civic.storm) {
            throttle = 0;
            lift = -.38;
            fireAt = null;
        }
        velocity += (throttle * (air ? .48 : .31) - velocity) * (air ? .078 : .135);
        double angle = Math.toRadians(getYRot());
        boolean flying = air && (auto || driver != null) && unit.fuel > 0;
        if (flying) {
            if (getY() > city.hall().origin.y() + 74) lift = -.45;
            vertical += (lift * .34 - vertical) * .16;
        } else vertical = Math.max(air ? -.22 : -.8, vertical - .078);
        if (!air && horizontalCollision && onGround() && Math.abs(velocity) > .02) vertical = .44;
        if (isInWater() && vertical < .06) vertical = .06;
        Vec3 move = new Vec3(-Math.sin(angle) * velocity, vertical, Math.cos(angle) * velocity);
        if (!w.isLoaded(BlockPos.containing(position().add(move.scale(6))))) move = Vec3.ZERO;
        setDeltaMovement(move);
        move(MoverType.SELF, move);
        if (onGround() && vertical < 0) vertical = 0;
        if (air && verticalCollision && vertical > 0) vertical = 0;
        boolean running = Math.abs(velocity) > .02 || flying && !onGround();
        if (running && ++spent >= (air ? 95 : 145)) {
            unit.fuel = Math.max(0, unit.fuel - 1);
            spent = 0;
        }
        if (fireAt != null && unit.ammo > 0 && tickCount - lastShot >= (air ? 15 : 35)) {
            lastShot = tickCount;
            unit.ammo--;
            entityData.set(FIRE, entityData.get(FIRE) + 1);
            Combat.blast(w, this, getEyePosition(), fireAt, driver);
        }
        if (unit.hp < unit.model.hp * .32 && tickCount % 5 == 0)
            w.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 1.3, getZ(), 2, .3, .22, .3, .04);
        unit.yaw = getYRot();
        unit.pos = new Point(blockPosition());
        sync(running);
    }
}
