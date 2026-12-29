package dev.tork.dominion;

public final class Building {
    public Timber timber = Timber.CLASSIC;
    public Region region;
    public HouseForm form = HouseForm.SQUARE;

    /** Colonies founded before separate fields retain the exact farm they paid for. */
    public boolean originalFarm;

    // Keep an old plan for existing blocks and paid orders. An upgrade can use current materials.
    public Architecture.Edition asBuilt = Architecture.CURRENT, asOrdered = Architecture.CURRENT;
    // Read the two 0.9 flags once. Gson skips nulls on subsequent saves.
    private Boolean original08, order08;

    void restoreEditions(int format) {
        if (format >= 10) return;
        if (tier > 0 && !legacy)
            asBuilt = format < 9 || Boolean.TRUE.equals(original08) ? Architecture.Edition.V08 : Architecture.Edition.V09;
        if (pending() && !legacyOrder)
            asOrdered = format < 9 || Boolean.TRUE.equals(order08) ? Architecture.Edition.V08 : Architecture.Edition.V09;
        original08 = order08 = null;
    }

    public int shaftMouth;
    transient int nextWatch, nextAlarm, nextReport;
    public transient Minework.Layout galleries;

    public int farmhouse, harvestSite, harvestBatch;
    public boolean legacy, legacyOrder, previousLayout, previousOrder;

    public Region district() {
        return region != null ? region : Region.of(timber);
    }

    public void inherit(Building hall, HouseForm selected) {
        timber = hall.timber;
        region = hall.district();
        form = kind == Kind.HOME ? selected : HouseForm.SQUARE;
    }

    boolean cottage() {
        return kind == Kind.HOME && tier == 1 && !legacy && asBuilt != Architecture.Edition.V08;
    }

    public int entranceX() {
        return kind == Kind.HOME && !legacy ? form.entry : 0;
    }

    public int entranceZ() {
        if (kind.rural() || kind == Kind.FARM && !legacy && !originalFarm) return 0;
        if (kind == Kind.ARCHER_TOWER) return 1;
        if (cottage()) return form.front - 1;
        return kind == Kind.HOME && !legacy ? form.front : 3;
    }

    public java.util.List<Architecture.Voxel> existing(int color) {
        return legacy
                ? LegacyLayouts.original(this, tier, color, previousLayout)
                : plan(tier, color);
    }

    public java.util.List<Architecture.Voxel> plan(int level, int color) {
        if (legacyOrder) return LegacyLayouts.original(this, level, color, previousOrder);
        var edition = level == tier && !legacy ? asBuilt : asOrdered;
        var design =
                Architecture.plan(
                        originalFarm && kind == Kind.FARM ? Kind.FIELD : kind,
                        level,
                        turn,
                        closed,
                        color,
                        district(),
                        form,
                        edition);
        return kind == Kind.MINE && shaftMouth > 0 && edition == Architecture.Edition.V08
                ? Minework.opened(this, design)
                : design;
    }

    public Point bin, board;
    transient Point boardSpot;
    transient int boardWorker, boardSince, boardSwing, boardRetry;
    public boolean detailed, prepared, sponsored;
    public java.util.List<Point> cut = new java.util.ArrayList<>(),
            fill = new java.util.ArrayList<>();
    public int cleared, filled;
    public int shelfCount;

    public int remaining() {
        if (sponsored) return 0;
        int n = 0;
        for (var e : need.entrySet())
            n += Math.max(0, e.getValue() - supplied.getOrDefault(e.getKey(), 0));
        return n;
    }

    public void clearWork() {
        cut.clear();
        fill.clear();
        cleared = filled = 0;
        strokes = dismantled = 0;
        enclosed = checked = false;
        enclosure = null;
        fenceChecked = irrigationChecked = shapesChecked = false;
        workAt = null;
        workMate = null;
        assignedBuilder = 0;
        buildDone = buildTotal = buildHeight = 0;
        removals = null;
        buildRate = 0;
        workFraction = 0;
        prepared = false;
        detailed = false;
        sponsored = false;
        need.clear();
        supplied.clear();
    }

    public Point zoneStart, zoneEnd;
    public int tunnel, fieldCursor, nurseryCursor;
    public boolean nativeFirst;
    public boolean export;
    public int lastHarvest, livestock, milkReady, nextCalfFeed;
    public java.util.Map<String, Integer> inventory = new java.util.LinkedHashMap<>();
    public java.util.Map<String, Integer> need = new java.util.LinkedHashMap<>(),
            supplied = new java.util.LinkedHashMap<>();
    public int placed;
    public double workFraction;
    // The following two cursors survive saves. Temporary iterators are rebuilt from the world.
    public int strokes, dismantled;
    public boolean enclosed;
    transient double buildRate;
    transient java.util.ArrayDeque<Point> enclosure;
    transient java.util.ArrayDeque<Architecture.Voxel> removals;
    transient boolean checked, fenceChecked, irrigationChecked, shapesChecked;
    transient net.minecraft.core.BlockPos workAt, workMate;
    transient int assignedBuilder;
    public int buildDone, buildTotal, buildHeight;

    /** Count placed positions, independently of supplies and the order of work. */
    public int constructionPercent() {
        if (!pending()) return tier > 0 ? 100 : 0;
        if (buildTotal < 1) return 0;
        return Math.clamp(
                (int) (100L * buildDone / buildTotal), 0, buildDone < buildTotal ? 99 : 100);
    }

    public java.util.List<Point> fence = new java.util.ArrayList<>();
    public java.util.Set<Integer> manual = new java.util.HashSet<>();
    public int id, turn, tier, target, progress, duration, integrity = 100;
    // Per world position, not per inventory item. A door occupies two positions.
    public int presentBlocks, structureBlocks;

    void measured(int present, int all) {
        if (all <= 0 || present < 0 || present > all)
            throw new IllegalArgumentException("Invalid structure count");
        presentBlocks = present;
        structureBlocks = all;
        // Never allow an upgrade when even one position is missing.
        integrity = (int) (100L * present / all);
    }

    public String percent() {
        if (structureBlocks == 0) return integrity + "%";
        long hundredths = (10000L * presentBlocks + structureBlocks / 2) / structureBlocks;
        long rest = hundredths % 100;
        return hundredths / 100
                + (rest == 0
                        ? ""
                        : "," + (rest < 10 ? "0" : "") + (rest % 10 == 0 ? rest / 10 : rest))
                + "%";
    }

    public String condition() {
        return percent()
                + (structureBlocks == 0 ? "" : "  ·  " + presentBlocks + " из " + structureBlocks);
    }

    public Kind kind;
    public Point origin;
    public boolean closed, repairing;
    public String issue = "";
    public Cargo paid = new Cargo();
    public Operations.DeliveryStage delivery = Operations.DeliveryStage.READY;
    public int carrier;

    public Building() {}

    public Building(int id, Kind kind, Point p, int turn, int tier) {
        this.id = id;
        this.kind = kind;
        this.origin = p;
        this.turn = turn & 3;
        this.tier = this.target = tier;
    }

    public boolean active() {
        return tier > 0 && integrity >= 50;
    }

    public boolean pending() {
        return target != tier || repairing;
    }

    public Point door() {
        return origin.local(turn, entranceX(), 0, kind.depth() + 1);
    }

    public int rx() {
        return kind.sizeX(turn);
    }

    public int rz() {
        return kind.sizeZ(turn);
    }

    public boolean contains(int x, int z) {
        return Math.abs(origin.x() - x) <= rx() && Math.abs(origin.z() - z) <= rz();
    }

    public boolean overlaps(Building b) {
        return Math.abs(origin.x() - b.origin.x()) <= rx() + b.rx()
                && Math.abs(origin.z() - b.origin.z()) <= rz() + b.rz();
    }

    public Cargo nextCost() {
        if (integrity < 100)
            return Cargo.supplies(4, 4, 0)
                    .add(Cargo.build(kind, Math.max(1, tier)).scale((100 - integrity) * .006));
        return Cargo.build(kind, tier + 1);
    }

    public int herdLimit() {
        return 2 + 2 * tier;
    }

    public int fishingRange() {
        return 14 + 4 * tier;
    }

    public int bowRange() {
        return 20 + 4 * tier;
    }

    public int lookoutRange() {
        return bowRange() + 8;
    }

    public int deck() {
        return 5 + tier;
    }

    public String effect() {
        return switch (kind) {
            case HALL -> "Радиус территории · " + (48 + tier * 9) + " м";
            case HOME -> "Жилых мест · " + (2 + tier * 2);
            case MILL -> "Выдели лес и выдай топор лесорубу.";
            case FARM -> "Дай мотыгу и семена. Доп. ферм до " + FarmLinks.capacity(this);
            case FIELD ->
                    farmhouse == 0
                            ? "Привяжи к дому фермера со II уровня."
                            : "Урожай уносят в дом фермера №" + farmhouse;
            case MINE -> Minework.summary(this);
            case SHEEPFOLD, COWSHED, PIGSTY, COOP, RABBITRY ->
                    "Место для работника · 1   Стадо · " + livestock + " / " + herdLimit();
            case FISHERY -> "Поиск берега до " + fishingRange() + " м. Выдай удочку.";
            case ARCHER_TOWER ->
                    "Один лучник · обстрел до "
                            + bowRange()
                            + " м · дозор "
                            + lookoutRange()
                            + " м";
            case STORE -> "Ячеек на складе · " + (54 * (1 + tier)) + "";
            case LAB -> "Научный бонус · +" + (tier - 1) + " каждые 2 с";
            case MARKET -> "Цена продажи · " + (5 + (tier - 1) / 2) + " за 10 шт.";
            case SMITH -> "Плавок за смену · " + tier;
            case TOWER -> "Дальность · " + (13 + tier * 3) + " м";
            case BARRACKS -> "Выдай оружие и броню каждому бойцу.";
            case CLINIC -> "Лечение с врачом · +" + (1 + tier) + " в секунду";
            case ARMORY -> "Партия · " + (tier * 8) + " патронов";
            case REFINERY -> "Базовый выход · " + (tier * 3) + " топлива";
            case POWER -> "Запас хода от угля · " + (24 + tier * 12) + " с";
            case RADAR -> "Предупреждение за " + (130 + tier * 20) + " с";
            case GARAGE, HELIPAD -> "Скорость сборки · ×" + tier;
            case GATE, WALL -> "Снижение урона · " + tier;
            default -> "";
        };
    }

    public String caption() {
        return tier == 0 && kind == Kind.HALL
                ? "Ратуша · основание"
                : kind.title + " " + Tech.ROMAN[Math.max(1, tier)];
    }

    public void start(Cargo cost) {
        paid = cost;
        clearWork();
        repairing = integrity < 100 || legacy;
        asOrdered = repairing && !legacy ? asBuilt : Architecture.CURRENT;
        target = repairing ? tier : tier + 1;
        duration = repairing ? 12 : kind.seconds(target);
        placed = 0;
        progress = 0;
        workFraction = 0;
        manual.clear();
        issue = "";
    }

    public void completeAfterCancellation() {
        asOrdered = Architecture.CURRENT;
        legacyOrder = false;
        previousOrder = false;
        target = tier;
        progress = duration = placed = 0;
        workFraction = 0;
        manual.clear();
        repairing = false;
        paid = new Cargo();
        clearWork();
        delivery = Operations.DeliveryStage.READY;
        carrier = 0;
        issue = "";
    }

    public void complete() {
        asBuilt = asOrdered;
        asOrdered = Architecture.CURRENT;
        galleries = null;
        legacy = legacyOrder;
        previousLayout = previousOrder;
        previousOrder = false;
        legacyOrder = false;
        tier = target;
        repairing = false;
        integrity = 100;
        presentBlocks = structureBlocks = 0;
        placed = progress = duration = 0;
        issue = "";
        paid = new Cargo();
        clearWork();
        delivery = Operations.DeliveryStage.READY;
        carrier = 0;
    }
}
