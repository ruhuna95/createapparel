package com.rexhub.createapparel.validation;

import com.electronwill.nightconfig.toml.TomlParser;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;
import java.util.regex.Pattern;

public final class ProductionMixinVerifier {
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";
    private static final String ACCESSOR = "Lorg/spongepowered/asm/mixin/gen/Accessor;";
    private static final String INVOKER = "Lorg/spongepowered/asm/mixin/gen/Invoker;";
    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String REDIRECT = "Lorg/spongepowered/asm/mixin/injection/Redirect;";
    private static final String MODIFY = "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;";
    private static final String WRAP = "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;";
    private static final String CI = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;";
    private static final String CIR = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;";

    public static void main(String[] args) throws Exception {
        var input = new Gson().fromJson(Files.readString(Path.of(args[1])), JsonObject.class);
        try (var jar = new JarFile(args[0]); var classes = new Classes(input.getAsJsonArray("classpath").asList()
                .stream().map(e -> Path.of(e.getAsString())).toList())) {
            verify(jar, input, classes);
        }
    }

    static void verify(JarFile jar, JsonObject input, Classes classes) throws Exception {
        var expectedConfigs = new TreeSet<String>();
        input.getAsJsonArray("configs").forEach(e -> expectedConfigs.add(e.getAsString()));
        require(!expectedConfigs.isEmpty(), "No source Mixin configurations");
        var allowedClasses = new HashSet<String>();
        input.getAsJsonArray("classes").forEach(e -> allowedClasses.add(e.getAsString()));
        var forbiddenClasses = new HashSet<String>();
        input.getAsJsonArray("forbiddenClasses").forEach(e -> forbiddenClasses.add(e.getAsString()));
        var toml = new TomlParser().parse(new StringReader(read(jar, "META-INF/neoforge.mods.toml")));
        List<com.electronwill.nightconfig.core.Config> registrations = toml.get("mixins");
        require(registrations != null, "Missing NeoForge Mixin registration");
        var registered = new TreeSet<String>();
        for (var registration : registrations) require(registered.add(registration.get("config")), "Duplicate Mixin registration");
        require(registered.equals(expectedConfigs), "NeoForge registration differs from source configs: " + registered + " / " + expectedConfigs);
        var manifestConfigs = jar.getManifest().getMainAttributes().getValue("MixinConfigs");
        require(manifestConfigs == null || new TreeSet<>(List.of(manifestConfigs.split(","))).equals(registered), "Conflicting manifest MixinConfigs");
        List<com.electronwill.nightconfig.core.Config> mods = toml.get("mods");
        require(mods.size() == 1 && "createapparel".equals(mods.getFirst().get("modId"))
                && input.get("version").getAsString().equals(mods.getFirst().get("version")), "Unexpected product mod/version");
        var configured = new HashSet<String>();
        int members = 0;
        for (String name : registered) {
            var config = new Gson().fromJson(read(jar, name), JsonObject.class);
            require(!config.has("refmap"), "Unnecessary refmap: " + name);
            require(config.get("required").getAsBoolean() && "JAVA_21".equals(config.get("compatibilityLevel").getAsString()), "Invalid Mixin requirements: " + name);
            require(config.getAsJsonObject("injectors").get("defaultRequire").getAsInt() >= 1, "Optional injections: " + name);
            if (config.has("plugin")) {
                var plugin = readClass(jar, config.get("plugin").getAsString().replace('.', '/'));
                require(plugin.interfaces.contains("org/spongepowered/asm/mixin/extensibility/IMixinConfigPlugin"), "Invalid config plugin: " + plugin.name);
            }
            for (String side : List.of("mixins", "client", "server")) {
                if (!config.has(side)) continue;
                for (var entry : config.getAsJsonArray(side)) {
                    String mixinName = (config.get("package").getAsString() + "." + entry.getAsString()).replace('.', '/');
                    require(configured.add(mixinName), "Duplicate configured Mixin: " + mixinName);
                    var mixin = readClass(jar, mixinName);
                    var annotation = annotation(mixin.invisibleAnnotations, MIXIN);
                    require(annotation != null, "Configured class is not a Mixin: " + mixinName);
                    var targets = new ArrayList<String>();
                    for (var value : list(annotation, "value")) targets.add(((Type) value).getInternalName());
                    for (var value : list(annotation, "targets")) targets.add(value.toString().replace('.', '/'));
                    require(!targets.isEmpty(), "No Mixin targets: " + mixinName);
                    for (String targetName : targets) {
                        var target = classes.get(targetName);
                        require(target != null, "Missing target: " + targetName);
                        if (!targetName.startsWith("net/minecraft/") && !targetName.startsWith("com/mojang/"))
                            require(Boolean.FALSE.equals(value(annotation, "remap")), "Non-Minecraft Mixin must disable remapping: " + mixinName);
                        members += verifyMembers(mixin, target, classes);
                        System.out.println("Mixin OK: " + mixinName + " -> " + targetName);
                    }
                }
            }
        }
        for (var entry : Collections.list(jar.entries())) {
            String name = entry.getName();
            require(!name.matches("(?i).*(\\.(tsrg2?|srg|tiny|map|exc)|refmap\\.json)$") && !name.startsWith("mappings/")
                    && !name.startsWith("META-INF/jarjar/") && !name.startsWith("net/minecraft/")
                    && !name.startsWith("META-INF/services/cpw.mods.modlauncher.api.ITransformationService"), "Unexpected development/mapping entry: " + name);
            if (name.endsWith("mixins.json")) require(registered.contains(name), "Unregistered Mixin config: " + name);
            if (!name.endsWith(".class")) continue;
            require(allowedClasses.contains(name), "Non-production class in distribution: " + name);
            require(!forbiddenClasses.contains(name.replaceFirst("(?:\\$.*)?\\.class$", "")), "Test class in distribution: " + name);
            var type = readClass(jar, name.substring(0, name.length() - 6));
            if (annotation(type.invisibleAnnotations, MIXIN) != null)
                require(configured.contains(type.name), "Unregistered Mixin class: " + type.name);
        }
        require(!configured.isEmpty(), "No configured Mixins");
        System.out.printf("Production Mixin audit passed: %d configs, %d Mixins, %d member/injection checks.%n", registered.size(), configured.size(), members);
    }

    static int verifyMembers(ClassNode mixin, ClassNode target, Classes classes) throws Exception {
        int checked = 0;
        for (var field : mixin.fields) {
            var shadow = annotation(field.visibleAnnotations, SHADOW);
            if (shadow == null) continue;
            var actual = findField(target, field.name, field.desc, classes);
            require(actual != null, "Missing @Shadow field " + target.name + "." + field.name + ":" + field.desc);
            sameStatic(field.access, actual.access, field.name);
            if (annotation(field.visibleAnnotations, "Lorg/spongepowered/asm/mixin/Final;") != null)
                require((actual.access & Opcodes.ACC_FINAL) != 0, "Non-final @Final shadow: " + field.name);
            checked++;
        }
        for (var method : mixin.methods) {
            for (var a : annotations(method)) {
                if (a.desc.equals(SHADOW)) {
                    var actual = findMethod(target, method.name, method.desc, classes);
                    require(actual != null, "Missing @Shadow method: " + target.name + "." + method.name + method.desc);
                    sameStatic(method.access, actual.access, method.name);
                    checked++;
                } else if (a.desc.equals(ACCESSOR)) {
                    String name = Objects.toString(value(a, "value"), "");
                    require(!name.isEmpty(), "Accessor must have an explicit target: " + method.name);
                    var args = Type.getArgumentTypes(method.desc);
                    var result = Type.getReturnType(method.desc);
                    require(args.length == 0 && result != Type.VOID_TYPE || args.length == 1 && result == Type.VOID_TYPE, "Invalid accessor: " + method.name);
                    var field = findField(target, name, (args.length == 0 ? result : args[0]).getDescriptor(), classes);
                    require(field != null, "Missing accessor field/type: " + target.name + "." + name);
                    sameStatic(method.access, field.access, method.name);
                    checked++;
                } else if (a.desc.equals(INVOKER)) {
                    String name = Objects.toString(value(a, "value"), "");
                    require(!name.isEmpty(), "Invoker must have an explicit target: " + method.name);
                    String desc = name.equals("<init>") ? Type.getMethodDescriptor(Type.VOID_TYPE, Type.getArgumentTypes(method.desc)) : method.desc;
                    var actual = findMethod(target, name, desc, classes);
                    require(actual != null, "Missing invoker target: " + target.name + "." + name + desc);
                    if (name.equals("<init>")) {
                        require((method.access & Opcodes.ACC_STATIC) != 0 && Type.getReturnType(method.desc).getInternalName().equals(target.name), "Invalid constructor invoker: " + method.name);
                    } else sameStatic(method.access, actual.access, method.name);
                    checked++;
                } else if (a.desc.equals(INJECT) || a.desc.equals(MODIFY) || a.desc.equals(WRAP) || a.desc.equals(REDIRECT)) {
                    require(!Boolean.FALSE.equals(value(a, "remap")) || Boolean.FALSE.equals(value(annotation(mixin.invisibleAnnotations, MIXIN), "remap")), "Unexpected injection remap override: " + method.name);
                    require(!(value(a, "require") instanceof Integer count) || count >= 1, "Injection bypasses failure: " + method.name);
                    require(list(a, "slice").isEmpty(), "Slice needs verifier support: " + method.name);
                    var selectors = list(a, "method");
                    require(!selectors.isEmpty(), "Injection requires method selectors: " + method.name);
                    for (var selector : selectors) {
                        String s = selector.toString();
                        var candidates = target.methods.stream().filter(m -> s.contains("(") ? (m.name + m.desc).equals(s) : m.name.equals(s)).toList();
                        require(!candidates.isEmpty(), "Missing injection method: " + target.name + "." + s);
                        for (var actual : candidates) {
                            sameStatic(method.access, actual.access, method.name);
                            for (var at : list(a, "at")) {
                                verifyAt((AnnotationNode) at, actual, method, a.desc, classes);
                                checked++;
                            }
                            require(!list(a, "at").isEmpty(), "Missing injection point: " + method.name);
                        }
                    }
                } else if (a.desc.startsWith("Lorg/spongepowered/asm/mixin/injection/") || a.desc.startsWith("Lcom/llamalad7/mixinextras/injector/")) {
                    throw new IllegalStateException("Unsupported injection annotation; extend verifier: " + a.desc);
                }
            }
        }
        return checked;
    }

    private static void verifyAt(AnnotationNode at, MethodNode target, MethodNode handler, String kind, Classes classes) throws Exception {
        String point = Objects.toString(value(at, "value"), "");
        var targetArgs = Type.getArgumentTypes(target.desc);
        if (kind.equals(INJECT)) {
            var args = Type.getArgumentTypes(handler.desc);
            String callback = Type.getReturnType(target.desc).equals(Type.VOID_TYPE) ? CI : CIR;
            require(Type.getReturnType(handler.desc).equals(Type.VOID_TYPE) && args.length >= 1
                    && args[args.length - 1].getDescriptor().equals(callback), "Wrong callback type: " + handler.name + handler.desc);
            require(args.length == 1 || args.length == targetArgs.length + 1 && Arrays.equals(Arrays.copyOf(args, args.length - 1), targetArgs), "Wrong injection argument descriptors: " + handler.name);
        }
        if (List.of("HEAD", "TAIL", "RETURN").contains(point)) {
            require(kind.equals(INJECT), "Unsupported operation point: " + point);
            require(point.equals("HEAD") || Arrays.stream(target.instructions.toArray()).anyMatch(i -> i.getOpcode() >= Opcodes.IRETURN && i.getOpcode() <= Opcodes.RETURN), "Missing return instruction: " + target.name);
            return;
        }
        require(point.equals("INVOKE"), "Unsupported injection point; extend verifier: " + point);
        String reference = Objects.toString(value(at, "target"), "");
        var matcher = Pattern.compile("L([^;]+);([^(:]+)(\\(.*)").matcher(reference);
        require(matcher.matches(), "Invalid INVOKE selector: " + reference);
        String owner = matcher.group(1), name = matcher.group(2), desc = matcher.group(3);
        var ownerClass = classes.get(owner);
        require(ownerClass != null && findMethod(ownerClass, name, desc, classes) != null, "Missing invocation target: " + reference);
        var hits = Arrays.stream(target.instructions.toArray()).filter(i -> i instanceof MethodInsnNode call
                && call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(desc)).map(i -> (MethodInsnNode) i).toList();
        int ordinal = value(at, "ordinal") instanceof Integer i ? i : -1;
        require(!hits.isEmpty() && (ordinal < 0 || ordinal < hits.size()), "Invocation not found in " + target.name + target.desc + ": " + reference);
        if (kind.equals(INJECT)) return;
        if (kind.equals(MODIFY)) {
            var result = Type.getReturnType(desc);
            require(result != Type.VOID_TYPE && handler.desc.equals(Type.getMethodDescriptor(result, result)),
                    "Wrong expression modifier descriptor: " + handler.name);
            return;
        }
        for (var hit : ordinal < 0 ? hits : List.of(hits.get(ordinal))) {
            var expected = new ArrayList<Type>();
            if (hit.getOpcode() != Opcodes.INVOKESTATIC) expected.add(Type.getObjectType(owner));
            expected.addAll(List.of(Type.getArgumentTypes(desc)));
            if (kind.equals(WRAP)) expected.add(Type.getObjectType("com/llamalad7/mixinextras/injector/wrapoperation/Operation"));
            var actual = Type.getArgumentTypes(handler.desc);
            require(Type.getReturnType(handler.desc).equals(Type.getReturnType(desc)) && actual.length >= expected.size()
                    && expected.equals(List.of(Arrays.copyOf(actual, expected.size()))), "Wrong operation descriptors: " + handler.name + handler.desc);
            var captured = Arrays.copyOfRange(actual, expected.size(), actual.length);
            require(captured.length <= targetArgs.length && Arrays.equals(captured, Arrays.copyOf(targetArgs, captured.length)), "Wrong captured target arguments: " + handler.name);
        }
    }

    private static void sameStatic(int a, int b, String member) {
        require((a & Opcodes.ACC_STATIC) == (b & Opcodes.ACC_STATIC), "Static/instance mismatch: " + member);
    }

    private static FieldNode findField(ClassNode owner, String name, String desc, Classes classes) throws Exception {
        for (var field : owner.fields) if (field.name.equals(name) && field.desc.equals(desc)) return field;
        var parent = classes.get(owner.superName);
        return parent == null ? null : findField(parent, name, desc, classes);
    }

    private static MethodNode findMethod(ClassNode owner, String name, String desc, Classes classes) throws Exception {
        for (var method : owner.methods) if (method.name.equals(name) && method.desc.equals(desc)) return method;
        if (name.startsWith("<")) return null;
        var parents = new ArrayList<>(owner.interfaces);
        if (owner.superName != null) parents.add(owner.superName);
        for (String parentName : parents) {
            var parent = classes.get(parentName);
            if (parent != null) {
                var method = findMethod(parent, name, desc, classes);
                if (method != null) return method;
            }
        }
        return null;
    }

    private static List<AnnotationNode> annotations(MethodNode method) {
        var result = new ArrayList<AnnotationNode>();
        if (method.visibleAnnotations != null) result.addAll(method.visibleAnnotations);
        if (method.invisibleAnnotations != null) result.addAll(method.invisibleAnnotations);
        return result;
    }

    private static AnnotationNode annotation(List<AnnotationNode> annotations, String desc) {
        return annotations == null ? null : annotations.stream().filter(a -> a.desc.equals(desc)).findFirst().orElse(null);
    }

    private static Object value(AnnotationNode annotation, String key) {
        if (annotation == null || annotation.values == null) return null;
        for (int i = 0; i < annotation.values.size(); i += 2)
            if (annotation.values.get(i).equals(key)) return annotation.values.get(i + 1);
        return null;
    }

    private static List<?> list(AnnotationNode annotation, String key) {
        var value = value(annotation, key);
        return value == null ? List.of() : value instanceof List<?> list ? list : List.of(value);
    }

    private static String read(JarFile jar, String name) throws IOException {
        var entry = jar.getJarEntry(name);
        require(entry != null, "Missing JAR entry: " + name);
        try (var in = jar.getInputStream(entry)) { return new String(in.readAllBytes(), StandardCharsets.UTF_8); }
    }

    private static ClassNode readClass(JarFile jar, String name) throws IOException {
        var entry = jar.getJarEntry(name + ".class");
        require(entry != null, "Missing class in distribution: " + name);
        try (var in = jar.getInputStream(entry)) { return parse(in); }
    }

    private static ClassNode parse(InputStream in) throws IOException {
        var result = new ClassNode();
        new ClassReader(in).accept(result, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return result;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    static final class Classes implements AutoCloseable {
        private final List<JarFile> jars = new ArrayList<>();
        private final List<Path> directories = new ArrayList<>();
        private final Map<String, ClassNode> cache = new HashMap<>();

        Classes(List<Path> paths) throws IOException {
            for (var path : paths) {
                if (Files.isDirectory(path)) directories.add(path);
                else if (path.toString().endsWith(".jar")) jars.add(new JarFile(path.toFile()));
            }
        }

        ClassNode get(String name) throws IOException {
            if (name == null) return null;
            if (cache.containsKey(name)) return cache.get(name);
            for (var directory : directories) {
                var path = directory.resolve(name + ".class");
                if (Files.isRegularFile(path)) {
                    try (var in = Files.newInputStream(path)) { var node = parse(in); cache.put(name, node); return node; }
                }
            }
            for (var jar : jars) {
                var entry = jar.getJarEntry(name + ".class");
                if (entry != null) {
                    try (var in = jar.getInputStream(entry)) { var node = parse(in); cache.put(name, node); return node; }
                }
            }
            try (var in = ClassLoader.getPlatformClassLoader().getResourceAsStream(name + ".class")) {
                var node = in == null ? null : parse(in);
                cache.put(name, node);
                return node;
            }
        }

        @Override public void close() throws IOException { for (var jar : jars) jar.close(); }
    }
}
