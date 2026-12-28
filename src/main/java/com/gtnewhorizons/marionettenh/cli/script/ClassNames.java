package com.gtnewhorizons.marionettenh.cli.script;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/** The names in a class file: its parents, its members and what its constant pool refers to, and changing them. */
final class ClassNames {

    static final int UTF8 = 1;
    static final int FIELD = 9;
    static final int METHOD = 10;
    static final int INTERFACE_METHOD = 11;
    static final int INVOKE_DYNAMIC = 18;

    private static final int NAME_AND_TYPE = 12;
    private static final int COUNT_OFFSET = 8;
    private static final int FIRST_ENTRY_OFFSET = 10;

    final String name;
    /** Null for java.lang.Object. */
    final String superName;
    final List<String> interfaces = new ArrayList<>();
    final List<Member> members = new ArrayList<>();

    private final byte[] file;
    private final int[] offsets;
    private final int end;
    private final ByteArrayOutputStream added = new ByteArrayOutputStream();
    private int addedCount;

    static final class Member {

        final String name;
        final String descriptor;
        final boolean isMethod;
        /** Where the file has the constant pool index of the name. */
        final int nameOffset;

        Member(String name, String descriptor, boolean isMethod, int nameOffset) {
            this.name = name;
            this.descriptor = descriptor;
            this.isMethod = isMethod;
            this.nameOffset = nameOffset;
        }
    }

    ClassNames(byte[] classFile) {
        file = classFile.clone();
        offsets = new int[readShort(COUNT_OFFSET)];
        int position = FIRST_ENTRY_OFFSET;
        for (int i = 1; i < offsets.length; i++) {
            offsets[i] = position;
            int tag = file[position];
            position += entryLength(tag, position);
            // A long or a double takes two indices
            if (tag == 5 || tag == 6) i++;
        }
        end = position;

        name = className(readShort(end + 2));
        int superIndex = readShort(end + 4);
        superName = superIndex == 0 ? null : className(superIndex);
        int interfaceCount = readShort(end + 6);
        position = end + 8;
        for (int i = 0; i < interfaceCount; i++, position += 2) interfaces.add(className(readShort(position)));
        position = readMembers(position, false);
        readMembers(position, true);
    }

    private int entryLength(int tag, int position) {
        return switch (tag) {
            case UTF8 -> 3 + readShort(position + 1);
            case 3, 4, FIELD, METHOD, INTERFACE_METHOD, NAME_AND_TYPE, 17, INVOKE_DYNAMIC -> 5;
            case 5, 6 -> 9;
            case 7, 8, 16, 19, 20 -> 3;
            case 15 -> 4;
            default -> throw new IllegalArgumentException("unknown constant pool tag " + tag);
        };
    }

    private int readMembers(int start, boolean isMethod) {
        int position = start + 2;
        for (int left = readShort(start); left > 0; left--) {
            members
                .add(new Member(text(readShort(position + 2)), text(readShort(position + 4)), isMethod, position + 2));
            int attributes = readShort(position + 6);
            position += 8;
            for (int i = 0; i < attributes; i++) {
                position += 6 + (readShort(position + 2) << 16 | readShort(position + 4));
            }
        }
        return position;
    }

    /** The class file with each func_ and field_ name replaced. A string constant of the same text changes too. */
    byte[] renamed(UnaryOperator<String> rename) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(file.length);
        int copied = 0;
        for (int i = 1; i < offsets.length; i++) {
            if (tag(i) != UTF8) continue;
            int length = readShort(offsets[i] + 1);
            if (length == 0 || file[offsets[i] + 3] != 'f') continue;
            String text = text(i);
            String renamed = rename.apply(text);
            if (renamed.equals(text)) continue;
            out.write(file, copied, offsets[i] - copied);
            writeText(out, renamed);
            copied = offsets[i] + 3 + length;
        }
        out.write(file, copied, file.length - copied);
        return out.toByteArray();
    }

    int size() {
        return offsets.length;
    }

    /** The tag of an entry, or 0 for the second index of a long or a double. */
    int tag(int index) {
        return offsets[index] == 0 ? 0 : file[offsets[index]];
    }

    String text(int index) {
        return new String(file, offsets[index] + 3, readShort(offsets[index] + 1), StandardCharsets.UTF_8);
    }

    private String className(int index) {
        return text(readShort(offsets[index] + 1));
    }

    String owner(int reference) {
        return className(readShort(offsets[reference] + 1));
    }

    String referenceName(int reference) {
        return text(readShort(offsets[nameAndType(reference)] + 1));
    }

    String referenceDescriptor(int reference) {
        return text(readShort(offsets[nameAndType(reference)] + 3));
    }

    private int nameAndType(int reference) {
        return readShort(offsets[reference] + 3);
    }

    /** Gives one reference a name of its own, as other references can share its old entry. */
    void renameReference(int reference, String newName) {
        int descriptor = readShort(offsets[nameAndType(reference)] + 3);
        int nameIndex = addText(newName);
        added.write(NAME_AND_TYPE);
        writeShort(added, nameIndex);
        writeShort(added, descriptor);
        setShort(offsets[reference] + 3, offsets.length + addedCount++);
    }

    void renameMember(Member member, String newName) {
        setShort(member.nameOffset, addText(newName));
    }

    /** The class file with the changes made to it. */
    byte[] toClassFile() {
        ByteArrayOutputStream out = new ByteArrayOutputStream(file.length + added.size());
        out.write(file, 0, COUNT_OFFSET);
        writeShort(out, offsets.length + addedCount);
        out.write(file, FIRST_ENTRY_OFFSET, end - FIRST_ENTRY_OFFSET);
        out.write(added.toByteArray(), 0, added.size());
        out.write(file, end, file.length - end);
        return out.toByteArray();
    }

    private int addText(String text) {
        writeText(added, text);
        return offsets.length + addedCount++;
    }

    private int readShort(int position) {
        return (file[position] & 0xFF) << 8 | file[position + 1] & 0xFF;
    }

    private void setShort(int position, int value) {
        file[position] = (byte) (value >> 8);
        file[position + 1] = (byte) value;
    }

    private static void writeText(ByteArrayOutputStream out, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        out.write(UTF8);
        writeShort(out, bytes.length);
        out.write(bytes, 0, bytes.length);
    }

    private static void writeShort(ByteArrayOutputStream out, int value) {
        out.write(value >> 8);
        out.write(value);
    }
}
