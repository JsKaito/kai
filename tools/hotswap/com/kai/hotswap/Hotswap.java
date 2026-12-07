package com.kai.hotswap;

import com.sun.tools.attach.VirtualMachine;
import com.sun.tools.attach.VirtualMachineDescriptor;
import java.io.IOException;
import java.lang.instrument.ClassDefinition;
import java.lang.instrument.Instrumentation;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Puts changed mod classes into the game while it is open, without restarting it (the "hotswap" Gradle task).
 *
 * As a program ({@link #main}) it finds the game started from the given profile folder, attaches to it and loads this
 * same jar into it as an agent. As the agent ({@link #agentmain}) it replaces the code of the loaded classes with the
 * class files in the work folder and writes what happened in result.txt.
 *
 * The JVM only lets the code inside methods change: a class with a new or removed method or field, a new class or a
 * changed resource (pictures, the repo files) still needs the game to restart. Then nothing goes in (and classes sent
 * before go back to the code the game started with): half of a change could call code the game doesn't have.
 */
public final class Hotswap {
    private Hotswap() {}

    /** Arguments: the agent jar, the work folder (with classes/ inside), the profile folder of the game and the jar it loaded. */
    public static void main(String[] args) {
        try {
            run(args);
        } catch (Exception e) {
            System.out.println("Hotswap: failed (" + e + "), restart the game to get the changes.");
        }
    }

    private static void run(String[] args) throws Exception {
        Path agent = Path.of(args[0]).toAbsolutePath();
        Path work = Path.of(args[1]).toAbsolutePath();
        String profile = normalize(args[2]);
        Path classes = work.resolve("classes");
        if (!Files.isDirectory(classes) || count(classes) == 0) {
            System.out.println("Hotswap: no code changes to send to the game.");
            return;
        }
        // All or nothing: code that calls a method another class doesn't have yet in the game would crash it. If any
        // class changed more than its code, the game goes back to the code it started with until it is restarted.
        Path jar = Path.of(args[3]);
        List<String> blockers = new ArrayList<>();
        Map<Path, byte[]> original = new HashMap<>();
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(jar.toFile()); Stream<Path> walk = Files.walk(classes)) {
            for (Path file : walk.filter(p -> p.toString().endsWith(".class")).toList()) {
                String rel = classes.relativize(file).toString().replace('\\', '/');
                java.util.zip.ZipEntry entry = zip.getEntry(rel);
                String name = rel.substring(0, rel.length() - 6).replace('/', '.');
                if (entry == null) {
                    blockers.add(name + " (new class)");
                    continue;
                }
                byte[] old;
                try (var in = zip.getInputStream(entry)) {
                    old = in.readAllBytes();
                }
                original.put(file, old);
                String why = schemaChange(old, Files.readAllBytes(file));
                if (why != null) blockers.add(name + " (" + why + ")");
            }
        }
        boolean restore = !blockers.isEmpty();
        if (restore) {
            System.out.println("Hotswap: these changed more than their code, restart the game to get the changes:");
            for (String b : blockers) System.out.println("  !!  " + b);
            System.out.println("Hotswap: nothing new goes in; the game keeps (or goes back to) the code it started with.");
            for (Map.Entry<Path, byte[]> e : original.entrySet()) Files.write(e.getKey(), e.getValue());
        }
        VirtualMachineDescriptor game = null;
        for (VirtualMachineDescriptor vm : VirtualMachine.list()) {
            // This program has the profile in its arguments too
            if (vm.id().equals(String.valueOf(ProcessHandle.current().pid()))) continue;
            if (normalize(vm.displayName()).contains(profile)) {
                game = vm;
                break;
            }
        }
        if (game == null) {
            System.out.println("Hotswap: the game of " + args[2] + " is not open.");
            return;
        }
        Path result = work.resolve("result.txt");
        Files.deleteIfExists(result);
        VirtualMachine vm = VirtualMachine.attach(game);
        try {
            vm.loadAgent(agent.toString(), work.toString());
        } finally {
            vm.detach();
        }
        if (restore) {
            System.out.println("Hotswap: the game is back on the code it started with.");
            return;
        }
        System.out.println(Files.exists(result) ? Files.readString(result) : "Hotswap: the game said nothing back.");
    }

    /** Why [now] can't replace [old] in a running game (methods, fields or parents changed), or null when it can. */
    private static String schemaChange(byte[] old, byte[] now) {
        var a = java.lang.classfile.ClassFile.of().parse(old);
        var b = java.lang.classfile.ClassFile.of().parse(now);
        if (!a.superclass().equals(b.superclass())) return "parent class changed";
        if (!names(a.interfaces()).equals(names(b.interfaces()))) return "interfaces changed";
        if (a.flags().flagsMask() != b.flags().flagsMask()) return "modifiers changed";
        java.util.Set<String> am = new java.util.TreeSet<>(), bm = new java.util.TreeSet<>();
        for (var m : a.methods()) am.add(m.methodName().stringValue() + m.methodType().stringValue() + "/" + m.flags().flagsMask());
        for (var m : b.methods()) bm.add(m.methodName().stringValue() + m.methodType().stringValue() + "/" + m.flags().flagsMask());
        if (!am.equals(bm)) {
            java.util.Set<String> added = new java.util.TreeSet<>(bm);
            added.removeAll(am);
            java.util.Set<String> removed = new java.util.TreeSet<>(am);
            removed.removeAll(bm);
            return (added.isEmpty() ? "" : "added " + shortNames(added)) + (added.isEmpty() || removed.isEmpty() ? "" : ", ") + (removed.isEmpty() ? "" : "removed " + shortNames(removed));
        }
        java.util.Set<String> af = new java.util.TreeSet<>(), bf = new java.util.TreeSet<>();
        for (var f : a.fields()) af.add(f.fieldName().stringValue() + ":" + f.fieldType().stringValue() + "/" + f.flags().flagsMask());
        for (var f : b.fields()) bf.add(f.fieldName().stringValue() + ":" + f.fieldType().stringValue() + "/" + f.flags().flagsMask());
        if (!af.equals(bf)) return "fields changed";
        return null;
    }

    private static String shortNames(java.util.Set<String> methods) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        for (String m : methods) out.add(m.substring(0, m.indexOf('(')) + "()");
        return String.join(", ", out);
    }

    private static List<String> names(List<java.lang.classfile.constantpool.ClassEntry> list) {
        List<String> out = new ArrayList<>();
        for (var e : list) out.add(e.asInternalName());
        out.sort(null);
        return out;
    }

    public static void agentmain(String args, Instrumentation inst) throws IOException {
        Path work = Path.of(args);
        Path classes = work.resolve("classes");
        Map<String, Path> files = new HashMap<>();
        try (Stream<Path> walk = Files.walk(classes)) {
            walk.filter(p -> p.toString().endsWith(".class")).forEach(p -> {
                String rel = classes.relativize(p).toString().replace('\\', '/');
                files.put(rel.substring(0, rel.length() - 6).replace('/', '.'), p);
            });
        }
        List<String> done = new ArrayList<>(), failed = new ArrayList<>();
        Map<String, Boolean> loaded = new HashMap<>();
        for (Class<?> c : inst.getAllLoadedClasses()) {
            Path file = files.get(c.getName());
            if (file == null || !inst.isModifiableClass(c)) continue;
            loaded.put(c.getName(), true);
            try {
                inst.redefineClasses(new ClassDefinition(c, Files.readAllBytes(file)));
                done.add(c.getName());
            } catch (Throwable e) {
                failed.add(c.getName() + " (" + e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage()) + ")");
            }
        }
        StringBuilder out = new StringBuilder();
        out.append("Hotswap: ").append(done.size()).append(" classes updated in the game.\n");
        for (String name : done) out.append("  ok  ").append(name).append('\n');
        if (!failed.isEmpty()) {
            out.append("Hotswap: these changed more than their code (new or removed methods or fields), restart the game for them:\n");
            for (String f : failed) out.append("  !!  ").append(f).append('\n');
        }
        // Classes the game has not loaded yet: the ones that exist load the old code, new ones are not found
        List<String> notLoaded = new ArrayList<>();
        for (String name : files.keySet()) if (!loaded.containsKey(name)) notLoaded.add(name);
        if (!notLoaded.isEmpty()) {
            notLoaded.sort(null);
            out.append("Hotswap: not loaded in the game yet (new classes, or ones not used yet), they need a restart:\n");
            for (String name : notLoaded) out.append("  --  ").append(name).append('\n');
        }
        Files.writeString(work.resolve("result.txt"), out.toString(), StandardCharsets.UTF_8);
    }

    private static long count(Path dir) throws IOException {
        try (Stream<Path> walk = Files.walk(dir)) {
            return walk.filter(p -> p.toString().endsWith(".class")).count();
        }
    }

    private static String normalize(String path) {
        return path.replace('\\', '/').toLowerCase();
    }
}
