package dev.kizuna.bs3d.pocket.client.mixin;

import net.minecraft.client.gui.components.ImageButton;
import net.minecraft.client.gui.components.WidgetSprites;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 读图片按钮的图集，E 页据此认出配方书按钮。 */
@Mixin(ImageButton.class)
public interface ImageButtonAccess {
    @Accessor("sprites")
    WidgetSprites bs3dPocket$sprites();
}
