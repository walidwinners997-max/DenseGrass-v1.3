package com.lembanss.densegrass.mixin;

import com.lembanss.densegrass.config.DenseGrassConfig;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.Blocks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractBlock.AbstractBlockState.class)
public abstract class AbstractBlockStateMixin {
    @Shadow public abstract Block getBlock();

    @Inject(method = "getRenderType", at = @At("HEAD"), cancellable = true)
    private void hideVanillaGrassRender(CallbackInfoReturnable<BlockRenderType> cir) {
        DenseGrassConfig cfg = DenseGrassConfig.get();
        if (!cfg.enabled || !cfg.replaceVanillaGrass) return;
        Block b = this.getBlock();
        if (b == Blocks.SHORT_GRASS || b == Blocks.TALL_GRASS || b == Blocks.FERN || b == Blocks.LARGE_FERN) {
            cir.setReturnValue(BlockRenderType.INVISIBLE);
        }
    }
}
