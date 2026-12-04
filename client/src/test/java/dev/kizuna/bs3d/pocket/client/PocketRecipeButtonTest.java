package dev.kizuna.bs3d.pocket.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** E 页按图集认配方书按钮：别的模组多加了图片按钮、或者拿掉了配方书按钮，都不能让客户端崩溃。 */
class PocketRecipeButtonTest {
    private static final String RECIPE = "recipe_book";

    @Test
    void recipeButtonIsFoundAmongOtherModsImageButtons() {
        var buttons = List.of("other_mod_left", RECIPE, "other_mod_right");
        assertEquals(Optional.of(RECIPE), PocketPage.recipeButton(buttons, RECIPE::equals));
    }

    @Test
    void missingRecipeButtonIsEmptyInsteadOfThrowing() {
        var buttons = List.of("other_mod_left", "other_mod_right");
        assertTrue(PocketPage.recipeButton(buttons, RECIPE::equals).isEmpty());
    }
}
