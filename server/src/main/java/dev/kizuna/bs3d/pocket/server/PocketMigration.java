package dev.kizuna.bs3d.pocket.server;

import dev.kizuna.backpack3d.server.InventoryAccess;
import dev.kizuna.bs3d.pocket.api.PocketSlots;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.io.IOException;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** 从旧存档或外部写入收回不可用槽位，最终剩余物品进入真实世界。 */
public final class PocketMigration {
    public static final String OVERFLOW_KEY = "bs3d_pocket.overflow";
    private static final Logger LOGGER = LoggerFactory.getLogger("bs3d_pocket");

    private PocketMigration() {
        // 整理由服务器主线程执行，不保存跨 tick 的物品副本。
    }

    public static void clean(ServerPlayer player) {
        // 死亡掉落由原版完成；旁观者无法拾取脚边物品，切回其他模式后再整理。
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        var inventory = player.getInventory();
        int moved = 0;
        int dropped = 0;
        for (int slot = PocketSlots.AVAILABLE_SLOTS; slot < PocketSlots.VANILLA_MAIN_SLOTS; slot++) {
            if (inventory.getItem(slot).isEmpty()) {
                continue;
            }
            ItemStack stack = inventory.removeItemNoUpdate(slot);
            moved += stack.getCount();
            dropped += relocate(player, stack);
        }
        if (moved == 0) {
            return;
        }
        inventory.setChanged();
        player.inventoryMenu.broadcastChanges();
        player.containerMenu.broadcastChanges();
        if (dropped > 0) {
            player.sendOverlayMessage(Component.translatable(OVERFLOW_KEY));
        }
        LOGGER.info("整理玩家 {} 的旧背包槽：迁出 {} 件，掉落 {} 件", player.getStringUUID(), moved, dropped);
    }

    private static int relocate(ServerPlayer player, ItemStack stack) {
        // 依次放入口袋、随身容器，剩余数量掉在脚边并返回。
        fillPockets(player.getInventory(), stack);
        if (stack.isEmpty() || storeCarried(player, stack)) {
            return 0;
        }
        int dropped = stack.getCount();
        player.drop(stack, true /* randomly */, false /* thrownFromHand */);
        return dropped;
    }

    static void fillPockets(Inventory inventory, ItemStack stack) {
        // 逐格并入同类栈、再占空格，放不下的留在 stack 里。不用原版 add：创造模式下它只放进一部分时
        // 会把剩下的直接清零，迁出的物品就凭空少了。
        while (!stack.isEmpty()) {
            int slot = inventory.getSlotWithRemainingSpace(stack);
            if (slot >= 0) {
                ItemStack target = inventory.getItem(slot);
                int room = target.getMaxStackSize() - target.getCount();
                target.grow(stack.split(room).getCount());
                continue;
            }
            slot = inventory.getFreeSlot();
            if (slot < 0) {
                return;
            }
            inventory.setItem(slot, stack.split(stack.getMaxStackSize()));
        }
    }

    private static boolean storeCarried(ServerPlayer player, ItemStack stack) {
        // 复用 BS3D 容量与嵌套验证；BS3D 只改内存、随原版保存落盘，不再每个栈写一次文件。失败时物品仍在手中，随后安全掉落。
        try {
            return InventoryAccess.tryStoreCarried(player, stack);
        } catch (IOException failure) {
            LOGGER.error("口袋溢出物品无法存入随身容器", failure);
            return false;
        }
    }
}
