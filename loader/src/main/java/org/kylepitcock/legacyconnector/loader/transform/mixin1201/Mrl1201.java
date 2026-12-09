package org.kylepitcock.legacyconnector.loader.transform.mixin1201;

import java.util.Arrays;
import java.util.List;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * 1.20.1 {@code ModelBakery} mixins: the top-level model maps are keyed by {@code ModelResourceLocation} in 1.21.1, and
 * that record no longer extends {@code ResourceLocation}. Rewrite the key cast to MRL, let same-class helpers that took
 * the old key type accept {@code Object} (both types are Objects), and insert the id adapter before
 * {@code ResourceLocation} instance calls. Scoped to classes that mix into {@code ModelBakery} (T row
 * {@code ModelResourceLocation -> ResourceLocation}).
 */
public final class Mrl1201 {
    private static final String RL = "net/minecraft/resources/ResourceLocation";
    private static final String MRL = "net/minecraft/client/resources/model/ModelResourceLocation";
    private static final String MIGRATE = "org/kylepitcock/legacyconnector/v1_20_1/migrate/";
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";

    private Mrl1201() {
    }

    public static int apply(ClassNode node) {
        if (!targetsModelBakery(node)) return 0;
        TargetRemap.TypeAdapter adapter = TargetRemap.type(MRL);
        if (adapter == null || !adapter.newType().equals(RL)) return 0;
        String helper = adapter.helper();
        int dot = helper.lastIndexOf('.');
        String helperClass = helper.substring(0, dot);
        String helperOwner = helperClass.indexOf('/') >= 0 ? helperClass : MIGRATE + helperClass;
        String helperName = helper.substring(dot + 1);
        String helperDesc = "(Ljava/lang/Object;)L" + adapter.newType() + ";";
        int changes = 0;
        String rlDesc = "L" + RL + ";";
        String objectDesc = "Ljava/lang/Object;";
        // Same-class helpers written for the old key type accept Object: MRL and RL are both Objects, and the helper's
        // ResourceLocation calls get the id adapter below.
        for (MethodNode method : node.methods) {
            if (!method.desc.startsWith("(" + rlDesc)) continue;
            String oldDesc = method.desc;
            method.desc = "(" + objectDesc + oldDesc.substring(1 + rlDesc.length());
            for (MethodNode caller : node.methods) {
                for (AbstractInsnNode insn : caller.instructions.toArray()) {
                    if (insn instanceof MethodInsnNode call && call.owner.equals(node.name)
                            && call.name.equals(method.name) && call.desc.equals(oldDesc)) {
                        call.desc = method.desc;
                        changes++;
                    }
                }
            }
            changes++;
        }
        for (MethodNode method : node.methods) {
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (insn instanceof TypeInsnNode cast && cast.getOpcode() == Opcodes.CHECKCAST && cast.desc.equals(adapter.newType())) {
                    cast.desc = adapter.oldType();
                    changes++;
                } else if (insn instanceof MethodInsnNode call && call.owner.equals(adapter.newType())
                        && call.getOpcode() != Opcodes.INVOKESTATIC
                        && !call.name.equals("<init>") && !call.name.equals("<clinit>")) {
                    method.instructions.insertBefore(call, new MethodInsnNode(Opcodes.INVOKESTATIC, helperOwner, helperName,
                            helperDesc, false));
                    changes++;
                }
            }
        }
        return changes;
    }

    private static boolean targetsModelBakery(ClassNode node) {
        for (List<AnnotationNode> list : Arrays.asList(node.invisibleAnnotations, node.visibleAnnotations)) {
            if (list == null) continue;
            for (AnnotationNode annotation : list) {
                if (!MIXIN.equals(annotation.desc) || annotation.values == null) continue;
                for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
                    Object value = annotation.values.get(i + 1);
                    if (value instanceof Type type && type.getDescriptor().contains("ModelBakery")) return true;
                    if (value instanceof List<?> types) {
                        for (Object entry : types) {
                            String text = entry instanceof Type type ? type.getDescriptor() : String.valueOf(entry);
                            if (text.contains("ModelBakery")) return true;
                        }
                    }
                }
            }
        }
        return false;
    }
}
