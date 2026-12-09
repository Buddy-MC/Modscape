package org.kylepitcock.legacyconnector.loader.transform;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * A 1.20.1 mod class that overrides a method which 1.21.1 made {@code final} cannot be defined ("class ... overrides
 * final method ..."): the JVM rejects the class before any code runs. Such an override was legal in 1.20.1, so the
 * translation removes the modifier with an access transformer line on the declaring game class instead of dropping the
 * mod's method. Finality is read from {@code mc-final.index.gz}; a superclass of the jar itself is walked through the
 * jar's classes and the hierarchy of its first game ancestor.
 */
final class FinalOverrides1201 {
    private FinalOverrides1201() {}

    static Set<String> lines(List<ClassNode> nodes, Mc1201Hierarchy h) {
        Map<String, ClassNode> byName = new HashMap<>();
        for (ClassNode node : nodes) byName.put(node.name, node);
        Set<String> out = new LinkedHashSet<>();
        for (ClassNode node : nodes) {
            if (node.name.startsWith("net/minecraft/") || node.name.startsWith("net/neoforged/neoforge/")) continue;
            for (MethodNode m : node.methods) {
                if ((m.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) != 0 || m.name.startsWith("<")) continue;
                String declaring = declaringFinal(node.superName, m.name + m.desc, h, byName, new HashSet<>());
                if (declaring != null) out.add("public-f " + declaring.replace('/', '.') + " " + m.name + m.desc);
            }
        }
        return out;
    }

    private static String declaringFinal(String owner, String key, Mc1201Hierarchy h, Map<String, ClassNode> byName, Set<String> seen) {
        if (owner == null || owner.startsWith("java/") || !seen.add(owner)) return null;
        if (McMembers1201.get(owner) != null) {
            Set<String> finals = McMembers1201.finalMethods(owner);
            if (finals != null && finals.contains(key)) return owner;
            for (String s : h.supers(owner)) {
                String r = declaringFinal(s, key, h, byName, seen);
                if (r != null) return r;
            }
            return null;
        }
        // a superclass of the jar itself: the game class above it is what the JVM checks against
        ClassNode sup = byName.get(owner);
        return sup == null ? null : declaringFinal(sup.superName, key, h, byName, seen);
    }
}
