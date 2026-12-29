package dev.tork.stacks;

import net.fabricmc.loader.api.FabricLoader;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** Avoid resolving optional targets on clients and servers without Lithium. */
public final class StackCompatibility implements IMixinConfigPlugin {
    private static final String LITHIUM_TARGET =
            "net/caffeinemc/mods/lithium/common/entity/item/ItemEntityLazyIterationConsumer.class";

    @Override
    public List<String> getMixins() {
        boolean hasMergePredictor =
                FabricLoader.getInstance()
                        .getModContainer("lithium")
                        .flatMap(mod -> mod.findPath(LITHIUM_TARGET))
                        .isPresent();
        return hasMergePredictor ? List.of("LithiumMergeMixin") : List.of();
    }

    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        return true;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public void onLoad(String packageName) {}

    @Override
    public void acceptTargets(Set<String> mine, Set<String> others) {}

    @Override
    public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}

    @Override
    public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
