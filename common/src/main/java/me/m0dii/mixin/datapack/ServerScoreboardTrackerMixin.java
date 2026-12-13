package me.m0dii.mixin.datapack;

import me.m0dii.modules.datapack.ScoreTracker;
import net.minecraft.server.ServerScoreboard;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Score;
import net.minecraft.world.scores.ScoreHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerScoreboard.class)
public abstract class ServerScoreboardTrackerMixin {
    @Inject(method = "onScoreChanged", at = @At("HEAD"))
    private void m0dev$scoreChanged(ScoreHolder owner, Objective objective, Score score, CallbackInfo ci) {
        ScoreTracker.scoreChanged(owner, objective, score.value());
    }

    @Inject(method = "onPlayerScoreRemoved", at = @At("HEAD"))
    private void m0dev$scoreRemoved(ScoreHolder player, Objective objective, CallbackInfo ci) {
        ScoreTracker.scoreRemoved(player, objective);
    }

    @Inject(method = "onPlayerRemoved", at = @At("HEAD"))
    private void m0dev$holderRemoved(ScoreHolder player, CallbackInfo ci) {
        ScoreTracker.holderRemoved(player);
    }

    @Inject(method = "onObjectiveAdded", at = @At("HEAD"))
    private void m0dev$objectiveAdded(Objective objective, CallbackInfo ci) {
        ScoreTracker.objectiveAdded(objective);
    }

    @Inject(method = "onObjectiveRemoved", at = @At("HEAD"))
    private void m0dev$objectiveRemoved(Objective objective, CallbackInfo ci) {
        ScoreTracker.objectiveRemoved(objective);
    }
}
