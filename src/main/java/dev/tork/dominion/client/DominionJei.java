package dev.tork.dominion.client;

import dev.tork.dominion.*;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/**
 * Optional. JEI discovers this class through its Fabric entry point. No JEI classes are referenced
 * from the common loader, the server, or the normal client entry point.
 */
@JeiPlugin
public final class DominionJei implements IModPlugin {
    private static final int COLUMNS = 8, PER_PAGE = COLUMNS * 4;
    private static final IRecipeType<Sheet> TYPE =
            IRecipeType.create(Dominion.id("architecture"), Sheet.class);

    record Style(Region region, int colour, boolean traditional) {
        Timber timber() {
            return region.wood;
        }

        static Style get() {
            var c = DominionClient.viewedCity();
            return c == null
                    ? new Style(Region.PLAINS, 0, DominionClient.traditional())
                    : new Style(c.hall().district(), c.color, DominionClient.traditional());
        }
    }

    record Line(String id, int count) {}

    record Sheet(
            Style style,
            Kind kind,
            HouseForm form,
            int tier,
            int page,
            int pages,
            int total,
            List<Line> lines) {}

    private final Map<Style, List<Sheet>> known = new HashMap<>();
    private Style current;
    private IJeiRuntime runtime;
    private boolean hiddenModern;

    static List<Sheet> build(Style style) {
        var result = new ArrayList<Sheet>();
        for (var kind : Dominion.DRAWINGS.keySet()) {
            if (style.traditional && kind.modern()) continue;
            for (var form : HouseForm.values()) {
                if (kind != Kind.HOME && form != HouseForm.SQUARE) continue;
                for (int tier = 1; tier <= 5; tier++) {
                    var plan =
                            Architecture.plan(
                                    kind, tier, 0, false, style.colour, style.region, form);
                    var rows =
                            Materials.list(plan).entrySet().stream()
                                    .map(e -> new Line(e.getKey(), e.getValue()))
                                    .sorted(
                                            Comparator.comparingInt(Line::count)
                                                    .reversed()
                                                    .thenComparing(Line::id))
                                    .toList();
                    int total = rows.stream().mapToInt(Line::count).sum();
                    int pages = (rows.size() + PER_PAGE - 1) / PER_PAGE;
                    for (int page = 0; page < pages; page++) {
                        int start = page * PER_PAGE;
                        result.add(
                                new Sheet(
                                        style,
                                        kind,
                                        form,
                                        tier,
                                        page,
                                        pages,
                                        total,
                                        List.copyOf(
                                                rows.subList(
                                                        start,
                                                        Math.min(rows.size(), start + PER_PAGE)))));
                    }
                }
            }
        }
        return List.copyOf(result);
    }

    @Override
    public Identifier getPluginUid() {
        return Dominion.id("blueprints");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        var icon =
                registration
                        .getJeiHelpers()
                        .getGuiHelper()
                        .createDrawableItemLike(Dominion.DRAWINGS.get(Kind.HALL));
        registration.addRecipeCategories(new Catalogue(icon));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addCraftingStation(TYPE, Dominion.SHELF_ITEM, Dominion.LEDGER);
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        known.clear();
        current = Style.get();
        registration.addRecipes(TYPE, known.computeIfAbsent(current, DominionJei::build));
        registration.addItemStackInfo(
                new ItemStack(Dominion.SHELF_ITEM),
                Component.translatable("iron_dominion.jei.shelf"));
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime live) {
        runtime = live;
        hiddenModern = false;
        DominionClient.refreshCatalogue = this::refresh;
        refresh();
    }

    @Override
    public void onRuntimeUnavailable() {
        runtime = null;
        DominionClient.refreshCatalogue = () -> {};
        known.clear();
    }

    private void refresh() {
        var next = Style.get();
        if (runtime == null || current == null) return;
        if (hiddenModern != next.traditional()) {
            var ingredients = runtime.getIngredientManager();
            var items = CreativeCatalogue.modernStacks();
            if (next.traditional())
                ingredients.removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, items);
            else ingredients.addIngredientsAtRuntime(VanillaTypes.ITEM_STACK, items);
            hiddenModern = next.traditional();
        }
        if (current.equals(next)) return;
        var manager = runtime.getRecipeManager();
        var old = known.get(current);
        if (known.containsKey(next)) manager.unhideRecipes(TYPE, known.get(next));
        else manager.addRecipes(TYPE, known.computeIfAbsent(next, DominionJei::build));
        if (old != null) manager.hideRecipes(TYPE, old);
        current = next;
    }

    private record Catalogue(IDrawable icon) implements IRecipeCategory<Sheet> {
        @Override
        public IRecipeType<Sheet> getRecipeType() {
            return TYPE;
        }

        @Override
        public Component getTitle() {
            return Component.translatable("iron_dominion.jei.title");
        }

        @Override
        public int getWidth() {
            return 172;
        }

        @Override
        public int getHeight() {
            return 132;
        }

        @Override
        public IDrawable getIcon() {
            return icon;
        }

        @Override
        public Identifier getIdentifier(Sheet sheet) {
            return Dominion.id(
                    "architect/"
                            + Blueprints.path(sheet.kind)
                            + "/"
                            + sheet.tier
                            + "_"
                            + sheet.page
                            + "_"
                            + sheet.style.colour
                            + "_"
                            + sheet.form.ordinal()
                            + "_"
                            + sheet.style.region.name().toLowerCase(Locale.ROOT)
                            + (sheet.style.traditional ? "_old" : ""));
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder b, Sheet sheet, IFocusGroup focus) {
            b.addOutputSlot(6, 6).setOutputSlotBackground().add(Dominion.DRAWINGS.get(sheet.kind));
            for (int i = 0; i < sheet.lines.size(); i++) {
                var line = sheet.lines.get(i);
                b.addInputSlot(4 + i % COLUMNS * 21, 34 + i / COLUMNS * 21)
                        .setStandardSlotBackground()
                        .addRichTooltipCallback(
                                (slot, tip) ->
                                        tip.add(
                                                Component.translatable(
                                                        "iron_dominion.jei.count", line.count)))
                        .add(Materials.item(line.id));
            }
        }

        @Override
        public void draw(
                Sheet sheet,
                IRecipeSlotsView slots,
                GuiGraphicsExtractor g,
                double mouseX,
                double mouseY) {
            var font = Minecraft.getInstance().font;
            String name =
                    (sheet.kind == Kind.HOME ? "Дом · " + sheet.form.title : sheet.kind.title)
                            + "  "
                            + Tech.ROMAN[sheet.tier];
            String material =
                    sheet.style.region.style.title
                            + "  ·  "
                            + sheet.kind.size()
                            + "  ·  "
                            + sheet.total
                            + " шт.";
            g.text(font, font.plainSubstrByWidth(name, 141), 29, 4, 0xff293a51, false);
            g.text(font, font.plainSubstrByWidth(material, 141), 29, 16, 0xff574831, false);
            for (int i = 0; i < sheet.lines.size(); i++) {
                var line = sheet.lines.get(i);
                int x = 4 + i % COLUMNS * 21, y = 34 + i / COLUMNS * 21;
                String count = "" + line.count;
                int right = x + 17, bottom = y + 17;
                g.pose().pushMatrix().translate(right, bottom).scale(.78f);
                int left = -font.width(count);
                g.fill(left - 1, -9, 1, 1, 0xe9182a3c);
                g.text(font, count, left, -8, 0xfffefaf0, false);
                g.pose().popMatrix();
            }
            String label =
                    sheet.pages == 1
                            ? "Полный состав"
                            : "Лист " + (sheet.page + 1) + " / " + sheet.pages;
            g.text(
                    font,
                    font.plainSubstrByWidth(
                            label + "  ·  " + CityColor.at(sheet.style.colour).title, 167),
                    3,
                    120,
                    0xff37465a,
                    false);
        }
    }
}
