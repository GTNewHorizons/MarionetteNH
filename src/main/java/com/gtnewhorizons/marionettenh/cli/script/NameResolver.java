package com.gtnewhorizons.marionettenh.cli.script;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Puts the SRG names a real pack has into compiled scripts. Many members share an MCP name, so which SRG name it stands
 * for comes from the class that declares it: the owner of the reference, or the nearest of its parents.
 */
final class NameResolver {

    private final GameClasses game;
    private final McpNames names;
    private final Map<String, ClassNames> scripts = new HashMap<>();

    /** Takes every class of the script, by name with slashes, as they can extend each other. */
    NameResolver(GameClasses game, McpNames names, Map<String, byte[]> scriptFiles) {
        this.game = game;
        this.names = names;
        scriptFiles.forEach((name, file) -> scripts.put(name, new ClassNames(file)));
    }

    byte[] resolve(byte[] classFile) throws IOException {
        ClassNames script = new ClassNames(classFile);
        for (int i = 1; i < script.size(); i++) {
            int tag = script.tag(i);
            String owner;
            String descriptor;
            if (tag == ClassNames.FIELD || tag == ClassNames.METHOD || tag == ClassNames.INTERFACE_METHOD) {
                owner = script.owner(i);
                descriptor = script.referenceDescriptor(i);
            } else if (tag == ClassNames.INVOKE_DYNAMIC) {
                // A lambda is named after the method of the interface it returns, whose own descriptor isn't here
                String made = script.referenceDescriptor(i);
                made = made.substring(made.indexOf(')') + 1);
                if (!made.startsWith("L")) continue;
                owner = made.substring(1, made.length() - 1);
                descriptor = null;
            } else {
                continue;
            }
            String name = script.referenceName(i);
            String srg = find(owner, name, descriptor, tag != ClassNames.FIELD);
            if (srg != null && !srg.equals(name)) script.renameReference(i, srg);
        }
        for (ClassNames.Member member : script.members) {
            if (!member.isMethod || member.name.startsWith("<")) continue;
            String srg = findInParents(script, member.name, member.descriptor, true);
            if (srg != null && !srg.equals(member.name)) script.renameMember(member, srg);
        }
        return script.toClassFile();
    }

    /** Null when nothing declares it. A null descriptor is any. */
    private String find(String owner, String name, String descriptor, boolean isMethod) throws IOException {
        if (name.startsWith("<")) return null;
        ClassNames script = scripts.get(owner);
        if (script != null) {
            // A method that overrides one of the game's has its MCP name here, so the parents decide
            String inherited = isMethod ? findInParents(script, name, descriptor, true) : null;
            if (inherited != null) return inherited;
        }
        ClassNames type = script != null ? script : game.names(owner);
        if (type == null) return null;
        for (ClassNames.Member member : type.members) {
            if (member.isMethod == isMethod && (descriptor == null || member.descriptor.equals(descriptor))
                && names.readable(member.name)
                    .equals(name))
                return member.name;
        }
        return findInParents(type, name, descriptor, isMethod);
    }

    private String findInParents(ClassNames type, String name, String descriptor, boolean isMethod) throws IOException {
        if (type.superName != null) {
            String found = find(type.superName, name, descriptor, isMethod);
            if (found != null) return found;
        }
        for (String parent : type.interfaces) {
            String found = find(parent, name, descriptor, isMethod);
            if (found != null) return found;
        }
        return null;
    }
}
