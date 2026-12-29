package dev.tork.dominion;

import static dev.tork.dominion.Kind.*;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.illager.*;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.zombie.ZombifiedPiglin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.Vec3;

/** An active citizen in a loaded region. Person and Raider records are the persistence boundary. */
public final class Citizen extends PathfinderMob {
    private static final EntityDataAccessor<Integer> LOOK =
            SynchedEntityData.defineId(Citizen.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> KIT =
            SynchedEntityData.defineId(Citizen.class, EntityDataSerializers.INT);
    // Display-only prop. It never enters real equipment slots or the resident's backpack.
    private static final EntityDataAccessor<ItemStack> PROP =
            SynchedEntityData.defineId(Citizen.class, EntityDataSerializers.ITEM_STACK);
    private FieldKit kit = FieldKit.CIVIL;
    private Item planting = Items.AIR;
    private int plantTick;

    public ItemStack prop() {
        return entityData.get(PROP);
    }

    private static final EntityDataAccessor<Integer> MOTION =
            SynchedEntityData.defineId(Citizen.class, EntityDataSerializers.INT);
    private int guardUntil, nextBlock, recovery, animationStart, impactAt;
    private Entity pending;
    private Motion move = Motion.STILL;

    public Motion action() {
        return move;
    }

    public float actionTime(float partial) {
        return Math.max(0, tickCount - animationStart + partial);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (MOTION.equals(key)) {
            move = Motion.get(entityData.get(MOTION) & 255);
            animationStart = tickCount - (entityData.get(MOTION) >>> 8 & 255);
        }
    }

    private void startMotion(Motion action, int elapsed, Item prop) {
        entityData.set(PROP, prop == Items.AIR ? ItemStack.EMPTY : new ItemStack(prop));
        // Preserve the phase at contact when a new worker takes over partway through a swing.
        entityData.set(MOTION, (tickCount << 16) | (elapsed << 8) | action.ordinal());
    }

    void animate(Motion action) {
        animate(action, Items.AIR);
    }

    void animate(Motion action, Item prop) {
        if (action == move
                && action != Motion.STILL
                && tickCount - animationStart < Math.min(4, action.duration)) return;
        startMotion(action, 0, prop);
    }

    void contact(Motion action, Item prop) {
        if (move == action && tickCount - animationStart == action.impact) {
            if (prop != Items.AIR && !prop().is(prop)) entityData.set(PROP, new ItemStack(prop));
        } else startMotion(action, action.impact, prop);
    }

    void planting(Item sapling) {
        if (move == Motion.CHOP || move == Motion.HOE) {
            planting = sapling;
            plantTick = tickCount + 2;
        } else animate(Motion.PLANT, sapling);
    }

    public static final int BLOCK_POSE = 1 << 20, AIM_POSE = 1 << 21;

    public int outfit() {
        return entityData.get(KIT);
    }

    /** A local mannequin for previews. It has no Person, AI, world entry or saved inventory. */
    public void preview(Person p, FieldKit clothes, int accent, boolean civilian) {
        if (!level().isClientSide() || city != null) return;
        Job job = civilian ? Job.FREE : p.job;
        entityData.set(LOOK, Job.FREE.outfit() * 100 + p.look);
        entityData.set(KIT, clothes.visual(accent) | ((p.id / 12) & 1) << 22);
        Item held =
                civilian || !job.military() || clothes.weapon() == FieldKit.Weapon.EMPTY
                        ? Items.AIR
                        : p.gear.item(Loadout.Slot.HAND);
        if (!civilian && !p.toolId.isEmpty() && !job.military()) held = Materials.item(p.toolId);
        equip(EquipmentSlot.MAINHAND, held);
        equip(
                EquipmentSlot.OFFHAND,
                !civilian && clothes.weapon().shield()
                        ? p.gear.item(Loadout.Slot.SHIELD)
                        : Items.AIR);
        for (var slot : Armaments.ARMOR)
            equip(slot, civilian ? Items.AIR : p.gear.item(Loadout.from(slot)));
    }

    Colony city;
    Person worker;
    Conflict.Raider foe;
    private Entity focus;
    private int cooldown, idle;
    private boolean lastOff;
    private BlockPos lastDestination;
    private int emergency, shelterCheck, failedPaths;
    private Point lastSafeSpot;
    private Point stair;
    private int stairUntil;

    void climbTo(Point target) {
        stair = target;
        stairUntil = tickCount + 6;
        getNavigation().stop();
        stairStep();
    }

    private void stairStep() {
        if (stair != null && tickCount <= stairUntil && getY() < stair.y() - .25)
            getMoveControl().setWantedPosition(stair.x() + .5, getY(), stair.z() + .5, .9);
        else stair = null;
    }

    private int safeHouse;
    private Monster danger;
    private static final EntityDataAccessor<Integer> MISSING =
            SynchedEntityData.defineId(Citizen.class, EntityDataSerializers.INT);

    public String missingTool() {
        int value = entityData.get(MISSING);
        if (value < 0)
            return switch (value) {
                case -2 -> "стрелы";
                case -3 -> "патроны";
                case -4 -> "лук или арбалет";
                default -> "оружие";
            };
        return value > 0 && value <= Job.values().length
                ? Tools.required(Job.values()[value - 1])
                : "";
    }

    private static final EntityDataAccessor<Integer> PLATFORM =
            SynchedEntityData.defineId(Citizen.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<java.util.Optional<BlockPos>> HOOK =
            SynchedEntityData.defineId(Citizen.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    final ArcherPost perch = new ArcherPost();
    final WorkReach reach = new WorkReach(this);
    private final Husbandry rural = new Husbandry();

    public BlockPos hook() {
        return entityData.get(HOOK).orElse(null);
    }

    void hook(BlockPos pos) {
        entityData.set(HOOK, java.util.Optional.ofNullable(pos));
    }

    int platformHeight() {
        return entityData.get(PLATFORM);
    }

    public float scaffold() {
        return platformHeight() / 16f;
    }

    void platformHeight(int height) {
        entityData.set(PLATFORM, height);
    }

    private int clearDoorUntil;
    private Point detour;
    private int detourId, detourUntil;

    public Citizen(EntityType<? extends Citizen> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setCanPickUpLoot(false);
        getNavigation().setCanFloat(true);
        getNavigation().setCanOpenDoors(true);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20)
                .add(Attributes.MOVEMENT_SPEED, .285)
                .add(Attributes.FOLLOW_RANGE, 26)
                .add(Attributes.ARMOR, 0)
                .add(Attributes.ATTACK_DAMAGE, 3);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 4f));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(LOOK, 0);
        b.define(KIT, 0);
        b.define(MOTION, 0);
        b.define(PROP, ItemStack.EMPTY);
        b.define(PLATFORM, 0);
        b.define(HOOK, java.util.Optional.empty());
        b.define(MISSING, 0);
    }

    public int appearance() {
        return entityData.get(LOOK);
    }

    boolean hostile() {
        return foe != null;
    }

    private void updatePose() {
        int outfit = kit.visual(hostile() ? 14 : city.color);
        if (guardUntil > tickCount && !getOffhandItem().isEmpty()) outfit |= BLOCK_POSE;
        if (pending != null && kit.weapon().ranged()) outfit |= AIM_POSE;
        if (worker != null) outfit |= ((worker.id / 12) & 1) << 22;
        entityData.set(KIT, outfit);
    }

    private void equip(EquipmentSlot slot, Item item) {
        if (getItemBySlot(slot).getItem() == item) return;
        setItemSlot(slot, item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item));
        setDropChance(slot, 0);
    }

    private void show(EquipmentSlot slot, ItemStack display) {
        if (ItemStack.matches(getItemBySlot(slot), display)) return;
        setItemSlot(slot, display.copy());
        setDropChance(slot, 0);
    }

    void changeGear() {
        cancelAttack();
        guardUntil = 0;
        focus = null;
        dress();
    }

    @Override
    public void hurtArmor(DamageSource source, float hit) {
        if (worker == null || city == null || !(level() instanceof ServerLevel w)) {
            super.hurtArmor(source, hit);
            return;
        }
        if (hit <= 0 || worker.offDuty(city)) return;
        for (var piece : Armaments.ARMOR)
            if (!getItemBySlot(piece).isEmpty())
                worker.gear.wear(
                        w, city, worker, Loadout.from(piece), Math.max(1, (int) (hit * .25)));
    }

    private void cancelAttack() {
        if (pending == null) return;
        pending = null;
        if (isUsingItem() && kit.weapon().ranged()) stopUsingItem();
        animate(Motion.STILL);
        updatePose();
    }

    void bind(Colony c, Person p, Conflict.Raider r) {
        city = c;
        worker = p;
        foe = r;
        getNavigation().setCanOpenDoors(r == null);
        String name;
        if (p != null) {
            p.entity = getUUID();
            name = p.displayName();
            setHealth(Math.clamp(p.health, 1, 20));
        } else {
            r.entity = getUUID();
            name =
                    r.bandit
                            ? "Разбойник"
                            : r.grade >= 3 && !city.traditional
                                    ? "Стрелок · " + c.conflict.enemyName
                                    : "Страж · " + c.conflict.enemyName;
            if (r.courier) name = "Обоз · " + c.conflict.enemyName;
            float max = (float) (20 * c.resistance.health);
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(max);
            setHealth(Math.clamp(r.hp, 1, max));
        }
        setCustomName(Component.literal(name));
        dress();
    }

    boolean archer() {
        return kit.weapon().ranged();
    }

    void dress() {
        boolean enemy = hostile();
        boolean off = !enemy && worker.offDuty(city);
        lastOff = off;
        entityData.set(
                MISSING,
                !enemy
                                && worker.job.military()
                                && !worker.job.crew()
                                && !worker.gear.need(city, worker.job).isEmpty()
                        ? switch (worker.gear.need(city, worker.job)) {
                            case "стрелы" -> -2;
                            case "патроны" -> -3;
                            case "лук или арбалет" -> -4;
                            default -> -1;
                        }
                        : !enemy
                                        && !Tools.required(worker.job).isEmpty()
                                        && !Tools.usable(city, worker)
                                ? worker.job.ordinal() + 1
                                : 0);
        var next =
                enemy
                        ? FieldKit.enemy(city, foe)
                        : off ? FieldKit.CIVIL : FieldKit.of(city, worker);
        if (kit.weapon() != next.weapon() || !enemy && !worker.gear.supplied() && pending != null) {
            cancelAttack();
            guardUntil = 0;
        }
        kit = next;
        int lv = kit.level();
        Job job = enemy ? Job.GUARD : off ? Job.FREE : worker.job;
        int pose = enemy ? (foe.bandit ? 14 : 15) : Job.FREE.outfit();
        int look = enemy ? foe.id % 12 : worker.look;
        int equipment = enemy ? (kit.rifle() ? Math.clamp(lv, 3, 5) : lv >= 2 ? 2 : 1) : 0;
        entityData.set(LOOK, pose * 100 + equipment * 16 + look);
        var w = (ServerLevel) level();
        boolean handsReady = enemy || (!off && worker.ready() && !isPassenger());
        Item hand = enemy ? Armaments.main(kit) : Items.AIR;
        if (!enemy && handsReady) {
            if (job.military() && kit.weapon() != FieldKit.Weapon.EMPTY)
                hand = worker.gear.item(Loadout.Slot.HAND);
            else if (!worker.toolId.isEmpty() && Tools.usable(city, worker))
                hand = Materials.item(worker.toolId);
            if (!worker.serving.isBlank()) hand = Materials.item(worker.serving);
            var shipment = city.civic.operations.delivery(city, worker);
            if (shipment != null && shipment.delivery == Operations.DeliveryStage.TO_SITE
                    || job == Job.PORTER && worker.carried() > 0 && worker.serving.isBlank())
                hand = Items.BARREL;
        }
        if (enemy) {
            equip(EquipmentSlot.MAINHAND, hand);
            equip(EquipmentSlot.OFFHAND, Armaments.off(kit));
            for (var slot : Armaments.ARMOR) equip(slot, Wardrobe.armor(kit, slot));
        } else {
            boolean armed =
                    handsReady
                            && job.military()
                            && hand != Items.AIR
                            && hand == worker.gear.item(Loadout.Slot.HAND);
            if (armed) show(EquipmentSlot.MAINHAND, worker.gear.stack(w, Loadout.Slot.HAND));
            else if (hand != Items.AIR
                    && !worker.toolId.isEmpty()
                    && hand == Materials.item(worker.toolId))
                show(EquipmentSlot.MAINHAND, Tools.stack(w, worker));
            else equip(EquipmentSlot.MAINHAND, hand);
            show(
                    EquipmentSlot.OFFHAND,
                    armed && kit.weapon().shield()
                            ? worker.gear.stack(w, Loadout.Slot.SHIELD)
                            : ItemStack.EMPTY);
            for (var slot : Armaments.ARMOR)
                show(slot, off ? ItemStack.EMPTY : worker.gear.stack(w, Loadout.from(slot)));
        }
        int extra = 0;
        if (job.military() && !enemy) {
            extra =
                    Math.max(0, worker.skill() - 1)
                            + (city.traditional && city.tech.contains(Tech.ARMOR) ? 2 : 0)
                            + (city.civic.unlocked.contains(Civic.Upgrade.RALLY) ? 2 : 0);
        }
        // Equipped items own their combat modifiers. Only training and civic bonuses are innate.
        getAttribute(Attributes.ARMOR).setBaseValue(extra);
        updatePose();
        if (enemy) {
            var health = getAttribute(Attributes.MAX_HEALTH);
            health.setBaseValue(20 * city.resistance.health);
            if (getHealth() > getMaxHealth()) setHealth(getMaxHealth());
        }
    }

    private boolean stale() {
        if (city == null) return true;
        if (hostile()) return !getUUID().equals(foe.entity) || city.conflict.unit(foe.id) != foe;
        return worker == null
                || !getUUID().equals(worker.entity)
                || city.person(worker.id) != worker
                || worker.deployed
                || worker.convoy > 0;
    }

    @Override
    protected void doPush(Entity other) {
        if (other instanceof Citizen neighbour
                && !hostile()
                && !neighbour.hostile()
                && city != null
                && worker != null
                && neighbour.worker != null
                && city == neighbour.city
                && (worker.mineBase != 0
                        || neighbour.worker.mineBase != 0
                        || reach.moving()
                        || neighbour.reach.moving()
                        || clearDoorUntil > tickCount
                        || neighbour.clearDoorUntil > neighbour.tickCount
                        || city.night
                        || city.conflict.active()
                        || worker.panicUntil > city.clock
                        || neighbour.worker.panicUntil > city.clock
                        || city.mealLine.contains(worker.id)
                        || !worker.serving.isBlank()
                        || city.mealLine.contains(neighbour.worker.id)
                        || !neighbour.worker.serving.isBlank())) return;
        super.doPush(other);
    }

    // Math.clamp rejects (+0, -0) bounds. Signed zero is common when walking due south.
    static float turnToward(float from, float to, float step) {
        float delta = net.minecraft.util.Mth.wrapDegrees(to - from);
        return (from + Math.clamp(delta, -step, step)) + 0.0f;
    }

    @Override
    public void tick() {
        if (level() instanceof ServerLevel w
                && worker != null
                && city != null
                && (isSleeping() || worker.bedSpot != null)) {
            if (isSleeping() && (tickCount + getId()) % 15 == 0) spotMonsters(w);
            if (tickCount % 5 == 0) Rest.update(this, w);
        }
        super.tick();
        if (!isSleeping()
                && !isPassenger()
                && ((outfit() & BLOCK_POSE) != 0
                        || (move != Motion.STILL && actionTime(0) < move.duration))) {
            // An idle body can otherwise spend most of a quick slash facing the last waypoint.
            yBodyRot = turnToward(yBodyRot, yHeadRot, 36f);
        }
    }

    @Override
    protected void customServerAiStep(ServerLevel w) {
        super.customServerAiStep(w);
        if (stale()) {
            discard();
            return;
        }
        if (worker != null) rural.checkLine(this);
        if (move != Motion.STILL && tickCount - animationStart >= move.duration)
            animate(Motion.STILL);
        if (planting != Items.AIR && tickCount >= plantTick) {
            if (!isSleeping()
                    && city.awake
                    && pending == null
                    && worker != null
                    && (worker.job == Job.LOGGER || worker.job == Job.FARMER)
                    && worker.ready()
                    && !worker.underPressure()
                    && (move == Motion.CHOP || move == Motion.HOE || move == Motion.STILL))
                animate(Motion.PLANT, planting);
            planting = Items.AIR;
        }
        if (isSleeping()) {
            cancelAttack();
            return;
        }
        if (!city.awake) {
            cancelAttack();
            getNavigation().stop();
            return;
        }
        if (tickCount % 20 == 0 || !hostile() && worker.offDuty(city) != lastOff) dress();
        if (cooldown > 0) cooldown--;
        if (guardUntil == tickCount) updatePose();
        if (pending != null) {
            if (isPassenger() || !canFinishAttack()) cancelAttack();
            else {
                face(pending);
                if (tickCount >= impactAt) strike(w);
                else {
                    getNavigation().stop();
                    return;
                }
            }
        }
        if (isPassenger()) {
            if (!hostile()
                    && getVehicle() instanceof Machine m
                    && (m.unit == null || m.unit.driver != worker.id || !worker.ready()))
                stopRiding();
            else return;
        }
        if (hostile()) {
            foe.pos = new Point(blockPosition());
            foe.hp = getHealth();
        } else {
            worker.pos = new Point(blockPosition());
            worker.health = getHealth();
        }
        if (!hostile() && worker.mineBase != 0 && Minework.tick(this, w)) return;
        if (!hostile() && !reach.moving() && worker.job == Job.ARCHER && perch.climb(w, this))
            return;
        if (!hostile() && !reach.moving() && (tickCount + getId()) % 5 == 0) {
            var tower = TownTraffic.trapped(this);
            if (tower != null) reach.leaveTower(w, tower);
        }
        if (!hostile() && reach.tick(w)) {
            worker.activity = "Спускается с подмостей";
            return;
        }
        if (stair != null) stairStep();
        if ((tickCount + getId()) % 5 != 0) return;
        if (!hostile()) {
            TownTraffic.approach(w, this);
            if (TownTraffic.atDoor(this)) clearDoorUntil = tickCount + 9;
        }
        if (hostile()) {
            enemyAI(w);
            return;
        }
        if ((tickCount + getId()) % 15 == 0) spotMonsters(w);
        boolean alarm = city.conflict.active() || worker.panicUntil > city.clock;
        if (!alarm && !city.night && (tickCount + getId()) % 20 == 0) greetNearby(w);
        if (!worker.inBed
                && (!worker.job.military() || !worker.ready())
                && (alarm || city.night || worker.underPressure())) {
            focus = null;
            Worksites.reset(w, worker);
            if (worker.seated) {
                worker.seated = false;
                stopUsingItem();
            }
            shelter(w, alarm || worker.underPressure());
            return;
        }
        lastSafeSpot = null;
        emergency = 0;
        failedPaths = 0;
        if (!city.queue.isEmpty()) {
            var occupied = TownTraffic.restricted(this, getBlockX(), getBlockZ());
            if (occupied != null) {
                worker.activity = "Обходит стройку";
                var away = detour(w, occupied);
                if (away != null) approach(away, .85, .96);
                else getNavigation().stop();
                return;
            }
        }
        if (ResidentInventory.browsing(worker)) {
            getNavigation().stop();
            Worksites.reset(w, worker);
            worker.activity = "Показывает вещи";
            return;
        }
        if (worker.lastFight == city.clock && cooldown == 0) {
            var other = city.person(worker.fightPartner);
            if (other != null && other.pos.distance(worker.pos) < 3) {
                getLookControl()
                        .setLookAt(other.pos.x() + .5, other.pos.y() + 1, other.pos.z() + .5);
                animate(Motion.SCRAMBLE);
                cooldown = 24;
            }
        }
        if (!worker.ready() || worker.underPressure()) {
            focus = null;
            walk(home(worker.inBed ? CLINIC : HOME), .82);
            return;
        }
        if (city.clock % 5 == 0
                && getHealth() < 20
                && worker.missedMeals == 0
                && (city.portions > 0 || Rations.servings(city.provisions) > 0)) heal(.18f);
        if (worker.job.military() && !worker.job.crew() && !armed()) {
            focus = null;
            worker.activity = "Выдай лично · " + worker.gear.need(city, worker.job);
            if (alarm || danger != null && danger.isAlive() && distanceToSqr(danger) < 144)
                shelter(w, true);
            else {
                var post = city.workplace(worker);
                walk(post == null ? city.hall().door() : post.door(), .89);
            }
            return;
        }
        if (worker.job == Job.ARCHER) {
            Building b = city.workplace(worker);
            if (!perch.assigned(this, b)) {
                focus = null;
                worker.activity =
                        b == null || b.pending()
                                ? "Ждёт готовую башню"
                                : "Проверь дверь и лестницу башни";
                walk(b == null ? city.hall().door() : b.door(), .88);
            } else if (!ArcherPost.up(b, worker.pos)) {
                focus = null;
                worker.activity = "Идёт к своей башне";
                approach(ArcherPost.front(b), .52, 1);
            } else {
                getNavigation().stop();
                ArcherPost.scan(w, this, b);
                if (!engage(w)) worker.activity = "Дозор · обзор " + b.lookoutRange() + " м";
            }
            return;
        }
        if (worker.job == Job.WATCH) {
            var tower = city.workplace(worker);
            if (tower == null) {
                worker.activity = "Нет действующей башни";
                shelter(w, true);
                return;
            }
            // Intercept inside the patrol area and finish close fights even after knockback.
            if (worker.pos.distance(tower.origin) <= 16 + tower.tier
                    || danger != null && distanceToSqr(danger) < 16) {
                if (engage(w)) return;
            } else focus = null;
            worker.activity = "Дежурит у башни";
            var post =
                    Simulation.safe(
                            w,
                            tower.origin.local(tower.turn, (worker.id & 1) * 2 - 1, 0, 3),
                            false);
            approach(post != null ? post : tower.door(), .83, 1.08);
            return;
        }
        if (worker.job.military()) {
            var post = city.civic.posts.get(worker.id);
            if (post != null) {
                if (!post.hold()) {
                    var e = city.conflict;
                    if (e.camp != null
                            && post.position().distance(e.camp.origin) < 12
                            && worker.pos.distance(e.camp.origin) < 14) e.campAnger = 8;
                    if (e.fort != null
                            && post.position().distance(e.fort.origin) < 12
                            && worker.pos.distance(e.fort.origin) < 14) e.fortAnger = 8;
                }
                if (distanceToSqr(Vec3.atBottomCenterOf(post.position().pos())) <= 20 * 20
                        && city.order != Colony.Order.RETURN
                        && engage(w)) return;
                worker.activity = "На назначенном посту";
                if (walk(post.position(), 1.05)) {
                    float facing = post.facing() * 90f;
                    setYRot(facing);
                    setYBodyRot(facing);
                    setYHeadRot(facing);
                }
                return;
            }
            if (worker.job.crew() && board(w)) return;
            if (city.order != Colony.Order.RETURN && engage(w)) return;
            Point goal = city.hall().door();
            switch (city.order) {
                case FOLLOW -> {
                    ServerPlayer leader = w.getServer().getPlayerList().getPlayer(city.commander);
                    if (leader != null
                            && leader.level() == w
                            && new Point(leader.blockPosition()).distance(city.hall().origin) < 180)
                        goal = new Point(leader.blockPosition());
                    worker.activity = "Сопровождение";
                }
                case ADVANCE -> {
                    goal = city.rally;
                    worker.activity = "Выдвигается к метке";
                }
                case HOLD -> {
                    goal = city.rally;
                    worker.activity = "Держит позицию";
                }
                case RETURN -> {
                    goal = home(BARRACKS);
                    worker.activity = "Возвращается";
                }
                default -> {
                    worker.activity = "Дозор";
                    var tower = city.best(TOWER);
                    if (city.conflict.active() && city.conflict.entry != null) {
                        Point h = city.hall().origin, e = city.conflict.entry;
                        goal = h.plus((e.x() - h.x()) / 2, 0, (e.z() - h.z()) / 2);
                    } else if (tower != null) goal = tower.door();
                    else goal = patrol(w);
                }
            }
            walk(goal, 1.04);
            return;
        }
        work(w);
    }

    private boolean listenerNear;

    private void greetNearby(ServerLevel w) {
        if (tickCount < 22 || worker.inBed || worker.seated || !worker.ready()) return;
        boolean nearby = false;
        for (var player : w.players()) {
            if (player.isSpectator()
                    || !city.members.containsKey(player.getUUID())
                    || distanceToSqr(player) > 25
                    || !hasLineOfSight(player)) continue;
            nearby = true;
            break;
        }
        boolean arrived = nearby && !listenerNear;
        listenerNear = nearby;
        int now = w.getServer().getTickCount();
        if (!arrived || now < city.voiceAt || now < worker.ambientAfter || now < worker.voiceAfter)
            return;
        worker.ambientAfter = now + 1200;
        city.voiceAt = now + 320 + getRandom().nextInt(121);
        say(w, Dominion.HELLO, .56f);
    }

    // Interaction, thanks and distress have different cooldowns. Another
    // citizen's spontaneous greeting must never swallow the player's response.
    void voice(net.minecraft.sounds.SoundEvent sound) {
        if (worker == null || city == null || !(level() instanceof ServerLevel w)) return;
        int now = w.getServer().getTickCount();
        if (sound == Dominion.FEAR) {
            if (now < city.fearAt) return;
            city.fearAt = now + 60;
        } else if (sound == Dominion.THANKS) {
            if (now < worker.thanksAfter) return;
            worker.thanksAfter = now + 30;
        } else {
            if (now < worker.voiceAfter) return;
            worker.voiceAfter = now + 36;
        }
        city.voiceAt = Math.max(now + 160, city.voiceAt);
        worker.ambientAfter = Math.max(now + 600, worker.ambientAfter);
        say(w, sound, sound == Dominion.FEAR ? .75f : sound == Dominion.THANKS ? .72f : .68f);
    }

    private void say(ServerLevel w, net.minecraft.sounds.SoundEvent sound, float volume) {
        float pitch =
                (worker.female() ? 1.04f : .90f)
                        + .013f * Math.floorMod(worker.look, 7)
                        + getRandom().nextFloat() * .025f;
        w.playSound(
                null,
                getX(),
                getEyeY() - .14,
                getZ(),
                sound,
                net.minecraft.sounds.SoundSource.NEUTRAL,
                volume,
                pitch);
    }

    private boolean aggressive(Monster e) {
        if (!e.isAlive() || e.isNoAi()) return false;
        return e instanceof Zombie && !(e instanceof ZombifiedPiglin)
                || e instanceof AbstractSkeleton
                || e instanceof Spider && city.night
                || e instanceof Pillager
                || e instanceof Vindicator
                || e.getTarget() == this;
    }

    private void spotMonsters(ServerLevel w) {
        double closest = 14 * 14;
        danger = null;
        for (var monster :
                w.getEntitiesOfClass(
                        Monster.class, getBoundingBox().inflate(14, 7, 14), this::aggressive)) {
            double dist = distanceToSqr(monster);
            if (dist > 14 * 14 || !monster.hasLineOfSight(this) || !monster.canAttack(this))
                continue;
            if (monster.getTarget() == null || !monster.getTarget().isAlive())
                monster.setTarget(this);
            if (dist <= closest) {
                danger = monster;
                closest = dist;
            }
        }
        if (danger != null && !worker.job.military()) {
            if (worker.panicUntil <= city.clock) {
                voice(Dominion.FEAR);
                worker.fear = Math.min(100, worker.fear + 7);
                worker.remember(city.clock, 0, "Спасается от монстров", -1);
            }
            worker.panicUntil = city.clock + Math.max(9, city.speed * 5);
        }
    }

    private boolean usable(Building house) {
        return house != null
                && house.active()
                && (house.kind == HOME
                        || house.kind == HALL
                        || (house.kind.pasture() && worker.home == house.id))
                && !house.pending()
                && level().isLoaded(house.origin.pos());
    }

    private Point inside(Building b) {
        if (b.kind.pasture()) return b.origin.local(b.turn, 0, 1, -2);
        boolean large = b.kind == HALL;
        int width = large ? 5 : 3, depth = large ? 4 : 3;
        for (int i = 0; i < width * depth; i++) {
            int n = (worker.id * 7 + i) % (width * depth);
            Point p = b.origin.local(b.turn, n % width - width / 2, 1, n / width - depth / 2);
            var pos = p.pos();
            var ground = level().getBlockState(pos.below());
            if (!ground.isFaceSturdy(level(), pos.below(), net.minecraft.core.Direction.UP))
                continue;
            if (level().getBlockState(pos).getCollisionShape(level(), pos).isEmpty()
                    && level().getBlockState(pos.above())
                            .getCollisionShape(level(), pos.above())
                            .isEmpty()) return p;
        }
        return null;
    }

    private void shelter(ServerLevel w, boolean alarm) {
        var main = city.plot(worker.home);
        if (!usable(main)) main = city.hall();
        var reserve = city.plot(city.fallbackShelter);
        if (!usable(reserve) || reserve == main) reserve = city.hall();
        if (reserve == main)
            for (var b : city.plots)
                if (b != main && usable(b)) {
                    reserve = b;
                    break;
                }
        var desired = emergency > tickCount ? reserve : main;
        if (!usable(desired)) {
            worker.activity = alarm ? "Ищет безопасное место" : "Ночует у стройки";
            if (alarm && danger != null && danger.isAlive() && distanceToSqr(danger) < 100) {
                var away =
                        net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(
                                this, 9, 4, danger.position());
                if (away != null) getNavigation().moveTo(away.x, away.y, away.z, 1.36);
            } else {
                var camp = city.hall().pending() ? detour(w, city.hall()) : city.hall().door();
                if (camp != null) walk(camp, .93);
            }
            return;
        }
        var porch =
                desired.origin.local(desired.turn, desired.entranceX(), 1, desired.entranceZ() + 1);
        var center =
                desired.origin.local(desired.turn, desired.entranceX(), 1, desired.entranceZ() - 1);
        // Route round the facade first. A partial path to the rear of a house is not an entrance.
        if (!Rest.indoors(this, desired)) {
            worker.activity = alarm ? "Бежит в укрытие" : "Возвращается на ночлег";
            boolean threshold =
                    distanceToSqr(porch.x() + .5, porch.y(), porch.z() + .5) < 3.1 * 3.1;
            approach(threshold ? center : porch, threshold ? .68 : 1.04, alarm ? 1.32 : .98);
            if (!worker.routeBlocked) {
                failedPaths = 0;
                return;
            }
            if (++failedPaths < 15) return;
            if (emergency <= tickCount && reserve != main) {
                emergency = tickCount + 240;
                lastSafeSpot = null;
                failedPaths = 0;
                return;
            }
        }
        if (!alarm && city.night && desired == main && Rest.seek(this, w, main)) return;
        if (lastSafeSpot == null || safeHouse != desired.id || tickCount >= shelterCheck) {
            safeHouse = desired.id;
            lastSafeSpot = inside(desired);
            shelterCheck = tickCount + 100;
        }
        boolean inside = lastSafeSpot != null && approach(lastSafeSpot, 1.05, alarm ? 1.32 : .98);
        if (inside) {
            failedPaths = 0;
            worker.activity =
                    alarm ? "В укрытии · " + desired.kind.title : "Ночует · " + desired.kind.title;
            return;
        }
        worker.activity = alarm ? "Бежит в укрытие" : "Возвращается на ночлег";
        if (lastSafeSpot == null || worker.routeBlocked) failedPaths++;
        else failedPaths = 0;
        if (failedPaths > 14) {
            if (emergency <= tickCount && reserve != main) {
                emergency = tickCount + 360;
                lastSafeSpot = null;
                failedPaths = 0;
                return;
            }
            worker.activity = "Путь к укрытию перекрыт";
            if (danger != null && danger.isAlive() && distanceToSqr(danger) < 81) {
                var away =
                        net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(
                                this, 9, 4, danger.position());
                if (away != null) getNavigation().moveTo(away.x, away.y, away.z, 1.36);
            }
        }
    }

    private boolean board(ServerLevel w) {
        for (var v : city.fleet)
            if (v.driver == worker.id
                    && !v.enemy
                    && v.remaining == 0
                    && v.entity != null
                    && w.getEntity(v.entity) instanceof Machine m) {
                worker.activity = "Экипаж · " + v.model.title;
                if (distanceToSqr(m) < 12) {
                    if (m.getPassengers().size() < 2) startRiding(m, false, false);
                    getNavigation().stop();
                } else walk(new Point(m.blockPosition()), 1.05);
                return true;
            }
        return false;
    }

    private Point patrol(ServerLevel w) {
        var h = city.hall().origin;
        int n = (city.clock / 14 + worker.id) % 4;
        var q = h.local(n, 0, 0, 9);
        var spot = Construction.surface(w, q.x(), q.z());
        return spot != null ? spot : city.hall().door();
    }

    private Point home(Kind k) {
        var b = k == HOME ? city.plot(worker.home) : city.best(k);
        if (b == null || !b.active() || b.pending()) return city.hall().door();
        if (k == HOME && b.kind.pasture()) return b.origin.local(b.turn, 0, 1, -2);
        if (k == HOME && b.kind == HALL) return b.door();
        if ((k == HOME || k == CLINIC) && b.active()) return b.origin.plus(0, 1, 0);
        return b.door();
    }

    @Override
    protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(
            Level level) {
        return new TownNavigation(this, level);
    }

    Colony roadColony() {
        return hostile() ? null : city;
    }

    private boolean carryOrder() {
        var ops = city.civic.operations;
        var site = ops.delivery(city, worker);
        if (site == null) return false;
        if (site.delivery == Operations.DeliveryStage.TO_WAREHOUSE) {
            worker.activity = "Идёт за материалами";
            if (walk(Operations.warehouse(city), .93)) {
                site.delivery = Operations.DeliveryStage.TO_SITE;
                site.issue = "В пути · " + worker.name;
                dress();
            }
        } else {
            worker.activity = "Везёт материалы · " + site.kind.title;
            if (walk(Operations.deliveryPoint(site), .9)) {
                ops.delivered(city, site);
                dress();
            }
        }
        return true;
    }

    private Building assignedSite() {
        return city.civic.enabled ? city.civic.operations.work(city, worker) : city.current();
    }

    private void work(ServerLevel w) {
        if (carryOrder()) return;
        if (Dining.work(this, w)) return;
        if (city.civic.operations.onBreak(city, worker)
                && city.civic.services.containsKey(Civic.Service.CANTEEN)) {
            worker.activity = "Общий обед";
            walk(city.civic.services.get(Civic.Service.CANTEEN).pos(), .84);
            return;
        }
        if (SiteBoard.work(this, w)) return;
        if (BuilderSupply.work(this, w)) return;
        if (city.civic.operations.preparing(city, worker)) {
            worker.activity = "Готовит материалы в мастерской";
            walk(city.civic.services.get(Civic.Service.WORKSHOP).pos(), .86);
            return;
        }
        var school = city.civic.services.get(Civic.Service.SCHOOL);
        if (school != null && city.civic.operations.inClass(city, worker)) {
            worker.activity = "Учится в школе";
            walk(school.pos(), .85);
            return;
        }
        if (rural.work(this, w) || Worksites.work(this, w) || Freight.work(this, w)) return;
        if (worker.job == Job.FREE) {
            worker.activity = "Без профессии";
            walk(patrol(w), .65);
            return;
        }
        var post = city.workplace(worker);
        if (post == null) {
            worker.activity = "Нет рабочего здания";
            walk(city.hall().door(), .76);
            return;
        }
        int period = (city.clock + worker.id * 3) / 11;
        Point goal = post == null ? patrol(w) : post.door();
        worker.activity = post == null ? "Собирает припасы" : post.kind.title;
        switch (worker.job) {
            case BUILDER -> {
                var site = assignedSite();
                var backup = city.civic.operations.crew(city, worker.crew).backup();
                boolean stalled =
                        city.civic.storm
                                || site != null && site.delivery != Operations.DeliveryStage.READY;
                worker.activity = site == null ? "Ожидает заказа" : "Строит · " + site.kind.title;
                goal = site == null ? patrol(w) : site.door();
                Point terrain = Terrain.workplace(city);
                if (terrain != null && city.civic.operations.onTerrain(city, worker)) {
                    worker.activity = "Работы на участке";
                    if (reach.moving()) return;
                    goal = terrain;
                } else if (site != null && !stalled) {
                    if (reach.moving() || site.assignedBuilder == worker.id) {
                        worker.activity =
                                worker.routeBlocked
                                        ? "Ищет проход к блоку"
                                        : site.workAt != null
                                                        && !WorkReach.can(
                                                                this, site.workAt, site.workMate)
                                                ? "Идёт к блоку"
                                                : "Строит · " + site.kind.title;
                        return;
                    }
                    var waiting = detour(w, site);
                    if (waiting != null) goal = waiting;
                } else if (site != null && stalled) {
                    worker.activity =
                            backup == Civic.Backup.REST
                                    ? "Пауза · отдых"
                                    : "Пауза · подготовка припасов";
                    goal = backup == Civic.Backup.REST ? home(HOME) : home(STORE);
                } else if (site == null && !city.civic.ready(Civic.Service.BUILDER, city.clock)) {
                    var starter = city.civic.services.get(Civic.Service.BUILDER);
                    if (starter != null) {
                        worker.activity = "Подготовка хижины";
                        goal = starter.pos();
                    }
                }
            }
            case DOCTOR -> {
                if (post != null) {
                    for (var person : city.people)
                        if (person.health < 16
                                && person.inBed
                                && person.entity != null
                                && w.getEntity(person.entity) instanceof Citizen patient) {
                            goal = person.pos;
                            if (this.distanceTo(patient) < 3 && cooldown == 0) {
                                patient.heal(2 + post.tier);
                                animate(Motion.TREAT, Items.POTION);
                                cooldown = 60;
                            }
                            break;
                        }
                }
            }
            case ENGINEER -> {
                for (var v : city.fleet)
                    if (!v.enemy && v.remaining > 0) goal = home(v.model.factory);
            }
            default -> {
                if (post != null && period % 4 == 0) goal = city.hall().door();
            }
        }
        if (walk(goal, .87)
                && cooldown == 0
                && worker.job != Job.BUILDER
                && !Worksites.physical(worker.job)) {
            if ((worker.job == Job.SCIENTIST || worker.job == Job.TRADER) && move != Motion.WRITE)
                animate(Motion.WRITE, Items.FEATHER);
            else if ((worker.job == Job.SMITH || worker.job == Job.ENGINEER)
                    && move != Motion.CRAFT) animate(Motion.CRAFT, Items.IRON_INGOT);
            cooldown = 34 + worker.id % 20;
            if (post != null)
                getLookControl()
                        .setLookAt(
                                post.origin.x() + .5, post.origin.y() + 1.3, post.origin.z() + .5);
        }
    }

    private Point detour(ServerLevel w, Building site) {
        if (detour == null || detourId != site.id || tickCount >= detourUntil) {
            detour = TownTraffic.outside(w, this, site);
            detourId = site.id;
            detourUntil = tickCount + 100;
        }
        return detour;
    }

    boolean walk(Point to, double speed) {
        return approach(to, 1.78, speed);
    }

    boolean approach(Point to, double range, double speed) {
        if (to == null) return false;
        if (!hostile() && level() instanceof ServerLevel w) {
            var restricted = TownTraffic.restricted(this, to.x(), to.z());
            if (restricted != null) {
                var point = detour(w, restricted);
                if (point != null) approachOutside(point, .97, speed);
                else getNavigation().stop();
                return false;
            }
        }
        return approachOutside(to, range, speed);
    }

    private boolean approachOutside(Point to, double range, double speed) {
        BlockPos target = to.pos();
        // Keep moving through the threshold even if the ordinary arrival radius reaches it.
        if (level().getBlockState(blockPosition()).getBlock() instanceof DoorBlock
                && !target.equals(blockPosition())) range = Math.min(range, .48);
        if (distanceToSqr(to.x() + .5, to.y(), to.z() + .5) <= range * range) {
            getNavigation().stop();
            if (!hostile()) {
                worker.routeLength = 0;
                worker.routeBlocked = false;
            }
            idle = 0;
            return true;
        }
        if (!level().isLoaded(target)) {
            if (!hostile()) worker.routeBlocked = true;
            return false;
        }
        if (!target.equals(lastDestination)
                || getNavigation().isDone()
                || getNavigation().isStuck()) {
            if (idle > 0 && target.equals(lastDestination)) {
                idle--;
                return false;
            }
            var floor = level().getBlockState(blockPosition().below());
            if (city != null
                    && !hostile()
                    && city.civic.routes.stream()
                            .anyMatch(
                                    route ->
                                            getBlockX()
                                                            >= Math.min(
                                                                    route.first().x(),
                                                                    route.last().x())
                                                    && getBlockX()
                                                            <= Math.max(
                                                                    route.first().x(),
                                                                    route.last().x())
                                                    && getBlockZ()
                                                            >= Math.min(
                                                                    route.first().z(),
                                                                    route.last().z())
                                                    && getBlockZ()
                                                            <= Math.max(
                                                                    route.first().z(),
                                                                    route.last().z()))
                    && (floor.is(net.minecraft.world.level.block.Blocks.COBBLESTONE)
                            || floor.is(net.minecraft.world.level.block.Blocks.OAK_PLANKS)))
                speed *= 1.24;
            if (worker != null && !hostile()) speed *= worker.routePace(worker.job);
            boolean moved =
                    getNavigation()
                            .moveTo(to.x() + .5, to.y(), to.z() + .5, range < 1.6 ? 0 : 1, speed);
            if (!hostile()) {
                var path = getNavigation().getPath();
                worker.routeBlocked =
                        !moved
                                || path == null
                                || (!path.canReach() && (path.isDone() || path.getNodeCount() < 2));
                worker.routeLength = path == null ? 0 : path.getNodeCount();
            }
            lastDestination = target;
            idle = 4;
        }
        return false;
    }

    private void face(Entity target) {
        double x = target.getX() - getX(), z = target.getZ() - getZ();
        if (x * x + z * z > 1.0e-5) {
            float yaw = (float) Math.toDegrees(Math.atan2(-x, z));
            setYRot(turnToward(getYRot(), yaw, 56f));
            setYHeadRot(turnToward(getYHeadRot(), yaw, 63f));
        }
        getLookControl().setLookAt(target, 55, 36);
    }

    boolean armed() {
        return hostile()
                || worker != null
                        && worker.job.military()
                        && worker.gear.supplied()
                        && kit.weapon() != FieldKit.Weapon.EMPTY
                        && worker.gear.need(city, worker.job).isEmpty();
    }

    private Building archerTower() {
        if (hostile() || worker.job != Job.ARCHER) return null;
        var b = city.plot(worker.workplace);
        return perch.assigned(this, b) && ArcherPost.up(b, new Point(blockPosition())) ? b : null;
    }

    private boolean engage(ServerLevel w) {
        if (!armed()) return false;
        boolean watch = !hostile() && worker.job == Job.WATCH;
        var perchTower = archerTower();
        double radius = perchTower != null ? perchTower.bowRange() : hostile() ? 17 : 20;
        // Do not pursue the last target we just pushed away while a second attacker
        // is already at the guard's side. Preserve the target throughout the windup.
        if (watch
                && !kit.weapon().ranged()
                && danger != null
                && distanceToSqr(danger) < 16
                && (focus == null
                        || !focus.isAlive()
                        || distanceToSqr(focus)
                                > Math.pow(kit.weapon().contact(focus.getBbWidth()), 2))) {
            var close = Combat.nearest(w, this, city, false, 3.8);
            if (close != null) focus = close;
        }
        if (focus == null
                || !Combat.opponent(focus, city, hostile())
                || distanceToSqr(focus) > (perchTower != null ? radius * radius : 26 * 26)
                || tickCount % 40 < 5) focus = Combat.nearest(w, this, city, hostile(), radius);
        if (focus == null) return false;
        if (watch) {
            var tower = city.plot(worker.workplace);
            if (tower == null
                    || new Point(focus.blockPosition()).distance(tower.origin) > 12 + tower.tier
                            && distanceToSqr(focus) > 4 * 4) {
                focus = null;
                return false;
            }
        }
        var weapon = kit.weapon();
        if (weapon == FieldKit.Weapon.EMPTY) return false;
        if (!hostile()) worker.activity = "В бою · " + weapon.title;
        double distance = distanceToSqr(focus);
        double reach = perchTower != null ? radius : weapon.contact(focus.getBbWidth());
        if (distance < reach * reach + 2.5) face(focus);
        else getLookControl().setLookAt(focus, 40, 33);
        var action = Motion.combat(weapon);
        if (weapon.shield()
                && !getOffhandItem().isEmpty()
                && distance < 7 * 7
                && nextBlock <= tickCount
                && (distance > reach * reach || cooldown > action.impact)
                && guardUntil <= tickCount) {
            guardUntil = tickCount + 9;
            updatePose();
        }
        if (distance > reach * reach || !hasLineOfSight(focus)) {
            if (perchTower != null) {
                focus = null;
                return false;
            }
            if (distance < 9 && hasLineOfSight(focus)) {
                getNavigation().stop();
                getMoveControl().setWantedPosition(focus.getX(), focus.getY(), focus.getZ(), .91);
            } else if (tickCount % 15 < 5 || getNavigation().isDone())
                getNavigation().moveTo(focus, 1.14);
            return true;
        }
        getNavigation().stop();
        if (cooldown > action.impact) return true;
        if (!hostile() && getMainHandItem().getItem() != worker.gear.item(Loadout.Slot.HAND))
            dress();
        if (weapon.ranged() && !isUsingItem()) startUsingItem(InteractionHand.MAIN_HAND);
        guardUntil = 0;
        pending = focus;
        impactAt = tickCount + action.impact;
        animate(action);
        updatePose();
        if (action.impact == 0) strike(w);
        return true;
    }

    private boolean canFinishAttack() {
        if (pending == null || !Combat.opponent(pending, city, hostile())) return false;
        if (hostile())
            return city.conflict.truce == 0
                    && (city.resistance != Resistance.PEACEFUL || city.conflict.defensive(foe));
        return worker.job.military()
                && worker.ready()
                && !worker.underPressure()
                && (city.order != Colony.Order.RETURN
                        || worker.job == Job.WATCH
                        || worker.job == Job.ARCHER)
                && (worker.job != Job.ARCHER || archerTower() != null)
                && armed()
                && !ResidentInventory.browsing(worker)
                && FieldKit.of(city, worker).weapon() == kit.weapon();
    }

    private void strike(ServerLevel w) {
        var weapon = kit.weapon();
        focus = pending;
        pending = null;
        if (weapon.ranged() && isUsingItem()) stopUsingItem();
        updatePose();
        boolean watch = !hostile() && worker.job == Job.WATCH;
        var tower = archerTower();
        int equipped = hostile() ? 0 : worker.gear.count(FieldKit.Suit.ARCHER);
        cooldown =
                watch && !weapon.ranged() && !kit.rifle()
                        ? 14
                        : !hostile() && weapon.ranged()
                                ? weapon.delay
                                        - equipped * 5 / 4
                                        - (tower == null ? 0 : (int) (4 * worker.aptitude()))
                                : kit.delay();
        double distance = distanceToSqr(focus);
        // A telegraphed attack can be evaded. Never retarget during the downswing.
        if (distance
                        > Math.pow(
                                (tower != null
                                                ? tower.bowRange()
                                                : weapon.contact(focus.getBbWidth()))
                                        + .22,
                                2)
                || !hasLineOfSight(focus)) return;
        boolean enemy = hostile();
        float amount =
                enemy
                        ? (float) ((2.5f + foe.grade * .55f) * city.resistance.damage)
                        : 3 + kit.level() * .7f + worker.skill() * .6f;
        if (watch && !weapon.ranged())
            amount += 3.8f + .25f * kit.level() + .95f * worker.aptitude();
        if (!enemy && (weapon.ranged() || kit.rifle()) && !worker.gear.fire(w, worker, city))
            return;
        if (kit.rifle()) {
            Combat.shot(w, this, focus, damageSources().mobAttack(this), amount + 1.5f);
        } else if (weapon.ranged()) {
            loose(w, amount);
        } else {
            var src = damageSources().mobAttack(this);
            float hit =
                    kit.melee(
                            amount,
                            Math.sqrt(distance),
                            focus instanceof LivingEntity e ? e.getArmorValue() : 0);
            if (weapon == FieldKit.Weapon.SABRE && tickCount < recovery) {
                hit *= 1.24f;
                recovery = 0;
            }
            boolean connected = focus.hurtServer(w, src, hit);
            if (connected && watch && focus instanceof LivingEntity opponent) {
                opponent.knockback(
                        .15, getX() - opponent.getX(), getZ() - opponent.getZ(), src, hit);
            }
            if (connected
                    && weapon == FieldKit.Weapon.MAUL
                    && focus instanceof LivingEntity victim) {
                victim.knockback(.88, getX() - victim.getX(), getZ() - victim.getZ(), src, hit);
            }
            playSound(
                    weapon == FieldKit.Weapon.MAUL
                            ? SoundEvents.ANVIL_LAND
                            : SoundEvents.PLAYER_ATTACK_SWEEP,
                    .28f,
                    weapon == FieldKit.Weapon.MAUL ? .86f : 1.16f);
        }
        if (!enemy) {
            worker.gear.wear(w, city, worker, Loadout.Slot.HAND, 1);
            worker.learn(4);
            if (!focus.isAlive()) worker.kills++;
        }
    }

    private void loose(ServerLevel w, float amount) {
        boolean bolt = kit.weapon() == FieldKit.Weapon.CROSSBOW;
        var arrow =
                new net.minecraft.world.entity.projectile.arrow.Arrow(
                        w, this, new ItemStack(Items.ARROW), getMainHandItem().copy()) {
                    @Override
                    protected boolean canHitEntity(Entity target) {
                        return super.canHitEntity(target)
                                && Combat.opponent(
                                        target, Citizen.this.city, Citizen.this.hostile());
                    }
                };
        Vec3 delta = focus.getBoundingBox().getCenter().subtract(arrow.position());
        float speed = bolt ? 2.16f : 1.72f;
        double elevation =
                delta.horizontalDistance() * .025 * delta.horizontalDistance() / (speed * speed);
        double research =
                !hostile() && city.traditional && city.tech.contains(Tech.SMALL_ARMS) ? 1.2 : 1;
        arrow.setBaseDamage(amount * research * (bolt ? 1.39 : 1) / speed);
        float spread =
                hostile()
                        ? kit.dispersion()
                        : (bolt ? 2.45f : 3.4f)
                                * (1 - .0875f * worker.gear.count(FieldKit.Suit.ARCHER));
        if (archerTower() != null) spread *= Math.max(.4f, .72f - .25f * (float) worker.aptitude());
        arrow.shoot(delta.x, delta.y + elevation, delta.z, speed, spread);
        w.addFreshEntity(arrow);
        playSound(
                bolt ? SoundEvents.CROSSBOW_SHOOT : SoundEvents.ARROW_SHOOT,
                .46f,
                bolt ? .92f : 1.1f);
    }

    private int bracedAt = -1;

    @Override
    public void knockback(
            double power, double x, double z, DamageSource source, float hit, boolean effect) {
        // A shielded sentry plants his feet against mob blows. Keep the full
        // displacement from explosions, projectiles, and attacks from behind.
        if (!effect
                && worker != null
                && worker.job == Job.WATCH
                && worker.ready()
                && source.getDirectEntity() instanceof Monster attacker
                && !isPassenger()
                && kit.weapon().shield()
                && !getOffhandItem().isEmpty()
                && !source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) {
            if (tickCount == bracedAt) power *= .12;
            else if (getLookAngle().dot(attacker.position().subtract(position())) > 0) power *= .50;
        }
        super.knockback(power, x, z, source, hit, effect);
    }

    private float guard(DamageSource source, float hit) {
        var from = source.getSourcePosition();
        if (hit <= 0
                || pending != null
                || !kit.weapon().shield()
                || getOffhandItem().isEmpty()
                || tickCount < nextBlock
                || from == null
                || source.getEntity() == null
                || source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_SHIELD)
                || isPassenger()
                || isSleeping()
                || (!hostile() && !worker.ready())) return hit;
        Vec3 facing = getLookAngle().multiply(1, 0, 1).normalize();
        Vec3 toward = from.subtract(position()).multiply(1, 0, 1).normalize();
        boolean light = getOffhandItem().is(Armaments.BUCKLER);
        if (facing.dot(toward) < (light ? .45 : -.19)) return hit;
        boolean watch = worker != null && worker.job == Job.WATCH;
        bracedAt = tickCount;
        nextBlock = tickCount + (watch ? 16 : light ? 27 : 36);
        guardUntil = tickCount + (light ? 7 : 13);
        if (light) {
            recovery = tickCount + 15;
            cooldown = Math.min(cooldown, 5);
        }
        updatePose();
        playSound(SoundEvents.SHIELD_BLOCK.value(), .38f, light ? 1.18f : .86f);
        if (worker != null && level() instanceof ServerLevel w)
            worker.gear.wear(w, city, worker, Loadout.Slot.SHIELD, Math.max(1, (int) hit));
        return hit * (watch ? .23f : light ? .44f : .20f);
    }

    private final Siege siege = new Siege();

    private void enemyAI(ServerLevel w) {
        if (city.conflict.truce > 0) {
            siege.clear(w, this);
            focus = null;
            getNavigation().stop();
            return;
        }
        if (foe.courier || foe.escort) {
            if (foe.escort
                    && (city.resistance != Resistance.PEACEFUL || city.conflict.defensive(foe))
                    && engage(w)) return;
            if (foe.routeEnd != null && walk(foe.routeEnd, .93) && foe.courier) {
                EnemyConvoy.delivered(city, foe);
                discard();
            }
            return;
        }
        if (city.resistance == Resistance.PEACEFUL) {
            siege.clear(w, this);
            Building base = foe.bandit ? city.conflict.camp : city.conflict.fort;
            boolean local = base != null && foe.pos.distance(base.origin) <= 18;
            if (local && city.conflict.defensive(foe) && engage(w)) return;
            focus = null;
            if (base != null) walk(base.door(), .86);
            return;
        }
        if (engage(w)) {
            siege.clear(w, this);
            return;
        }
        if (foe.sentry) {
            Building base = foe.bandit ? city.conflict.camp : city.conflict.fort;
            if (base != null) walk(base.door(), .85);
            return;
        }
        if (!siege.act(w, this)) walk(city.hall().door(), .97);
    }

    @Override
    public boolean hurtServer(ServerLevel w, DamageSource src, float amount) {
        if (city != null
                && (!city.awake
                        || src.getEntity() instanceof Citizen other
                                && other.city == city
                                && other.hostile() == hostile())) return false;
        if (foe != null && city.conflict.truce > 0) return false;
        if (foe != null
                && src.getEntity() instanceof Player p
                && city.members.containsKey(p.getUUID())) city.conflict.provoke(city, foe);
        if (worker != null && src.getEntity() instanceof Player) return false;
        if (city != null) amount = guard(src, amount);
        if (worker != null
                && worker.job == Job.WATCH
                && worker.ready()
                && src.getEntity() instanceof Monster foeMob) {
            danger = foeMob;
            if (pending == null && (focus == null || distanceToSqr(focus) > 6.25)) focus = foeMob;
            amount *= .80f;
        }
        if (worker != null) {
            if (worker.wounds > 0 && getHealth() <= amount && city.level(CLINIC) > 0) return false;
            if (amount >= getHealth()
                    && city.level(CLINIC) > 0
                    && worker.wounds == 0
                    && city.stock.spend(new Cargo().add(Good.BREAD, 3))) {
                worker.wounds = 120;
                worker.injuryAt = city.clock;
                worker.remember(city.clock, 0, "Получил ранение при обороне", -2);
                worker.health = 3;
                setHealth(3);
                worker.pos = city.best(CLINIC).door();
                worker.entity = null;
                city.tell(worker.name + " доставлен в больницу.");
                discard();
                return false;
            }
        }
        boolean hit = super.hurtServer(w, src, amount);
        if (hit && worker != null) worker.health = getHealth();
        if (hit && foe != null) foe.hp = getHealth();
        return hit;
    }

    @Override
    public void die(DamageSource source) {
        if (level() instanceof ServerLevel w) siege.clear(w, this);
        if (level() instanceof ServerLevel && city != null) {
            if (worker != null && getUUID().equals(worker.entity)) {
                if (isSleeping()) stopSleeping();
                Worksites.reset((ServerLevel) level(), worker);
                for (var slot : Armaments.ARMOR) setItemSlot(slot, ItemStack.EMPTY);
                setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
                setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                Tools.drop((ServerLevel) level(), worker, blockPosition());
                city.fallen(worker, Casualties.reason(source));
            }
            if (foe != null && getUUID().equals(foe.entity)) {
                if (foe.courier
                        && source.getEntity() instanceof Player p
                        && city.members.containsKey(p.getUUID())) EnemyConvoy.defeated(city, foe);
                else {
                    city.conflict.units.remove(foe);
                    if (foe.courier) EnemyConvoy.restore(city);
                }
                city.conflict.enemyLosses++;
            }
        }
        super.die(source);
    }

    @Override
    protected InteractionResult mobInteract(Player p, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (p instanceof ServerPlayer sp
                && worker != null
                && city != null
                && city.members.containsKey(p.getUUID())) {
            var data = DominionData.get(sp.level().getServer());
            if (!data.select(sp.getUUID(), city)) return InteractionResult.FAIL;
            if (p.isSecondaryUseActive()
                    && (city.office(sp.getUUID()).manage()
                            || worker.job.military() && city.office(sp.getUUID()).army())) {
                String why;
                if (Tools.fits(worker.job, sp.getMainHandItem())) {
                    why =
                            Tools.issue(
                                    sp,
                                    city,
                                    worker,
                                    2 + sp.getInventory().getSelectedSlot(),
                                    Tools.descriptor(sp.getMainHandItem()));
                    if (why.isEmpty()) {
                        dress();
                        data.setDirty();
                        why = worker.name + " · инструмент выдан";
                    }
                } else if (Loadout.classify(sp.getMainHandItem()) != null) {
                    why =
                            Loadout.transfer(
                                    sp,
                                    city,
                                    worker,
                                    sp.getInventory().getSelectedSlot(),
                                    Loadout.offer(worker, sp.getMainHandItem()));
                    if (why.isEmpty()) why = worker.name + " · снаряжение выдано";
                } else why = ResidentInventory.open(sp, city, worker);
                if (!why.isBlank()) sp.sendOverlayMessage(Component.literal(why));
            } else {
                voice(Dominion.HELLO);
                Control.view(sp, "", "resident:" + worker.id);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double dist) {
        return false;
    }
}
