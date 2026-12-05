package me.m0dii.modules.packets;

import net.minecraft.core.BlockPos;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Builds a copy of a record packet with one value changed, so a captured packet can be tweaked and sent again.
 * Only records can be copied this way, and only simple values can be typed in.
 */
public final class PacketEdit {
    private PacketEdit() {
    }

    /** Names of the values that can be edited: the top-level record components of a simple type. */
    public static List<String> editable(Object packet) {
        List<String> names = new ArrayList<>();
        if (packet instanceof Record record) {
            for (RecordComponent component : record.getClass().getRecordComponents()) {
                if (supports(component.getType())) {
                    names.add(component.getName());
                }
            }
        }
        return names;
    }

    private static boolean supports(Class<?> type) {
        return type.isPrimitive() && type != char.class || type == String.class || type.isEnum()
                || type == BlockPos.class || type == Integer.class || type == Long.class || type == Double.class
                || type == Float.class || type == Boolean.class;
    }

    /** The packet with {@code component} set to the typed value. Throws {@link IllegalArgumentException} with a reason. */
    public static Object with(Object packet, String component, String text) {
        if (!(packet instanceof Record record)) {
            throw new IllegalArgumentException("This packet cannot be edited, only sent again.");
        }
        RecordComponent[] components = record.getClass().getRecordComponents();
        Class<?>[] types = new Class<?>[components.length];
        Object[] values = new Object[components.length];
        int target = -1;
        try {
            for (int i = 0; i < components.length; i++) {
                types[i] = components[i].getType();
                var accessor = components[i].getAccessor();
                accessor.trySetAccessible();
                values[i] = accessor.invoke(record);
                if (components[i].getName().equals(component)) {
                    target = i;
                }
            }
            if (target < 0 || !supports(types[target])) {
                throw new IllegalArgumentException(component + " cannot be edited.");
            }
            values[target] = parse(types[target], text.trim());
            Constructor<?> constructor = record.getClass().getDeclaredConstructor(types);
            constructor.trySetAccessible();
            return constructor.newInstance(values);
        } catch (InvocationTargetException e) {
            // The packet's own checks, such as a value that is out of range.
            Throwable cause = e.getCause() == null ? e : e.getCause();
            throw new IllegalArgumentException("Rejected: " + cause.getMessage());
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (e instanceof IllegalArgumentException illegal) {
                throw illegal;
            }
            throw new IllegalArgumentException("Could not rebuild the packet: " + e.getClass().getSimpleName());
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static Object parse(Class<?> type, String text) {
        try {
            if (type == int.class || type == Integer.class) {
                return Integer.parseInt(text);
            } else if (type == long.class || type == Long.class) {
                return Long.parseLong(text);
            } else if (type == short.class) {
                return Short.parseShort(text);
            } else if (type == byte.class) {
                return Byte.parseByte(text);
            } else if (type == float.class || type == Float.class) {
                return Float.parseFloat(text);
            } else if (type == double.class || type == Double.class) {
                return Double.parseDouble(text);
            } else if (type == boolean.class || type == Boolean.class) {
                if (!text.equalsIgnoreCase("true") && !text.equalsIgnoreCase("false")) {
                    throw new IllegalArgumentException("Type true or false.");
                }
                return Boolean.parseBoolean(text);
            } else if (type == String.class) {
                return text;
            } else if (type == BlockPos.class) {
                String[] parts = text.replace(",", " ").trim().split("\\s+");
                if (parts.length != 3) {
                    throw new IllegalArgumentException("Type three numbers, such as 10 64 -3.");
                }
                return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]));
            } else if (type.isEnum()) {
                for (Object constant : type.getEnumConstants()) {
                    if (((Enum) constant).name().equalsIgnoreCase(text)) {
                        return constant;
                    }
                }
                throw new IllegalArgumentException("Use one of " + java.util.Arrays.stream(type.getEnumConstants())
                        .map(c -> ((Enum<?>) c).name().toLowerCase(Locale.ROOT)).toList());
            }
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("\"" + text + "\" is not a valid " + type.getSimpleName().toLowerCase(Locale.ROOT) + ".");
        }
        throw new IllegalArgumentException("Cannot edit " + type.getSimpleName() + ".");
    }
}
