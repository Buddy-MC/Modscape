package org.kylepitcock.legacyconnector.loader.transform;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.kylepitcock.legacyconnector.loader.transform.mixin1201.InjectionRepair;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * Mixins of a Forge 1.20.1 mod, made to survive Minecraft 1.21.1 (milestone 2). A 1.20.1 mixin that cannot apply must never abort the launch (Mixin
 * aborts on a required config, and on an injector whose {@code require} is not met whatever the config says), so the translator:
 * <ul>
 *   <li>moves the names inside annotation strings (the refmap is gone): SRG names to Mojang names, class and member renames of {@code mc-classes.tsv} and
 *       {@code mc-members.tsv} in {@code method}, {@code targets} and {@code @At(target)};</li>
 *   <li>drops the {@code require} of every injector (a miss then injects nothing instead of throwing {@code InjectionError});</li>
 *   <li>drops mixin classes whose targets are all Minecraft/NeoForge classes that do not exist in 1.21.1 (or Forge classes that have no equivalent) from
 *       the config, noting each one;</li>
 *   <li>marks the config {@code required: false} with {@code defaultRequire: 0} and no refmap, so an invalid mixin (missing shadow member, bad accessor) is
 *       logged and skipped.</li>
 * </ul>
 */
final class Mixin1201 {
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String LOCAL_CAPTURE = "Lorg/spongepowered/asm/mixin/injection/callback/LocalCapture;";
    private static final Pattern MEMBER = Pattern.compile("^(L[^;]+;)?([^(:\\s]*)(\\(.*|:.*)?$");

    /** Totals for the report line. */
    static final class Stats {
        int mixinClasses;
        int stringsMoved;
        int adapters;
        int requireRemoved;
        int localsRelaxed;
        final List<String> dropped = new ArrayList<>();
        /** internal names of mixin classes dropped from their configs */
        final Set<String> droppedClasses = new HashSet<>();
        /** the target proof and handler re-signing of {@link InjectionRepair} */
        final InjectionRepair.Counts repair = new InjectionRepair.Counts();
        /** stood-in static accessors: "owner.name+desc" of the mixin interface method to the MiscCompat helper that replaces its call sites */
        final Map<String, String> standIns = new java.util.HashMap<>();
        /** stood-in instance accessors: "owner.name+desc" of the interface method to the Round6Compat helper taking the instance */
        final Map<String, String> instanceStandIns = new java.util.HashMap<>();
        /** member renames applied from the tables (the "renamed" class of the proof) */
        int membersRenamed;
        int shadowsRetargeted;
        int unusedShadowsRemoved;
        /** old descriptors from the jar's refmaps (mixin class to annotation string to descriptor), set by the transformer before the classes are processed */
        Map<String, Map<String, String>> refmaps = Map.of();

        /**
         * What the proof dropped, for the run-time degraded summary: line 1 the one-line summary (counts and the first targets), then one line per dropped
         * injection / injection point / mixin class. Null when nothing was dropped.
         */
        String droppedSummary() {
            int n = repair.dropped + repair.atDropped + dropped.size();
            if (n == 0) return null;
            List<String> first = new ArrayList<>();
            for (String d : repair.droppedTargets) {
                String t = d.split("	", -1)[1];
                if (!first.contains(t) && first.size() < 3) first.add(t);
            }
            StringBuilder sb = new StringBuilder();
            sb.append(repair.dropped).append(" mixin injection(s), ").append(repair.atDropped).append(" injection point(s) and ").append(dropped.size())
                    .append(" mixin class(es) were dropped at translation (their 1.20.1 target no longer exists or changed shape in 1.21.1); that part of the mod does nothing");
            if (!first.isEmpty()) sb.append(", e.g. ").append(String.join(", ", first));
            sb.append((char) 10);
            for (String d : repair.droppedTargets) sb.append(d.replace((char) 9, (char) 32)).append((char) 10);
            for (String d : dropped) sb.append("class ").append(d).append((char) 10);
            return sb.toString();
        }

        String summary() {
            return mixinClasses + " mixin class(es), " + stringsMoved + " annotation name(s) moved to 1.21.1, " + requireRemoved + " injector requirement(s) relaxed, " + localsRelaxed + " local capture(s) set to FAILSOFT (a vanilla method whose locals changed skips that injection with a Mixin warning naming the mod's mixin), " + dropped.size()
                    + " mixin(s) dropped (target missing in 1.21.1); target proof: " + repair.summary() + ", " + membersRenamed + " member name(s) renamed, " + shadowsRetargeted + " inherited @Shadow member(s) retargeted to the declaring superclass, " + unusedShadowsRemoved + " @Shadow member(s) 1.21.1 lacks removed (unused, or with the injectors that used them)";
        }
    }

    private Mixin1201() {}

    static boolean isMixin(ClassNode node) {
        return find(node.invisibleAnnotations, MIXIN) != null || find(node.visibleAnnotations, MIXIN) != null;
    }

    private static AnnotationNode find(List<AnnotationNode> list, String desc) {
        if (list != null) for (AnnotationNode a : list) if (desc.equals(a.desc)) return a;
        return null;
    }

    /** Fixes the annotations of one class (already renamed to Mojang class names); records it in {@code st} when it must be dropped from its config. */
    static int apply(ClassNode node, Map<String, String> srg, Mc1201Hierarchy h, Mc1201Tables t, Stats st) {
        AnnotationNode mixin = find(node.invisibleAnnotations, MIXIN);
        if (mixin == null) mixin = find(node.visibleAnnotations, MIXIN);
        if (mixin == null) return 0;
        st.mixinClasses++;
        List<String> targets = targets(mixin);
        Ctx ctx = new Ctx(srg, t, targets, st);
        // the refmap's 1.20.1 descriptors of the selectors, read before the strings are rewritten
        java.util.Map<AnnotationNode, List<String>> hints = InjectionRepair.refmapHints(node, st.refmaps.get(node.name), d -> mapDescriptor(d, t));
        // class level: string targets
        fixAnnotation(mixin, ctx);
        targets = targets(mixin);
        for (MethodNode m : node.methods) {
            fixAll(m.invisibleAnnotations, ctx);
            fixAll(m.visibleAnnotations, ctx);
        }
        for (FieldNode f : node.fields) {
            fixAll(f.invisibleAnnotations, ctx);
            fixAll(f.visibleAnnotations, ctx);
        }
        for (MethodNode m : node.methods) defineSynchedDataHandler(m);
        // chat injections whose 1.21.1 target dropped or added parameters keep their original handler behind an adapter (ChatMixin1201)
        if (targets.size() == 1) st.stringsMoved += ChatMixin1201.apply(node, targets.get(0));
        if (targets.size() == 1) {
            boolean stoodIn = false;
            for (MethodNode m : node.methods) stoodIn |= standInRemovedStaticMember(m, targets.get(0), node.name, h, st);
            // nothing left for Mixin to do in an interface that only held such accessors: leave it a plain interface (static helpers), out of the config
            if (stoodIn && node.methods.stream().allMatch(m -> (m.access & (org.objectweb.asm.Opcodes.ACC_ABSTRACT)) == 0 && (m.invisibleAnnotations == null || m.invisibleAnnotations.isEmpty()) && (m.visibleAnnotations == null || m.visibleAnnotations.isEmpty()))) {
                st.droppedClasses.add(node.name);
                // a plain interface from here on: Mixin refuses a class that still carries @Mixin but is in no config ("is invalid")
                if (node.invisibleAnnotations != null) node.invisibleAnnotations.removeIf(a -> MIXIN.equals(a.desc));
                if (node.visibleAnnotations != null) node.visibleAnnotations.removeIf(a -> MIXIN.equals(a.desc));
                return 1;
            }
        }
        if (targets.size() == 1 && (node.access & org.objectweb.asm.Opcodes.ACC_INTERFACE) != 0) {
            boolean instanceStoodIn = false;
            List<MethodNode> stoodIn = new ArrayList<>();
            for (MethodNode m : node.methods) if (standInRemovedInstanceAccessor(m, targets.get(0), node.name, h, st)) stoodIn.add(m);
            for (MethodNode m : node.methods) if (neutralizeMissingInvoker(m, targets.get(0), h)) stoodIn.add(m);
            instanceStoodIn = !stoodIn.isEmpty();
            // the stood-in method must leave the interface: an abstract method without @Accessor makes Mixin treat the rest as a plain interface mixin, which cannot target a class
            if (instanceStoodIn) node.methods.removeAll(stoodIn);
            // an accessor interface left without annotations has nothing to apply: a plain interface out of the config (the call sites go to the helper)
            if (instanceStoodIn && node.methods.stream().allMatch(m -> (m.invisibleAnnotations == null || m.invisibleAnnotations.isEmpty()) && (m.visibleAnnotations == null || m.visibleAnnotations.isEmpty()))) {
                st.droppedClasses.add(node.name);
                if (node.invisibleAnnotations != null) node.invisibleAnnotations.removeIf(a -> MIXIN.equals(a.desc));
                if (node.visibleAnnotations != null) node.visibleAnnotations.removeIf(a -> MIXIN.equals(a.desc));
                return 1;
            }
        }
        st.shadowsRetargeted += retargetInheritedShadowFields(node, targets, h);
        st.shadowsRetargeted += retargetInheritedShadowMethods(node, targets, h);
        st.unusedShadowsRemoved += removeUnusedMissingShadows(node, targets, h, st.repair.notes);
        st.repair.dropped += (int) st.repair.notes.stream().filter(n -> n.startsWith("Mixin " + node.name + ": injector ")).count();
        removeMissingShadowDeadCode(node, targets, h, st);
        String shadow = missingShadow(node, targets, h);
        if (shadow != null) {
            st.dropped.add(node.name + " (@Shadow " + shadow + " does not exist in " + targets.get(0) + ")");
            st.droppedClasses.add(node.name);
            return 0;
        }
        // a mixin whose targets are all gone from 1.21.1 cannot apply
        if (!targets.isEmpty()) {
            boolean anyPresent = false;
            String missing = null;
            for (String target : targets) {
                if (isMissing(target, h)) missing = target;
                else anyPresent = true;
            }
            if (!anyPresent && missing != null) {
                st.dropped.add(node.name + " (target " + missing + ")");
                st.droppedClasses.add(node.name);
                return 0;
            }
        }
        // A mixin that extends a 1.20.1 API base class of the layer (Forge's CapabilityProvider): the base is not in the 1.21.1 target's hierarchy, and
        // Mixin refuses the whole mixin ("Super class ... was not found in the hierarchy"), losing the interface it adds (EndingLibrary's ExtraEntity).
        dropShimSuperclass(node, st);
        // 1.20.1 keyed player renderers by skin name strings; 1.21.1 by PlayerSkin.Model, and a foreign key makes every consumer of the map fail.
        neutralizeCustomSkinRenderers(node, targets, st);
        // target proof: every injector against the 1.21.1 classes; added parameters re-signed, gone or unrepairable injections removed one by one
        int before = st.repair.handlersChanged;
        InjectionRepair.run(node, targets, new McHostIndex1201(h), hints, st.repair);
        return st.repair.handlersChanged - before;
    }

    /**
     * Static members of Minecraft 1.20.1 that 1.21.1 removed or reshaped, which a mod reaches through a static mixin accessor/invoker, and the {@code MiscCompat}
     * helper that stands in for them (owner.name to method; a field's helper takes no arguments, a method's has the invoker's own descriptor).
     */
    private static final Map<String, String> REMOVED_STATIC_MEMBERS = Map.of(
            "net/minecraft/advancements/CriteriaTriggers.CRITERIA", "criteriaTriggerMap",
            "net/minecraft/advancements/CriteriaTriggers.register", "registerTrigger",
            "net/minecraft/world/level/levelgen/structure/pools/JigsawPlacement.addPieces", "jigsawAddPieces");

    /** Instance fields of Minecraft 1.20.1 that 1.21.1 removed, read by a mixin accessor interface: "owner.field" to the {@code Round6Compat} helper (takes the instance). */
    private static final Map<String, String> REMOVED_INSTANCE_FIELDS = Map.of(
            "net/minecraft/server/level/WorldGenRegion.structureManager", "worldGenRegionStructureManager",
            "net/minecraft/server/level/WorldGenRegion.cache", "worldGenRegionCache",
            "net/minecraft/client/renderer/ShaderInstance.blend", "shaderInstanceBlend",
            "com/mojang/blaze3d/vertex/VertexFormat.offsets", "vertexFormatOffsets");

    /**
     * An abstract {@code @Accessor getX()} of a field in {@link #REMOVED_INSTANCE_FIELDS} cannot apply (Mixin fails with "No candidates", or the class is dropped and
     * the call site gets an AbstractMethodError). The annotation goes and the mixin leaves its config (a plain interface); call sites ({@code ((Accessor) x).getX()}) go
     * to the migrate helper directly ({@link #redirectStandIns}), the cast included.
     */
    static boolean standInRemovedInstanceAccessor(MethodNode m, String target, String mixinClass, Mc1201Hierarchy h, Stats st) {
        if ((m.access & org.objectweb.asm.Opcodes.ACC_ABSTRACT) == 0 || (m.access & org.objectweb.asm.Opcodes.ACC_STATIC) != 0 || !m.desc.startsWith("()")) return false;
        List<AnnotationNode> owner = m.invisibleAnnotations;
        AnnotationNode a = find(owner, "Lorg/spongepowered/asm/mixin/gen/Accessor;");
        if (a == null) { owner = m.visibleAnnotations; a = find(owner, "Lorg/spongepowered/asm/mixin/gen/Accessor;"); }
        if (a == null) return false;
        String name = null;
        if (a.values != null) for (int i = 0; i + 1 < a.values.size(); i += 2) if ("value".equals(a.values.get(i)) && a.values.get(i + 1) instanceof String s) name = s;
        if (name == null) { // @Accessor without a value names the field after the method: getBlend / isBlend -> blend
            String n = m.name.startsWith("get") && m.name.length() > 3 ? m.name.substring(3) : m.name.startsWith("is") && m.name.length() > 2 ? m.name.substring(2) : null;
            if (n != null) name = Character.toLowerCase(n.charAt(0)) + n.substring(1);
        }
        if (name == null) return false;
        String helper = REMOVED_INSTANCE_FIELDS.get(target + "." + name);
        if (helper == null) {
            // No table row: stand in only when the 1.21.1 target provably lacks the field (a foreign accessor into a removed member). The default value is what
            // the mod's own null checks expect; the alternative is Mixin skipping the accessor and every call site throwing NoSuchMethodError.
            if (!Boolean.FALSE.equals(hasFieldOfType(target, name, Type.getReturnType(m.desc).getDescriptor(), h, new java.util.HashSet<>()))) return false;
            helper = genericAccessor(Type.getReturnType(m.desc));
            if (helper == null) return false;
        }
        owner.remove(a);
        st.instanceStandIns.put(mixinClass + "." + m.name + m.desc, helper);
        return true;
    }

    /**
     * A mixin into {@code EntityRenderers.createPlayerRenderers} that adds a renderer under a custom skin name ("goety:lich") puts a String key into the
     * map that is keyed by {@code PlayerSkin.Model} in 1.21.1; the next mod iterating it throws ClassCastException. Such puts go to a helper that keeps
     * model keys and drops custom names (1.21.1 has no slot for them; the mob/player falls back to the default model).
     */
    private static int neutralizeCustomSkinRenderers(ClassNode node, List<String> targets, Stats st) {
        if (!targets.contains("net/minecraft/client/renderer/entity/EntityRenderers")) return 0;
        int n = 0;
        for (MethodNode m : node.methods) {
            for (org.objectweb.asm.tree.AbstractInsnNode in : m.instructions.toArray()) {
                if (!(in instanceof org.objectweb.asm.tree.MethodInsnNode mi) || mi.getOpcode() != org.objectweb.asm.Opcodes.INVOKEVIRTUAL) continue;
                if (!mi.owner.equals("com/google/common/collect/ImmutableMap$Builder") || !mi.name.equals("put")
                        || !mi.desc.equals("(Ljava/lang/Object;Ljava/lang/Object;)Lcom/google/common/collect/ImmutableMap$Builder;")) continue;
                m.instructions.set(mi, new org.objectweb.asm.tree.MethodInsnNode(org.objectweb.asm.Opcodes.INVOKESTATIC,
                        Mc1201Tables.HELPER_PACKAGE + "Round6Compat", "skinBuilderPut",
                        "(Lcom/google/common/collect/ImmutableMap$Builder;Ljava/lang/Object;Ljava/lang/Object;)Lcom/google/common/collect/ImmutableMap$Builder;", false));
                n++;
            }
        }
        if (n > 0) st.repair.notes.add("Mixin " + node.name + ": " + n + " player renderer(s) under a custom 1.20.1 skin name were dropped (1.21.1 skins are PlayerSkin.Model)");
        return n;
    }

    /** {mixin's 1.20.1 base class it extends; those are shim/migrate classes, never game classes of the 1.21.1 hierarchy}. */
    private static final String[] SHIM_SUPER_PREFIXES = {"legacyconnector/", "org/kylepitcock/legacyconnector/"};

    /**
     * A mixin extending a layer shim class (Forge's {@code CapabilityProvider}) cannot apply: Mixin requires the superclass to be in the target's hierarchy.
     * Drop the superclass (its constructor call becomes {@code Object.<init>}) and keep the interfaces and fields the mixin adds; the shim base only carried
     * the 1.20.1 convenience members, and the mixin's own code (plus the layer's capability system) does not call super on it.
     */
    private static void dropShimSuperclass(ClassNode node, Stats st) {
        String old = node.superName;
        if (old == null) return;
        boolean shim = false;
        for (String p : SHIM_SUPER_PREFIXES) if (old.startsWith(p)) shim = true;
        if (!shim) return;
        node.superName = "java/lang/Object";
        node.signature = null; // the class signature still named the dropped generic superclass
        for (MethodNode m : node.methods) {
            if (!m.name.equals("<init>")) continue;
            for (org.objectweb.asm.tree.AbstractInsnNode in : m.instructions.toArray()) {
                if (!(in instanceof org.objectweb.asm.tree.MethodInsnNode mi) || mi.getOpcode() != org.objectweb.asm.Opcodes.INVOKESPECIAL
                        || !mi.owner.equals(old) || !mi.name.equals("<init>")) continue;
                // drop the argument loads of the old super constructor; they are simple local loads or constants (this base took one Class)
                org.objectweb.asm.Type[] args = org.objectweb.asm.Type.getArgumentTypes(mi.desc);
                org.objectweb.asm.tree.AbstractInsnNode at = mi.getPrevious();
                boolean simple = true;
                for (int i = args.length - 1; i >= 0; i--) {
                    if (at == null) { simple = false; break; }
                    int sort = at.getType();
                    boolean ok = at instanceof org.objectweb.asm.tree.VarInsnNode || at instanceof org.objectweb.asm.tree.LdcInsnNode
                            || (sort == org.objectweb.asm.tree.AbstractInsnNode.INSN && at.getOpcode() >= org.objectweb.asm.Opcodes.ICONST_M1
                            && at.getOpcode() <= org.objectweb.asm.Opcodes.DCONST_1);
                    if (!ok) { simple = false; break; }
                    at = at.getPrevious();
                }
                if (!simple) continue; // leave it: Mixin reports the superclass error instead of a broken constructor
                for (int i = 0; i < args.length; i++) {
                    org.objectweb.asm.tree.AbstractInsnNode prev = mi.getPrevious();
                    if (prev != null) m.instructions.remove(prev);
                }
                m.instructions.set(mi, new org.objectweb.asm.tree.MethodInsnNode(org.objectweb.asm.Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false));
            }
        }
        st.repair.notes.add("Mixin " + node.name + ": superclass " + old + " (1.20.1 API base of the layer, not in the 1.21.1 hierarchy) dropped");
    }

    /** The annotation of an {@code @Invoker} on the method, or the annotation itself, or null. */
    private static AnnotationNode invokerAnnotation(MethodNode m) {
        AnnotationNode a = find(m.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/gen/Invoker;");
        if (a == null) a = find(m.visibleAnnotations, "Lorg/spongepowered/asm/mixin/gen/Invoker;");
        return a;
    }

    /**
     * An {@code @Invoker} whose 1.21.1 target (same name and descriptor) provably does not exist would make Mixin refuse the whole accessor interface: every
     * accessor in it would then be missing, and classes implementing the interface (another mod's wrapper renderer) fail with AbstractMethodError on methods
     * that should have been generated. The annotation goes and the method becomes a default method that throws only when it is really invoked; the valid
     * accessors of the same interface keep applying.
     */
    static boolean neutralizeMissingInvoker(MethodNode m, String target, Mc1201Hierarchy h) {
        AnnotationNode a = invokerAnnotation(m);
        if (a == null) return false;
        String name = m.name;
        if (a.values != null) for (int i = 0; i + 1 < a.values.size(); i += 2) if ("value".equals(a.values.get(i)) && a.values.get(i + 1) instanceof String s) name = s;
        if (!Boolean.FALSE.equals(hasMethodOfType(target, name, m.desc, h, new java.util.HashSet<>()))) return false;
        List<AnnotationNode> owner = find(m.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/gen/Invoker;") != null ? m.invisibleAnnotations : m.visibleAnnotations;
        if (owner != null) owner.remove(a);
        m.access = (m.access & ~org.objectweb.asm.Opcodes.ACC_ABSTRACT) | org.objectweb.asm.Opcodes.ACC_PUBLIC;
        m.instructions.clear();
        if (m.tryCatchBlocks != null) m.tryCatchBlocks.clear();
        if (m.localVariables != null) m.localVariables.clear();
        m.instructions.add(new org.objectweb.asm.tree.TypeInsnNode(org.objectweb.asm.Opcodes.NEW, "java/lang/UnsupportedOperationException"));
        m.instructions.add(new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.DUP));
        m.instructions.add(new org.objectweb.asm.tree.LdcInsnNode("Legacy Connector: the 1.20.1 invoker "
                + m.name + m.desc + " has no target in Minecraft 1.21.1; the feature that needs it is unavailable"));
        m.instructions.add(new org.objectweb.asm.tree.MethodInsnNode(org.objectweb.asm.Opcodes.INVOKESPECIAL, "java/lang/UnsupportedOperationException",
                "<init>", "(Ljava/lang/String;)V", false));
        m.instructions.add(new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.ATHROW));
        m.maxStack = 3;
        m.maxLocals = Math.max(1, (m.access & org.objectweb.asm.Opcodes.ACC_STATIC) != 0 ? 0 : 1);
        return true;
    }

    /** Whether the target (or a superclass) has a method of exactly this name and descriptor; null when part of the chain is not indexed. */
    private static Boolean hasMethodOfType(String owner, String name, String desc, Mc1201Hierarchy h, java.util.Set<String> seen) {
        if (owner.startsWith("java/") || !seen.add(owner)) return false;
        McMembers1201.Members mm = McMembers1201.get(owner);
        if (mm == null) return null;
        for (String f : mm.methods()) if (f.equals(name + desc)) return true;
        Boolean result = false;
        for (String s : h.supers(owner)) {
            Boolean r = hasMethodOfType(s, name, desc, h, seen);
            if (r == null) result = null;
            else if (r) return true;
        }
        return result;
    }

    /** The default-returning Round6Compat helper for a missing accessor of this return type, or null when none can be emitted. */
    private static String genericAccessor(Type ret) {
        return switch (ret.getSort()) {
            case Type.OBJECT, Type.ARRAY -> "removedAccessor";
            case Type.BOOLEAN -> "removedAccessorBoolean";
            case Type.INT -> "removedAccessorInt";
            case Type.LONG -> "removedAccessorLong";
            case Type.FLOAT -> "removedAccessorFloat";
            case Type.DOUBLE -> "removedAccessorDouble";
            default -> null;
        };
    }

    /**
     * A static {@code @Accessor} / {@code @Invoker} with a body (the interface-mixin idiom {@code static Map getX() { throw new AssertionError(); }}) of a Minecraft
     * member that 1.21.1 no longer has cannot apply: Mixin skips the mixin and the call site then fails with {@code NoSuchMethodError getX$mixin$md$...}. For the
     * members in {@link #REMOVED_STATIC_MEMBERS} the annotation is dropped and the body calls the migrate helper, so callers keep working.
     */
    static boolean standInRemovedStaticMember(MethodNode m, String target, String mixinClass, Mc1201Hierarchy h, Stats st) {
        int acc = m.access;
        if ((acc & org.objectweb.asm.Opcodes.ACC_STATIC) == 0 || (acc & org.objectweb.asm.Opcodes.ACC_ABSTRACT) != 0) return false;
        boolean invoker = false;
        List<AnnotationNode> owner = m.invisibleAnnotations;
        AnnotationNode a = find(owner, "Lorg/spongepowered/asm/mixin/gen/Accessor;");
        if (a == null) a = find(owner, "Lorg/spongepowered/asm/mixin/gen/Invoker;");
        if (a == null) { owner = m.visibleAnnotations; a = find(owner, "Lorg/spongepowered/asm/mixin/gen/Accessor;"); }
        if (a == null) a = find(owner, "Lorg/spongepowered/asm/mixin/gen/Invoker;");
        if (a == null) return false;
        invoker = a.desc.endsWith("Invoker;");
        if (!invoker && !m.desc.startsWith("()")) return false;
        String name = null;
        if (a.values != null) for (int i = 0; i + 1 < a.values.size(); i += 2) if ("value".equals(a.values.get(i)) && a.values.get(i + 1) instanceof String s) name = s;
        if (name == null) return false;
        String helper = REMOVED_STATIC_MEMBERS.get(target + "." + name);
        if (helper == null) {
            // No table row. A static @Accessor of a field the 1.21.1 target provably lacks is rewritten to return the field's default: Mixin skips the accessor
            // and the interface's own body then calls a generated method that does not exist (NoSuchMethodError at the first call). @Invoker cannot be emulated.
            if (invoker) return false;
            if (!Boolean.FALSE.equals(hasFieldOfType(target, name, Type.getReturnType(m.desc).getDescriptor(), h, new java.util.HashSet<>()))) return false;
            // Call sites go to the default-returning helper (the interface leaves its config; a class of a mixin package that no config defines cannot be
            // loaded, and an interface mixin left without annotations is invalid).
            Type ret = Type.getReturnType(m.desc);
            st.standIns.put(mixinClass + "." + m.name + m.desc, genericAccessor(ret));
            owner.remove(a);
            m.instructions.clear();
            m.tryCatchBlocks.clear();
            if (m.localVariables != null) m.localVariables.clear();
            switch (ret.getSort()) {
                case Type.OBJECT, Type.ARRAY -> m.instructions.add(new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.ACONST_NULL));
                case Type.LONG -> m.instructions.add(new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.LCONST_0));
                case Type.FLOAT -> m.instructions.add(new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.FCONST_0));
                case Type.DOUBLE -> m.instructions.add(new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.DCONST_0));
                default -> m.instructions.add(new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.ICONST_0));
            }
            m.instructions.add(new org.objectweb.asm.tree.InsnNode(ret.getOpcode(org.objectweb.asm.Opcodes.IRETURN)));
            m.maxStack = 2;
            m.maxLocals = Math.max(1, Type.getArgumentTypes(m.desc).length == 0 ? 0 : 1);
            return true;
        }
        owner.remove(a);
        st.standIns.put(mixinClass + "." + m.name + m.desc, helper + (invoker ? "" : ""));
        m.instructions.clear();
        m.tryCatchBlocks.clear();
        if (m.localVariables != null) m.localVariables.clear();
        int slot = 0;
        for (Type t : Type.getArgumentTypes(m.desc)) {
            m.instructions.add(new org.objectweb.asm.tree.VarInsnNode(t.getOpcode(org.objectweb.asm.Opcodes.ILOAD), slot));
            slot += t.getSize();
        }
        m.instructions.add(new org.objectweb.asm.tree.MethodInsnNode(org.objectweb.asm.Opcodes.INVOKESTATIC, "org/kylepitcock/legacyconnector/v1_20_1/migrate/MiscCompat",
                helper, invoker ? m.desc : "()Ljava/util/Map;", false));
        m.instructions.add(new org.objectweb.asm.tree.InsnNode(Type.getReturnType(m.desc).getOpcode(org.objectweb.asm.Opcodes.IRETURN)));
        m.maxStack = Math.max(slot, 2);
        m.maxLocals = slot;
        return true;
    }

    /**
     * Call sites of the stood-in accessors go to the helper directly: the mixin class is out of its config, and a class in a mixin package that no config lists
     * cannot be loaded (Mixin's IllegalClassLoadError), so nothing may reference it.
     */
    static int redirectStandIns(Iterable<ClassNode> nodes, Stats st) {
        if (st.standIns.isEmpty() && st.instanceStandIns.isEmpty()) return 0;
        int n = 0;
        for (ClassNode c : nodes) for (MethodNode m : c.methods) {
            for (org.objectweb.asm.tree.AbstractInsnNode in : m.instructions.toArray()) {
                if (!(in instanceof org.objectweb.asm.tree.MethodInsnNode mi) || mi.getOpcode() != org.objectweb.asm.Opcodes.INVOKEINTERFACE) continue;
                String helper = st.instanceStandIns.get(mi.owner + "." + mi.name + mi.desc);
                if (helper == null) continue;
                // ((Accessor) region).getX(): the cast cannot hold (the interface is no longer mixed in), the helper takes the plain object
                if (in.getPrevious() instanceof org.objectweb.asm.tree.TypeInsnNode cast && cast.getOpcode() == org.objectweb.asm.Opcodes.CHECKCAST && cast.desc.equals(mi.owner)) m.instructions.remove(cast);
                Type ret = Type.getReturnType(mi.desc);
                if (helper.equals("removedAccessor")) {
                    // a missing accessor of an object type: null, cast back to the declared type
                    org.objectweb.asm.tree.MethodInsnNode call = new org.objectweb.asm.tree.MethodInsnNode(org.objectweb.asm.Opcodes.INVOKESTATIC,
                            "org/kylepitcock/legacyconnector/v1_20_1/migrate/Round6Compat", "removedAccessor", "(Ljava/lang/Object;)Ljava/lang/Object;", false);
                    m.instructions.set(mi, call);
                    org.objectweb.asm.tree.TypeInsnNode after = new org.objectweb.asm.tree.TypeInsnNode(org.objectweb.asm.Opcodes.CHECKCAST,
                            ret.getSort() == Type.ARRAY ? ret.getDescriptor() : ret.getInternalName());
                    if (call.getNext() != null) m.instructions.insertBefore(call.getNext(), after);
                    else m.instructions.add(after);
                } else {
                    m.instructions.set(mi, new org.objectweb.asm.tree.MethodInsnNode(org.objectweb.asm.Opcodes.INVOKESTATIC,
                            "org/kylepitcock/legacyconnector/v1_20_1/migrate/Round6Compat", helper, "(Ljava/lang/Object;)" + ret.getDescriptor(), false));
                }
                n++;
            }
        }
        for (ClassNode c : nodes) for (MethodNode m : c.methods) for (org.objectweb.asm.tree.AbstractInsnNode in : m.instructions) {
            if (!(in instanceof org.objectweb.asm.tree.MethodInsnNode mi) || mi.getOpcode() != org.objectweb.asm.Opcodes.INVOKESTATIC) continue;
            String helper = st.standIns.get(mi.owner + "." + mi.name + mi.desc);
            if (helper == null) continue;
            if (helper.startsWith("removedAccessor")) {
                // a static accessor of a missing field: the default helper with a null receiver (the call site had no arguments)
                Type ret = Type.getReturnType(mi.desc);
                org.objectweb.asm.tree.InsnNode nul = new org.objectweb.asm.tree.InsnNode(org.objectweb.asm.Opcodes.ACONST_NULL);
                m.instructions.insertBefore(mi, nul);
                mi.owner = "org/kylepitcock/legacyconnector/v1_20_1/migrate/Round6Compat";
                mi.name = helper;
                mi.desc = helper.equals("removedAccessor") ? "(Ljava/lang/Object;)Ljava/lang/Object;" : "(Ljava/lang/Object;)" + ret.getDescriptor();
                mi.itf = false;
                if (helper.equals("removedAccessor")) {
                    org.objectweb.asm.tree.TypeInsnNode after = new org.objectweb.asm.tree.TypeInsnNode(org.objectweb.asm.Opcodes.CHECKCAST,
                            ret.getSort() == Type.ARRAY ? ret.getDescriptor() : ret.getInternalName());
                    if (mi.getNext() != null) m.instructions.insertBefore(mi.getNext(), after);
                    else m.instructions.add(after);
                }
            } else {
                mi.owner = "org/kylepitcock/legacyconnector/v1_20_1/migrate/MiscCompat";
                mi.name = helper;
                mi.itf = false;
            }
            n++;
        }
        return n;
    }

    private static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";

    /**
     * The first {@code @Shadow} member of the mixin that its single Minecraft target (and the classes above it) does not have in 1.21.1, or null. Mixin would
     * refuse the whole mixin with an {@code InvalidMixinException} at apply time; dropping it from the config names the reason in the report instead.
     */
    /**
     * A missing {@code @Shadow} member that a non-injector method uses would cost the whole mixin, including the interfaces it adds to the target (EndingLibrary's
     * {@code ItemStackMixin} adds {@code ExtraItemStackItf}). Instead the member and every method that (transitively) uses it are removed; the interfaces, fields and
     * the other methods still apply, and only the features of the removed methods are lost.
     */
    private static void removeMissingShadowDeadCode(ClassNode node, List<String> targets, Mc1201Hierarchy h, Stats st) {
        if (targets.size() != 1) return;
        String target = targets.get(0);
        if (!target.startsWith("net/minecraft/") || McMembers1201.get(target) == null) return;
        java.util.Set<String> dead = new java.util.HashSet<>();
        for (MethodNode m : node.methods) {
            if (plainShadow(m.invisibleAnnotations, m.visibleAnnotations) && Boolean.FALSE.equals(hasMember(target, m.name + m.desc, true, h, new java.util.HashSet<>()))) dead.add(m.name + m.desc);
        }
        for (FieldNode f : node.fields) {
            if (plainShadow(f.invisibleAnnotations, f.visibleAnnotations) && Boolean.FALSE.equals(hasMember(target, f.name + ":" + f.desc, false, h, new java.util.HashSet<>()))) dead.add(f.name + ":" + f.desc);
        }
        if (dead.isEmpty()) return;
        java.util.Map<String, Set<MethodNode>> users = new java.util.HashMap<>();
        for (MethodNode m : node.methods) collectSelfReferences(node.name, m, users);
        java.util.Set<MethodNode> removed = new java.util.LinkedHashSet<>();
        boolean changed = true;
        while (changed) {
            changed = false;
            for (MethodNode m : node.methods) {
                if (removed.contains(m) || isShadowDecl(m.invisibleAnnotations, m.visibleAnnotations)) continue;
                for (var e : users.entrySet()) {
                    if (!dead.contains(e.getKey()) || !e.getValue().contains(m)) continue;
                    removed.add(m);
                    dead.add(m.name + m.desc);
                    changed = true;
                    break;
                }
            }
        }
        node.methods.removeIf(m -> removed.contains(m) || (dead.contains(m.name + m.desc) && isShadowDecl(m.invisibleAnnotations, m.visibleAnnotations)));
        node.fields.removeIf(f -> dead.contains(f.name + ":" + f.desc) && isShadowDecl(f.invisibleAnnotations, f.visibleAnnotations));
        if (!removed.isEmpty() || !dead.isEmpty()) {
            st.repair.notes.add("Mixin " + node.name + ": @Shadow member(s) 1.21.1 no longer has and " + removed.size()
                    + " method(s) using them were removed; the rest of the mixin (interfaces included) applies");
        }
    }

    private static boolean isShadowDecl(List<AnnotationNode> invisible, List<AnnotationNode> visible) {
        return hasShadow(invisible) || hasShadow(visible);
    }

    /** Self references of one method: its calls and field accesses on the mixin class itself (the shapes a {@code @Shadow} member is used through). */
    private static void collectSelfReferences(String owner, MethodNode m, java.util.Map<String, Set<MethodNode>> users) {
        for (org.objectweb.asm.tree.AbstractInsnNode in : m.instructions.toArray()) {
            if (in instanceof org.objectweb.asm.tree.FieldInsnNode fi && fi.owner.equals(owner)) users.computeIfAbsent(fi.name + ":" + fi.desc, k -> new java.util.HashSet<>()).add(m);
            else if (in instanceof org.objectweb.asm.tree.MethodInsnNode mi && mi.owner.equals(owner)) users.computeIfAbsent(mi.name + mi.desc, k -> new java.util.HashSet<>()).add(m);
            else if (in instanceof org.objectweb.asm.tree.InvokeDynamicInsnNode id) {
                for (Object arg : id.bsmArgs) {
                    if (arg instanceof org.objectweb.asm.Handle handle && handle.getOwner().equals(owner)) users.computeIfAbsent(handle.getName() + handle.getDesc(), k -> new java.util.HashSet<>()).add(m);
                }
            }
        }
    }

    static String missingShadow(ClassNode node, List<String> targets, Mc1201Hierarchy h) {
        if (targets.size() != 1) return null;
        String target = targets.get(0);
        if (!target.startsWith("net/minecraft/") || McMembers1201.get(target) == null) return null;
        for (MethodNode m : node.methods) {
            if (!hasShadow(m.invisibleAnnotations) && !hasShadow(m.visibleAnnotations)) continue;
            if (shadowHasPrefix(m.invisibleAnnotations) || shadowHasPrefix(m.visibleAnnotations)) continue;
            Boolean found = hasMember(target, m.name + m.desc, true, h, new java.util.HashSet<>());
            if (found != null && !found) return m.name + m.desc;
        }
        for (MethodNode m : node.methods) {
            // an @Accessor of a field whose type changed in 1.21.1 (LootPool.entries: array to List) cannot be found by Mixin either
            AnnotationNode acc = find(m.invisibleAnnotations, "Lorg/spongepowered/asm/mixin/gen/Accessor;");
            if (acc == null) acc = find(m.visibleAnnotations, "Lorg/spongepowered/asm/mixin/gen/Accessor;");
            if (acc == null) continue;
            String field = null;
            if (acc.values != null) for (int i = 0; i + 1 < acc.values.size(); i += 2) if ("value".equals(acc.values.get(i)) && acc.values.get(i + 1) instanceof String s) field = s;
            if (field == null) {
                String n = m.name;
                if (n.startsWith("get") || n.startsWith("set")) n = n.substring(3);
                else if (n.startsWith("is")) n = n.substring(2);
                else continue;
                if (n.isEmpty()) continue;
                field = Character.toLowerCase(n.charAt(0)) + n.substring(1);
            }
            Type[] args = Type.getArgumentTypes(m.desc);
            String desc = args.length == 1 && Type.getReturnType(m.desc).getSort() == Type.VOID ? args[0].getDescriptor()
                    : args.length == 0 ? Type.getReturnType(m.desc).getDescriptor() : null;
            if (desc == null) continue;
            Boolean found = hasMember(target, field + ":" + desc, false, h, new java.util.HashSet<>());
            // the name may not be the field's own (a mapped name): only a field with this name and another type is a change we know of
            Boolean byName = hasFieldNamed(target, field, h, new java.util.HashSet<>());
            if (found != null && !found && Boolean.TRUE.equals(byName)) return m.name + m.desc + " (@Accessor " + field + ")";
        }
        for (FieldNode f : node.fields) {
            if (!hasShadow(f.invisibleAnnotations) && !hasShadow(f.visibleAnnotations)) continue;
            if (shadowHasPrefix(f.invisibleAnnotations) || shadowHasPrefix(f.visibleAnnotations)) continue;
            Boolean found = hasMember(target, f.name + ":" + f.desc, false, h, new java.util.HashSet<>());
            if (found != null && !found) return f.name + ":" + f.desc;
        }
        return null;
    }

    /**
     * A {@code @Shadow} member 1.21.1 no longer has would cost the whole mixin. One that the mixin's own code never touches (declared and left over) is just
     * removed; one that only some injector handlers use takes those handlers with it, so the other injectors of the class still apply. A missing member that
     * ordinary mixin code uses stays, and the mixin is dropped. Returns the number of shadow members removed.
     */
    static int removeUnusedMissingShadows(ClassNode node, List<String> targets, Mc1201Hierarchy h, List<String> notes) {
        if (targets.size() != 1) return 0;
        String target = targets.get(0);
        if (!target.startsWith("net/minecraft/") || McMembers1201.get(target) == null) return 0;
        java.util.Map<String, Set<MethodNode>> users = new java.util.HashMap<>();
        for (MethodNode m : node.methods) {
            for (org.objectweb.asm.tree.AbstractInsnNode in : m.instructions.toArray()) {
                if (in instanceof org.objectweb.asm.tree.FieldInsnNode fi && fi.owner.equals(node.name)) users.computeIfAbsent(fi.name + ":" + fi.desc, k -> new java.util.HashSet<>()).add(m);
                else if (in instanceof org.objectweb.asm.tree.MethodInsnNode mi && mi.owner.equals(node.name)) users.computeIfAbsent(mi.name + mi.desc, k -> new java.util.HashSet<>()).add(m);
                else if (in instanceof org.objectweb.asm.tree.InvokeDynamicInsnNode id) {
                    for (Object arg : id.bsmArgs) {
                        if (!(arg instanceof org.objectweb.asm.Handle handle) || !handle.getOwner().equals(node.name)) continue;
                        users.computeIfAbsent(handle.getName() + handle.getDesc(), k -> new java.util.HashSet<>()).add(m);
                        users.computeIfAbsent(handle.getName() + ":" + handle.getDesc(), k -> new java.util.HashSet<>()).add(m);
                    }
                }
            }
        }
        List<FieldNode> goneFields = new java.util.ArrayList<>();
        List<MethodNode> goneMethods = new java.util.ArrayList<>();
        Set<MethodNode> handlers = new java.util.LinkedHashSet<>();
        for (FieldNode f : node.fields) {
            if (!plainShadow(f.invisibleAnnotations, f.visibleAnnotations) || !Boolean.FALSE.equals(hasMember(target, f.name + ":" + f.desc, false, h, new java.util.HashSet<>()))) continue;
            Set<MethodNode> u = users.getOrDefault(f.name + ":" + f.desc, Set.of());
            if (u.stream().allMatch(m -> isLoneHandler(m, users))) {
                goneFields.add(f);
                handlers.addAll(u);
            }
        }
        for (MethodNode s : node.methods) {
            if (!plainShadow(s.invisibleAnnotations, s.visibleAnnotations) || !Boolean.FALSE.equals(hasMember(target, s.name + s.desc, true, h, new java.util.HashSet<>()))) continue;
            Set<MethodNode> u = users.getOrDefault(s.name + s.desc, Set.of());
            if (u.stream().allMatch(m -> isLoneHandler(m, users))) {
                goneMethods.add(s);
                handlers.addAll(u);
            }
        }
        node.fields.removeAll(goneFields);
        node.methods.removeAll(goneMethods);
        node.methods.removeAll(handlers);
        for (MethodNode m : handlers) notes.add("Mixin " + node.name + ": injector " + m.name + " dropped: it uses a @Shadow member that " + target + " no longer has");
        return goneFields.size() + goneMethods.size();
    }

    /** An injector handler that no other code of the mixin refers to, so it can be removed on its own. */
    private static boolean isLoneHandler(MethodNode m, java.util.Map<String, Set<MethodNode>> users) {
        if (!users.getOrDefault(m.name + m.desc, Set.of()).isEmpty()) return false;
        List<AnnotationNode> all = new java.util.ArrayList<>();
        if (m.visibleAnnotations != null) all.addAll(m.visibleAnnotations);
        if (m.invisibleAnnotations != null) all.addAll(m.invisibleAnnotations);
        return all.stream().anyMatch(a -> InjectionRepair.isInjector(a.desc));
    }

    private static boolean plainShadow(List<AnnotationNode> invisible, List<AnnotationNode> visible) {
        return (hasShadow(invisible) || hasShadow(visible)) && !shadowHasPrefix(invisible) && !shadowHasPrefix(visible);
    }

    /**
     * A {@code @Shadow} field that 1.21.1 moved from the mixin's target into a superclass (ClientPacketListener.minecraft went to ClientCommonPacketListenerImpl):
     * Mixin only finds shadow fields declared in the target class itself ("@Shadow field x was not located in the target class"). The shadow field is removed and
     * the mixin's own field accesses name the declaring superclass instead; after the merge the code runs in the target, a subclass, so the access is the same.
     * Returns the number of fields retargeted.
     */
    static int retargetInheritedShadowFields(ClassNode node, List<String> targets, Mc1201Hierarchy h) {
        if (targets.size() != 1) return 0;
        String target = targets.get(0);
        if (!target.startsWith("net/minecraft/") || McMembers1201.get(target) == null) return 0;
        McMembers1201.Members own = McMembers1201.get(target);
        java.util.Map<String, String> owners = new java.util.HashMap<>(); // field name + ":" + desc -> declaring superclass
        for (FieldNode f : node.fields) {
            if (!hasShadow(f.invisibleAnnotations) && !hasShadow(f.visibleAnnotations)) continue;
            if (shadowHasPrefix(f.invisibleAnnotations) || shadowHasPrefix(f.visibleAnnotations)) continue;
            String key = f.name + ":" + f.desc;
            if (own.fields().contains(key)) continue;
            String declaring = null;
            for (String s : h.supers(target)) {
                declaring = declaringClass(s, key, h, new java.util.HashSet<>());
                if (declaring != null) break;
            }
            if (declaring != null && declaring.startsWith("net/minecraft/")) owners.put(key, declaring);
        }
        if (owners.isEmpty()) return 0;
        for (MethodNode m : node.methods) {
            for (org.objectweb.asm.tree.AbstractInsnNode in : m.instructions.toArray()) {
                if (!(in instanceof org.objectweb.asm.tree.FieldInsnNode fi) || !fi.owner.equals(node.name)) continue;
                String declaring = owners.get(fi.name + ":" + fi.desc);
                if (declaring != null) fi.owner = declaring;
            }
        }
        node.fields.removeIf(f -> owners.containsKey(f.name + ":" + f.desc) && (hasShadow(f.invisibleAnnotations) || hasShadow(f.visibleAnnotations)));
        return owners.size();
    }

    /**
     * The same retarget for {@code @Shadow} methods 1.21.1 moved into a superclass (a mod's {@code getRandom} went from
     * {@code LivingEntity} to {@code Entity}): Mixin only searches the target class itself. The shadow declaration is
     * removed and the mixin's own calls name the declaring superclass; a virtual call through it is the same call after
     * the merge, and a {@code super.} call meant the implementation in that superclass anyway.
     */
    static int retargetInheritedShadowMethods(ClassNode node, List<String> targets, Mc1201Hierarchy h) {
        if (targets.size() != 1) return 0;
        String target = targets.get(0);
        if (!target.startsWith("net/minecraft/") || McMembers1201.get(target) == null) return 0;
        McMembers1201.Members own = McMembers1201.get(target);
        java.util.Map<String, String> owners = new java.util.HashMap<>(); // method name + desc -> declaring superclass
        for (MethodNode m : node.methods) {
            if (!hasShadow(m.invisibleAnnotations) && !hasShadow(m.visibleAnnotations)) continue;
            if (shadowHasPrefix(m.invisibleAnnotations) || shadowHasPrefix(m.visibleAnnotations)) continue;
            String key = m.name + m.desc;
            if (own.methods().contains(key)) continue;
            String declaring = null;
            for (String s : h.supers(target)) {
                declaring = declaringMethodClass(s, key, h, new java.util.HashSet<>());
                if (declaring != null) break;
            }
            if (declaring != null && declaring.startsWith("net/minecraft/")) owners.put(key, declaring);
        }
        if (owners.isEmpty()) return 0;
        for (MethodNode m : node.methods) {
            for (org.objectweb.asm.tree.AbstractInsnNode in : m.instructions.toArray()) {
                if (!(in instanceof org.objectweb.asm.tree.MethodInsnNode mi) || !mi.owner.equals(node.name)) continue;
                String declaring = owners.get(mi.name + mi.desc);
                if (declaring != null) mi.owner = declaring;
            }
        }
        node.methods.removeIf(m -> owners.containsKey(m.name + m.desc) && (hasShadow(m.invisibleAnnotations) || hasShadow(m.visibleAnnotations)));
        return owners.size();
    }

    private static String declaringMethodClass(String owner, String methodKey, Mc1201Hierarchy h, java.util.Set<String> seen) {
        if (owner.startsWith("java/") || !seen.add(owner)) return null;
        McMembers1201.Members mm = McMembers1201.get(owner);
        if (mm == null) return null;
        if (mm.methods().contains(methodKey)) return owner;
        for (String s : h.supers(owner)) {
            String r = declaringMethodClass(s, methodKey, h, seen);
            if (r != null) return r;
        }
        return null;
    }

    private static String declaringClass(String owner, String fieldKey, Mc1201Hierarchy h, java.util.Set<String> seen) {
        if (owner.startsWith("java/") || !seen.add(owner)) return null;
        McMembers1201.Members mm = McMembers1201.get(owner);
        if (mm == null) return null;
        if (mm.fields().contains(fieldKey)) return owner;
        for (String s : h.supers(owner)) {
            String r = declaringClass(s, fieldKey, h, seen);
            if (r != null) return r;
        }
        return null;
    }

    private static boolean hasShadow(List<AnnotationNode> list) {
        return find(list, SHADOW) != null;
    }

    private static boolean shadowHasPrefix(List<AnnotationNode> list) {
        AnnotationNode a = find(list, SHADOW);
        return a != null && a.values != null && a.values.contains("prefix");
    }

    /** True/false when the class chain is known, null when it leaves into classes the index does not know (then nothing is claimed). */
    private static Boolean hasMember(String owner, String key, boolean method, Mc1201Hierarchy h, java.util.Set<String> seen) {
        if (owner.equals("java/lang/Object")) return method && java.util.Set.of("equals(Ljava/lang/Object;)Z", "hashCode()I", "toString()Ljava/lang/String;").contains(key);
        if (!seen.add(owner)) return false;
        if (!method && owner.startsWith("java/")) return false; // a shadowed field is never one of the JDK's (an interface above the target, BiFunction, made the answer unknown)
        McMembers1201.Members mm = McMembers1201.get(owner);
        if (mm == null) return null;
        if ((method ? mm.methods() : mm.fields()).contains(key)) return true;
        Boolean result = false;
        for (String s : h.supers(owner)) {
            Boolean r = hasMember(s, key, method, h, seen);
            if (r == null) result = null;
            else if (r) return true;
        }
        return result;
    }

    /** True when the class (or one above it) declares a field of this name, whatever its type; null when the chain leaves the index. */
    /** Whether the target (or a superclass) has a field of exactly this name and type; null when part of the chain is not indexed. */
    private static Boolean hasFieldOfType(String owner, String name, String desc, Mc1201Hierarchy h, java.util.Set<String> seen) {
        if (owner.startsWith("java/") || !seen.add(owner)) return false;
        McMembers1201.Members mm = McMembers1201.get(owner);
        if (mm == null) return null;
        for (String f : mm.fields()) if (f.equals(name + ":" + desc)) return true;
        Boolean result = false;
        for (String s : h.supers(owner)) {
            Boolean r = hasFieldOfType(s, name, desc, h, seen);
            if (r == null) result = null;
            else if (r) return true;
        }
        return result;
    }

    private static Boolean hasFieldNamed(String owner, String name, Mc1201Hierarchy h, java.util.Set<String> seen) {
        if (owner.startsWith("java/") || !seen.add(owner)) return false;
        McMembers1201.Members mm = McMembers1201.get(owner);
        if (mm == null) return null;
        for (String f : mm.fields()) if (f.startsWith(name + ":")) return true;
        Boolean result = false;
        for (String s : h.supers(owner)) {
            Boolean r = hasFieldNamed(s, name, h, seen);
            if (r == null) result = null;
            else if (r) return true;
        }
        return result;
    }

    private static final String BUILDER ="Lnet/minecraft/network/syncher/SynchedEntityData$Builder;";
    private static final String CALLBACK = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;";

    /**
     * An {@code @Inject} into {@code Entity.defineSynchedData()} (the place a mod defines its own entity data): the method takes the data builder in 1.21.1, so the
     * target gets the new descriptor and the handler {@code (CallbackInfo)} becomes {@code (Builder, CallbackInfo)}; its locals move up by one and the builder is
     * remembered for {@code SynchedEntityData.define}, which the call table redirects to it. Without this the injection silently matches nothing, the entity data
     * the mod's static {@code defineId} reserved is never defined, and every entity of that class fails in its constructor.
     */
    static void defineSynchedDataHandler(MethodNode m) {
        if (!m.desc.equals("(" + CALLBACK + ")V")) return;
        AnnotationNode inject = null;
        for (List<AnnotationNode> list : java.util.Arrays.asList(m.invisibleAnnotations, m.visibleAnnotations)) {
            if (list != null) for (AnnotationNode a : list) if (a.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;")) inject = a;
        }
        if (inject == null || inject.values == null) return;
        boolean changed = false;
        for (int i = 0; i + 1 < inject.values.size(); i += 2) {
            if (!"method".equals(inject.values.get(i)) || !(inject.values.get(i + 1) instanceof List<?> l)) continue;
            @SuppressWarnings("unchecked") List<Object> list = (List<Object>) l;
            for (int k = 0; k < list.size(); k++) {
                if (list.get(k) instanceof String s && s.matches("(L[^;]+;)?defineSynchedData(\\(\\)V)?")) {
                    // an owner-qualified selector keeps its owner
                    int semi = s.indexOf(';');
                    list.set(k, (semi >= 0 ? s.substring(0, semi + 1) : "") + "defineSynchedData(" + BUILDER + ")V");
                    changed = true;
                }
            }
        }
        if (!changed) return;
        int slot = (m.access & org.objectweb.asm.Opcodes.ACC_STATIC) != 0 ? 0 : 1;
        for (org.objectweb.asm.tree.AbstractInsnNode in : m.instructions) {
            if (in instanceof org.objectweb.asm.tree.VarInsnNode v && v.var >= slot) v.var++;
            else if (in instanceof org.objectweb.asm.tree.IincInsnNode v && v.var >= slot) v.var++;
        }
        if (m.localVariables != null) for (org.objectweb.asm.tree.LocalVariableNode lv : m.localVariables) if (lv.index >= slot) lv.index++;
        m.desc = "(" + BUILDER + CALLBACK + ")V";
        m.signature = null;
        org.objectweb.asm.tree.InsnList head = new org.objectweb.asm.tree.InsnList();
        head.add(new org.objectweb.asm.tree.VarInsnNode(org.objectweb.asm.Opcodes.ALOAD, slot));
        head.add(new org.objectweb.asm.tree.MethodInsnNode(org.objectweb.asm.Opcodes.INVOKESTATIC, "org/kylepitcock/legacyconnector/v1_20_1/migrate/MigrateContext",
                "remember", "(Ljava/lang/Object;)V", false));
        m.instructions.insert(head);
        m.maxLocals++;
        m.maxStack = Math.max(m.maxStack, 1);
    }

    private static boolean isMissing(String target, Mc1201Hierarchy h) {
        // a Minecraft class 1.21.1 removed that the class table already points at the layer's own stand-in (FrostWalkerEnchantment -> LegacyFrostWalker): nothing to mix into
        if (target.startsWith("org/kylepitcock/legacyconnector/v1_20_1/migrate/")) return true;
        if (target.startsWith("net/minecraftforge/")) return true; // mapClass would have moved it to NeoForge or a facade
        if (target.startsWith("net/minecraft/") || target.startsWith("com/mojang/blaze3d/") || target.startsWith("com/mojang/math/")
                || target.startsWith("net/neoforged/neoforge/")) return !h.isMinecraft(target);
        return false;
    }

    /** Targets of a {@code @Mixin}: class values and string targets (internal names). */
    private static List<String> targets(AnnotationNode mixin) {
        List<String> out = new ArrayList<>();
        if (mixin.values == null) return out;
        for (int i = 0; i + 1 < mixin.values.size(); i += 2) {
            String key = (String) mixin.values.get(i);
            if (!(mixin.values.get(i + 1) instanceof List<?> list)) continue;
            for (Object o : list) {
                if (o instanceof Type ty) out.add(ty.getInternalName());
                else if (key.equals("targets")) out.add(String.valueOf(o).replace('.', '/'));
            }
        }
        return out;
    }

    private record Ctx(Map<String, String> srg, Mc1201Tables t, List<String> targets, Stats st) {}

    private static void fixAll(List<AnnotationNode> list, Ctx ctx) {
        if (list == null) return;
        for (AnnotationNode a : list) fixAnnotation(a, ctx);
    }

    private static boolean ours(String desc) {
        return desc.startsWith("Lorg/spongepowered/asm/mixin/") || desc.startsWith("Lcom/llamalad7/mixinextras/");
    }

    private static void fixAnnotation(AnnotationNode a, Ctx ctx) {
        if (!ours(a.desc) || a.values == null) return;
        boolean injector = a.desc.contains("/injection/") || a.desc.startsWith("Lcom/llamalad7/mixinextras/injector/") || a.desc.startsWith("Lcom/llamalad7/mixinextras/expression/");
        boolean accessor = a.desc.endsWith("/gen/Accessor;") || a.desc.endsWith("/gen/Invoker;");
        for (int i = 0; i + 1 < a.values.size(); i += 2) {
            String key = (String) a.values.get(i);
            Object v = a.values.get(i + 1);
            boolean isAt = a.desc.endsWith("/injection/At;");
            if (a.desc.equals(MIXIN) && key.equals("targets") && v instanceof List<?> l) {
                a.values.set(i + 1, mapEach(l, s -> mapClassName(s, ctx)));
            } else if ((key.equals("method") || key.equals("value") && accessor) && v instanceof List<?> l) {
                a.values.set(i + 1, mapEach(l, s -> mapMember(s, ctx)));
            } else if (key.equals("value") && accessor && v instanceof String s) {
                a.values.set(i + 1, mapMember(s, ctx));
            } else if (key.equals("target") && isAt && v instanceof String s) {
                a.values.set(i + 1, mapAtTarget(s, ctx));
            } else if (v instanceof AnnotationNode nested) {
                fixAnnotation(nested, ctx);
            } else if (v instanceof List<?> l) {
                for (Object o : l) if (o instanceof AnnotationNode nested) fixAnnotation(nested, ctx);
            }
        }
        if (injector) {
            // @Inject(locals = CAPTURE_FAILHARD/FAILEXCEPTION/PRINT) throws when the 1.21.1 locals differ (not covered by require): FAILSOFT skips the injection
            for (int i = 0; i + 1 < a.values.size(); i += 2) {
                if ("locals".equals(a.values.get(i)) && a.values.get(i + 1) instanceof String[] e && e.length == 2 && LOCAL_CAPTURE.equals(e[0])
                        && !"CAPTURE_FAILSOFT".equals(e[1]) && !"NO_CAPTURE".equals(e[1])) {
                    a.values.set(i + 1, new String[] {LOCAL_CAPTURE, "CAPTURE_FAILSOFT"});
                    ctx.st.localsRelaxed++;
                }
            }
            for (int i = 0; i + 1 < a.values.size(); i += 2) {
                if ("require".equals(a.values.get(i)) && a.values.get(i + 1) instanceof Integer n && n > 0) {
                    a.values.set(i + 1, 0);
                    ctx.st.requireRemoved++;
                }
            }
        }
    }

    private static List<Object> mapEach(List<?> in, java.util.function.UnaryOperator<String> f) {
        List<Object> out = new ArrayList<>(in.size());
        for (Object o : in) out.add(o instanceof String s ? f.apply(s) : o);
        return out;
    }

    private static String mapClassName(String name, Ctx ctx) {
        String internal = name.replace('.', '/');
        String r = ctx.t.classes.get(internal);
        if (r != null && !r.startsWith("org/kylepitcock/")) {
            ctx.st.stringsMoved++;
            return name.indexOf('/') >= 0 ? r : r.replace('/', '.');
        }
        return name;
    }

    private static final Pattern DOTTED_TARGET = Pattern.compile("^([A-Za-z0-9_$]+(?:/[A-Za-z0-9_$]+)+)\\.([A-Za-z0-9_$<>]+)((?:\\(|:).*)?$");

    /**
     * An @At target: {@code Lowner;name(desc)} like every member spec, or the unreferenced dev form {@code pkg/Owner.name(desc)}. In the second form a Forge
     * owner moves like Forge classes do ({@code net/minecraftforge/registries/GameData} to NeoForge's package), then the member rules apply.
     */
    private static String mapAtTarget(String spec, Ctx ctx) {
        Matcher d = DOTTED_TARGET.matcher(spec);
        if (!d.matches()) return mapMember(spec, ctx);
        String owner = d.group(1);
        String moved = owner;
        if (owner.startsWith("net/minecraftforge/")) {
            if (owner.startsWith("net/minecraftforge/fml/")) moved = "net/neoforged/fml/" + owner.substring("net/minecraftforge/fml/".length());
            else if (owner.startsWith("net/minecraftforge/eventbus/")) moved = "net/neoforged/bus/" + owner.substring("net/minecraftforge/eventbus/".length());
            else moved = "net/neoforged/neoforge/" + owner.substring("net/minecraftforge/".length());
        }
        String r = mapMember("L" + moved + ";" + d.group(2) + (d.group(3) == null ? "" : d.group(3)), ctx);
        int semi = r.indexOf(';');
        if (!r.startsWith("L") || semi < 0) return spec;
        return r.substring(1, semi) + "." + r.substring(semi + 1);
    }

    /** {@code name}, {@code name(desc)ret}, {@code Lowner;name(desc)ret} or {@code Lowner;field:Ldesc;} with Mojang names. */
    private static String mapMember(String spec, Ctx ctx) {
        Matcher m = MEMBER.matcher(spec);
        if (!m.matches()) return spec;
        String ownerPart = m.group(1);
        String name = m.group(2);
        String rest = m.group(3) == null ? "" : m.group(3);
        String owner = ownerPart == null ? null : ownerPart.substring(1, ownerPart.length() - 1);
        String origName = name;
        if (name.length() > 3 && name.charAt(1) == '_') {
            String mojang = ctx.srg.get(name);
            if (mojang != null) name = mojang;
        }
        String desc = rest;
        // member renames: the owner is the 1.20.1 class (annotation owner, or a mixin target)
        List<String> owners = new ArrayList<>();
        if (owner != null) owners.add(owner);
        else owners.addAll(ctx.targets);
        String renamed = null;
        for (String o : owners) {
            String d = descForLookup(desc);
            String r = ctx.t.renamedMember(o, name, d);
            if (!r.equals(name)) {
                renamed = r;
                break;
            }
            // targets were already moved by the class table: look for the old owner too
        }
        if (renamed == null) {
            for (String o : owners) {
                for (var e : ctx.t.classes.entrySet()) {
                    if (e.getValue().equals(o)) {
                        String r = ctx.t.renamedMember(e.getKey(), name, descForLookup(desc));
                        if (!r.equals(name)) renamed = r;
                    }
                }
                if (renamed != null) break;
            }
        }
        if (renamed != null) {
            name = renamed;
            ctx.st.membersRenamed++;
        }
        String newOwner = owner;
        if (owner != null) {
            String c = ctx.t.classes.get(owner);
            if (c != null && !c.startsWith("org/kylepitcock/")) newOwner = c;
        }
        String newDesc = desc.isEmpty() ? desc : mapDescriptor(desc, ctx.t);
        if (newOwner != null && newOwner.equals(owner) && name.equals(origName) && newDesc.equals(desc)) return spec;
        ctx.st.stringsMoved++;
        return (newOwner == null ? "" : "L" + newOwner + ";") + name + newDesc;
    }

    private static String descForLookup(String rest) {
        if (rest.startsWith(":")) return rest.length() > 1 ? rest : ":*";
        int close = rest.indexOf(')');
        return rest.startsWith("(") && close > 0 ? rest : "*";
    }

    /** Class names inside a descriptor that changed in Minecraft (not the compatibility classes that stand in for them in mod code). */
    private static String mapDescriptor(String desc, Mc1201Tables t) {
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < desc.length()) {
            char c = desc.charAt(i);
            if (c == 'L') {
                int semi = desc.indexOf(';', i);
                if (semi < 0) {
                    out.append(desc, i, desc.length());
                    break;
                }
                String cls = desc.substring(i + 1, semi);
                String r = t.classes.get(cls);
                out.append('L').append(r != null && !r.startsWith("org/kylepitcock/") ? r : cls).append(';');
                i = semi + 1;
            } else {
                out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    // ---- config -------------------------------------------------------------------------------------------------------------

    /**
     * A mixin config made harmless: no refmap (the annotations are Mojang-named), not required, injectors default to no requirement, and the mixin classes
     * in {@code dropped} (internal names) removed from its lists. Returns the original text when it is not a mixin config.
     */
    static String config(String json, Set<String> dropped, List<String> notes) {
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) return json;
            JsonObject root = parsed.getAsJsonObject();
            if (!root.has("package") || !root.has("mixins") && !root.has("client") && !root.has("server")) return json;
            String pkg = root.get("package").getAsString().replace('.', '/') + "/";
            root.remove("refmap");
            root.addProperty("required", false);
            JsonObject injectors = root.has("injectors") && root.get("injectors").isJsonObject() ? root.getAsJsonObject("injectors") : new JsonObject();
            injectors.addProperty("defaultRequire", 0);
            root.add("injectors", injectors);
            for (String section : new String[] {"mixins", "client", "server"}) {
                if (!root.has(section) || !root.get(section).isJsonArray()) continue;
                JsonArray out = new JsonArray();
                for (JsonElement e : root.getAsJsonArray(section)) {
                    String internal = pkg + e.getAsString().replace('.', '/');
                    if (dropped.contains(internal)) {
                        if (notes != null) notes.add("Mixin " + internal + " dropped: its target class does not exist in Minecraft 1.21.1");
                        continue;
                    }
                    out.add(e);
                }
                root.add(section, out);
            }
            return root.toString();
        } catch (RuntimeException e) {
            return json;
        }
    }
}
