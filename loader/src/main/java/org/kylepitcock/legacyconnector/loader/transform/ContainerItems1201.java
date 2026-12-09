package org.kylepitcock.legacyconnector.loader.transform;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

/**
 * 1.20.2 moved the container contents onto {@code BaseContainerBlockEntity.getItems()/setItems(NonNullList)} (the
 * component-based item transfer); 1.20.1 block entities kept their own item list and only implemented the
 * {@code Container} accessors. A legacy subclass is therefore missing the abstract methods and the first
 * {@code BlockItem.place} with container components throws {@code AbstractMethodError}. For every translated class
 * under that base without the two methods, generate the bridge: {@code getItems()} answers the live view
 * {@link org.kylepitcock.legacyconnector.v1_20_1.migrate.LegacyContainerItems}, {@code setItems} copies into the
 * class's own {@code setItem}.
 */
final class ContainerItems1201 {
    private static final String BASE = "net/minecraft/world/level/block/entity/BaseContainerBlockEntity";
    private static final String NONNULL = "net/minecraft/core/NonNullList";
    private static final String CONTAINER = "net/minecraft/world/Container";
    private static final String HELPER = "org/kylepitcock/legacyconnector/v1_20_1/migrate/LegacyContainerItems";
    private static final String GET_DESC = "()L" + NONNULL + ";";
    private static final String SET_DESC = "(L" + NONNULL + ";)V";

    private ContainerItems1201() {}

    static int apply(List<ClassNode> nodes, Mc1201Hierarchy hierarchy) {
        Map<String, String> superOf = new HashMap<>();
        for (ClassNode node : nodes) superOf.put(node.name, node.superName);
        int changed = 0;
        for (ClassNode node : nodes) {
            if (node.name.startsWith("net/minecraft/") || node.name.startsWith("net/neoforged/neoforge/")) continue;
            if (!extendsBase(node.superName, superOf, hierarchy)) continue;
            boolean get = has(node, "getItems", GET_DESC);
            boolean set = has(node, "setItems", SET_DESC);
            if (get && set) continue;
            if (!get) node.methods.add(getItems());
            if (!set) node.methods.add(setItems());
            changed++;
        }
        return changed;
    }

    private static boolean extendsBase(String owner, Map<String, String> superOf, Mc1201Hierarchy hierarchy) {
        Set<String> seen = new HashSet<>();
        for (String at = owner; at != null && seen.add(at); ) {
            if (at.equals(BASE)) return true;
            if (at.equals("java/lang/Object")) return false;
            if (McMembers1201.get(at) != null) return hierarchy.isSubclassOf(at, BASE);
            at = superOf.get(at);
        }
        return false;
    }

    private static boolean has(ClassNode node, String name, String desc) {
        for (MethodNode m : node.methods) if (m.name.equals(name) && m.desc.equals(desc)) return true;
        return false;
    }

    private static MethodNode getItems() {
        MethodNode m = new MethodNode(Opcodes.ACC_PROTECTED, "getItems", GET_DESC, null, null);
        m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        m.instructions.add(new TypeInsnNode(Opcodes.NEW, HELPER));
        m.instructions.add(new InsnNode(Opcodes.DUP));
        m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        m.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, HELPER, "<init>", "(L" + CONTAINER + ";)V", false));
        m.instructions.add(new InsnNode(Opcodes.ARETURN));
        return m;
    }

    private static MethodNode setItems() {
        MethodNode m = new MethodNode(Opcodes.ACC_PROTECTED, "setItems", SET_DESC, null, null);
        m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 0));
        m.instructions.add(new VarInsnNode(Opcodes.ALOAD, 1));
        m.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HELPER, "copyInto", "(L" + CONTAINER + ";Ljava/util/List;)V", false));
        m.instructions.add(new InsnNode(Opcodes.RETURN));
        return m;
    }
}
