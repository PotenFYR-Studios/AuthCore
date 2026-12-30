package in.potenfyr.authcore.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.permissions.PermissionProviderCheck;

/** Test the private 26.4 tree before conversion to Minecraft's shared parser. */
public final class NativeCommandTreeTest {
  public static void main(String[] args) {
    var parent = new AtomicBoolean(true);
    var child = new AtomicBoolean();
    var root = LiteralArgumentBuilder.<CommandSourceStack>literal("admin")
        .requires(CommandTree.require(source -> parent.get()))
        .then(LiteralArgumentBuilder.<CommandSourceStack>literal("info")
            .requires(CommandTree.require(source -> child.get())).executes(context -> 1))
        .build();
    CommandTree.pruneUnusable(root);
    CommandTree.pruneUnusable(root);
    if (!(root.getRequirement() instanceof PermissionProviderCheck<?>))
      throw new AssertionError("Missing native predicate");
    var allowed = CommandTree.sourceRule(root);
    if (allowed.test(null)) throw new AssertionError("Dead-end branch was usable");
    child.set(true);
    if (!allowed.test(null)) throw new AssertionError("Usable child was hidden");
    parent.set(false);
    if (allowed.test(null)) throw new AssertionError("Parent permission was lost");
    System.out.println("NativeCommandTreeTest passed");
  }
}
