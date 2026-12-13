package me.m0dii.mixin.datapack;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import me.m0dii.modules.datapack.FunctionProbe;
import net.minecraft.commands.ExecutionCommandSource;
import net.minecraft.commands.execution.UnboundEntryAction;
import net.minecraft.commands.execution.tasks.CallFunction;
import net.minecraft.commands.functions.InstantiatedFunction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(CallFunction.class)
public abstract class CallFunctionProbeMixin<T extends ExecutionCommandSource<T>> {
    @Shadow
    @Final
    private InstantiatedFunction<T> function;

    @ModifyExpressionValue(method = "execute", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/commands/functions/InstantiatedFunction;entries()Ljava/util/List;", ordinal = 0))
    private List<UnboundEntryAction<T>> m0dev$probe(List<UnboundEntryAction<T>> entries) {
        return FunctionProbe.wanted() ? FunctionProbe.wrap(this.function.id(), entries) : entries;
    }
}
