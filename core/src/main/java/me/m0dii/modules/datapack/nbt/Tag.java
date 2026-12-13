package me.m0dii.modules.datapack.nbt;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One NBT value. Compounds keep their keys in file order; lists remember the type of their elements. */
public final class Tag {
    public enum Type {
        END, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, BYTE_ARRAY, STRING, LIST, COMPOUND, INT_ARRAY, LONG_ARRAY;

        public static Type of(int id) {
            return id >= 0 && id < values().length ? values()[id] : null;
        }

        public String label() {
            return switch (this) {
                case BYTE_ARRAY -> "byte[]";
                case INT_ARRAY -> "int[]";
                case LONG_ARRAY -> "long[]";
                default -> name().toLowerCase(java.util.Locale.ROOT);
            };
        }
    }

    public final Type type;
    /** Byte, Short, Integer, Long, Float, Double, byte[], String, List&lt;Tag&gt;, Map&lt;String, Tag&gt;, int[] or long[]. */
    public Object value;
    /** For lists: the type of every element; END while the list is empty and untyped. */
    public Type listType = Type.END;

    private Tag(Type type, Object value) {
        this.type = type;
        this.value = value;
    }

    public static Tag ofByte(int value) {
        return new Tag(Type.BYTE, (byte) value);
    }

    public static Tag ofShort(int value) {
        return new Tag(Type.SHORT, (short) value);
    }

    public static Tag ofInt(int value) {
        return new Tag(Type.INT, value);
    }

    public static Tag ofLong(long value) {
        return new Tag(Type.LONG, value);
    }

    public static Tag ofFloat(float value) {
        return new Tag(Type.FLOAT, value);
    }

    public static Tag ofDouble(double value) {
        return new Tag(Type.DOUBLE, value);
    }

    public static Tag ofString(String value) {
        return new Tag(Type.STRING, value);
    }

    public static Tag ofBytes(byte[] value) {
        return new Tag(Type.BYTE_ARRAY, value);
    }

    public static Tag ofInts(int[] value) {
        return new Tag(Type.INT_ARRAY, value);
    }

    public static Tag ofLongs(long[] value) {
        return new Tag(Type.LONG_ARRAY, value);
    }

    public static Tag compound() {
        return new Tag(Type.COMPOUND, new LinkedHashMap<String, Tag>());
    }

    public static Tag list(Type elementType) {
        Tag tag = new Tag(Type.LIST, new ArrayList<Tag>());
        tag.listType = elementType;
        return tag;
    }

    /** A new tag of the given type with a neutral value, for "add" actions. */
    public static Tag empty(Type type) {
        return switch (type) {
            case BYTE -> ofByte(0);
            case SHORT -> ofShort(0);
            case INT -> ofInt(0);
            case LONG -> ofLong(0);
            case FLOAT -> ofFloat(0);
            case DOUBLE -> ofDouble(0);
            case STRING -> ofString("");
            case BYTE_ARRAY -> ofBytes(new byte[0]);
            case INT_ARRAY -> ofInts(new int[0]);
            case LONG_ARRAY -> ofLongs(new long[0]);
            case LIST -> list(Type.END);
            case COMPOUND -> compound();
            case END -> throw new IllegalArgumentException("END has no value");
        };
    }

    @SuppressWarnings("unchecked")
    public Map<String, Tag> map() {
        return (Map<String, Tag>) value;
    }

    @SuppressWarnings("unchecked")
    public List<Tag> items() {
        return (List<Tag>) value;
    }

    public boolean isContainer() {
        return type == Type.COMPOUND || type == Type.LIST;
    }

    public Tag get(String key) {
        return type == Type.COMPOUND ? map().get(key) : null;
    }

    public String string(String key, String fallback) {
        Tag tag = get(key);
        return tag != null && tag.type == Type.STRING ? (String) tag.value : fallback;
    }

    /** Whole-number value of any numeric tag, or {@code fallback}. */
    public long number(long fallback) {
        return value instanceof Number n && type != Type.FLOAT && type != Type.DOUBLE ? n.longValue() : fallback;
    }

    public int size() {
        return switch (type) {
            case COMPOUND -> map().size();
            case LIST -> items().size();
            case BYTE_ARRAY -> ((byte[]) value).length;
            case INT_ARRAY -> ((int[]) value).length;
            case LONG_ARRAY -> ((long[]) value).length;
            default -> 0;
        };
    }

    public Tag deepCopy() {
        Tag copy = switch (type) {
            case COMPOUND -> {
                Tag c = compound();
                map().forEach((k, v) -> c.map().put(k, v.deepCopy()));
                yield c;
            }
            case LIST -> {
                Tag l = list(listType);
                items().forEach(v -> l.items().add(v.deepCopy()));
                yield l;
            }
            case BYTE_ARRAY -> ofBytes(((byte[]) value).clone());
            case INT_ARRAY -> ofInts(((int[]) value).clone());
            case LONG_ARRAY -> ofLongs(((long[]) value).clone());
            default -> new Tag(type, value);
        };
        copy.listType = listType;
        return copy;
    }

    /** A short description for a tree row: the value for simple tags, a count for containers. */
    public String summary() {
        return switch (type) {
            case COMPOUND -> size() + (size() == 1 ? " entry" : " entries");
            case LIST -> size() + (size() == 1 ? " item" : " items") + " of " + listType.label();
            case BYTE_ARRAY, INT_ARRAY, LONG_ARRAY -> size() + " values";
            case STRING -> "\"" + value + "\"";
            default -> Snbt.format(this, false);
        };
    }

    @Override
    public String toString() {
        return Snbt.format(this, false);
    }
}
