package com.rexhub.createapparel.validation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.*;

import static org.junit.jupiter.api.Assertions.*;

class ProductionMixinVerifierTest {
    @TempDir Path temporary;
    private static ClassNode type(String name) {
        var node = new ClassNode();
        node.name = name;
        node.superName = "java/lang/Object";
        return node;
    }

    private static AnnotationNode annotation(String name, Object... values) {
        var annotation = new AnnotationNode("Lorg/spongepowered/asm/mixin/" + name + ";");
        annotation.values = List.of(values);
        return annotation;
    }

    private static ClassNode shadow(String desc) {
        var node = type("test/Mixin");
        var field = new FieldNode(Opcodes.ACC_PUBLIC, "player", desc, null, null);
        field.visibleAnnotations = List.of(annotation("Shadow"));
        node.fields.add(field);
        return node;
    }

    private static ClassNode target(String field, String desc, int access) {
        var node = type("test/Target");
        node.fields.add(new FieldNode(access, field, desc, null, null));
        return node;
    }

    private static int verify(ClassNode mixin, ClassNode target) throws Exception {
        try (var classes = new ProductionMixinVerifier.Classes(List.of())) {
            return ProductionMixinVerifier.verifyMembers(mixin, target, classes);
        }
    }

    @Test void acceptsExactShadowNameAndDescriptor() throws Exception {
        assertEquals(1, verify(shadow("Ljava/lang/String;"), target("player", "Ljava/lang/String;", Opcodes.ACC_PUBLIC)));
    }

    @Test void rejectsMappedShadowName() {
        assertThrows(IllegalStateException.class, () -> verify(shadow("Ljava/lang/String;"), target("f_9743_", "Ljava/lang/String;", Opcodes.ACC_PUBLIC)));
    }

    @Test void rejectsWrongShadowType() {
        assertThrows(IllegalStateException.class, () -> verify(shadow("Ljava/lang/Object;"), target("player", "Ljava/lang/String;", Opcodes.ACC_PUBLIC)));
    }

    @Test void rejectsWrongShadowStaticness() {
        assertThrows(IllegalStateException.class, () -> verify(shadow("I"), target("player", "I", Opcodes.ACC_STATIC)));
    }

    private static ClassNode injection(String methodSelector, String callbackDesc, String invocation) {
        var node = type("test/Mixin");
        var handler = new MethodNode(0, "callback", callbackDesc, null, null);
        var at = invocation == null ? annotation("injection/At", "value", "RETURN") :
                annotation("injection/At", "value", "INVOKE", "target", invocation);
        handler.visibleAnnotations = List.of(annotation("injection/Inject", "method", List.of(methodSelector), "at", List.of(at)));
        node.methods.add(handler);
        return node;
    }

    private static ClassNode methodTarget() {
        var target = type("test/Target");
        var method = new MethodNode(0, "run", "(I)V", null, null);
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/String", "length", "()I", false));
        method.instructions.add(new InsnNode(Opcodes.RETURN));
        target.methods.add(method);
        return target;
    }

    private static final String CALLBACK = "(ILorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V";

    @Test void acceptsExactInjectionAndInvocation() throws Exception {
        assertEquals(1, verify(injection("run(I)V", CALLBACK, "Ljava/lang/String;length()I"), methodTarget()));
    }

    @Test void rejectsWrongTargetDescriptor() {
        assertThrows(IllegalStateException.class, () -> verify(injection("run(J)V", CALLBACK, null), methodTarget()));
    }

    @Test void rejectsWrongCallbackDescriptor() {
        assertThrows(IllegalStateException.class, () -> verify(injection("run", CALLBACK.replace("(I", "(J"), null), methodTarget()));
    }

    @Test void rejectsInvocationAbsentFromMethodEvenIfMemberExists() {
        assertThrows(IllegalStateException.class, () -> verify(injection("run", CALLBACK, "Ljava/lang/String;isEmpty()Z"), methodTarget()));
    }

    @Test void rejectsMissingInvocationMember() {
        assertThrows(IllegalStateException.class, () -> verify(injection("run", CALLBACK, "Ljava/lang/String;missing()I"), methodTarget()));
    }

    @Test void rejectsUnsupportedFutureInjection() {
        var node = type("test/Mixin");
        var method = new MethodNode(0, "callback", CALLBACK, null, null);
        method.visibleAnnotations = List.of(annotation("injection/ModifyVariable"));
        node.methods.add(method);
        assertThrows(IllegalStateException.class, () -> verify(node, methodTarget()));
    }

    private void auditArchive(Map<String, String> changes) throws Exception {
        var node = type("fixture/Example");
        node.version = Opcodes.V21;
        node.access = Opcodes.ACC_PUBLIC;
        node.invisibleAnnotations = List.of(annotation("Mixin", "value", List.of(Type.getObjectType("java/lang/String")), "remap", false));
        var writer = new ClassWriter(0);
        node.accept(writer);
        var contents = new LinkedHashMap<String, byte[]>();
        contents.put("fixture/Example.class", writer.toByteArray());
        contents.put("fixture.mixins.json", ("{\"required\":true,\"compatibilityLevel\":\"JAVA_21\",\"package\":\"fixture\","
                + "\"mixins\":[\"Example\"],\"injectors\":{\"defaultRequire\":1}}").getBytes(StandardCharsets.UTF_8));
        contents.put("META-INF/neoforge.mods.toml", ("[[mods]]\nmodId='createapparel'\nversion='test'\n"
                + "[[mixins]]\nconfig='fixture.mixins.json'\n").getBytes(StandardCharsets.UTF_8));
        changes.forEach((name, value) -> {
            if (value.equals("REMOVE")) contents.remove(name);
            else contents.put(name, value.getBytes(StandardCharsets.UTF_8));
        });
        var manifest = new Manifest();
        manifest.getMainAttributes().putValue("Manifest-Version", "1.0");
        var archive = temporary.resolve("fixture.jar");
        try (var out = new JarOutputStream(Files.newOutputStream(archive), manifest)) {
            for (var entry : contents.entrySet()) {
                out.putNextEntry(new JarEntry(entry.getKey()));
                out.write(entry.getValue());
                out.closeEntry();
            }
        }
        var input = new com.google.gson.Gson().fromJson("{\"configs\":[\"fixture.mixins.json\"],\"classes\":[\"fixture/Example.class\"],"
                + "\"forbiddenClasses\":[],\"version\":\"test\"}", com.google.gson.JsonObject.class);
        try (var jar = new JarFile(archive.toFile()); var classes = new ProductionMixinVerifier.Classes(List.of())) {
            ProductionMixinVerifier.verify(jar, input, classes);
        }
    }

    @Test void acceptsRegisteredArchive() throws Exception { auditArchive(Map.of()); }

    @Test void rejectsMissingConfiguredClass() {
        assertThrows(IllegalStateException.class, () -> auditArchive(Map.of("fixture/Example.class", "REMOVE")));
    }

    @Test void rejectsMissingConfiguredResource() {
        assertThrows(IllegalStateException.class, () -> auditArchive(Map.of("fixture.mixins.json", "REMOVE")));
    }

    @Test void rejectsIncorrectLoaderRegistration() {
        assertThrows(IllegalStateException.class, () -> auditArchive(Map.of("META-INF/neoforge.mods.toml",
                "[[mods]]\nmodId='createapparel'\nversion='test'\n[[mixins]]\nconfig='wrong.mixins.json'")));
    }

    @Test void rejectsUnregisteredConfig() {
        assertThrows(IllegalStateException.class, () -> auditArchive(Map.of("extra.mixins.json", "{}")));
    }

    @Test void rejectsMappingLeak() {
        assertThrows(IllegalStateException.class, () -> auditArchive(Map.of("mapping.tsrg", "fixture foo")));
    }

    @Test void rejectsForeignClassLeak() {
        assertThrows(IllegalStateException.class, () -> auditArchive(Map.of("fixture/TestOnly.class", "invalid")));
    }

    @Test void rejectsUnnecessaryRefmap() {
        assertThrows(IllegalStateException.class, () -> auditArchive(Map.of("fixture.mixins.json", "{\"refmap\":\"legacy.refmap.json\"}")));
    }
}
