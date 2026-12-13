package me.m0dii.mixin.datapack;

import me.m0dii.modules.datapack.FunctionProbe;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.execution.ExecutionContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Commands.class)
public abstract class CommandsContextEndMixin {
    @Shadow
    private static ThreadLocal<ExecutionContext<CommandSourceStack>> CURRENT_EXECUTION_CONTEXT;

    /** When the outermost batch of commands finishes, the last function line is no longer running. */
    @Inject(method = "executeCommandInContext", at = @At("RETURN"))
    private static void m0dev$contextEnd(CommandSourceStack source, java.util.function.Consumer<?> config, CallbackInfo ci) {
        if (CURRENT_EXECUTION_CONTEXT.get() == null) {
            FunctionProbe.clearCurrent();
        }
    }
}
