package me.m0dii.modules.packets;

import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Turns a packet into readable lines by reflection, so it works for modded packets too. Walks records and plain
 * objects to a limited depth and size, and never reads from a buffer: the packet is only looked at, not changed.
 */
public final class PacketFields {
    private static final int MAX_DEPTH = 4;
    private static final int MAX_NODES = 80;
    private static final int MAX_ITEMS = 8;
    private static final int MAX_TEXT = 160;

    private PacketFields() {
    }

    public static List<PacketLog.Field> of(Packet<?> packet) {
        Walker walker = new Walker();
        try {
            walker.add(0, "id", packet.type().id().toString());
            walker.members(0, packet);
            if (packet instanceof Record record) {
                promoteChannel(walker, record);
            }
        } catch (RuntimeException | LinkageError e) {
            walker.add(0, "error", "could not read fields: " + e.getClass().getSimpleName());
        }
        return walker.out;
    }

    /** Custom payload packets are filtered by channel, so it is added at the top as {@code channel}. */
    private static void promoteChannel(Walker walker, Record record) {
        for (RecordComponent component : record.getClass().getRecordComponents()) {
            if (component.getName().equals("payload")) {
                try {
                    Object payload = component.getAccessor().invoke(record);
                    if (payload instanceof CustomPacketPayload custom) {
                        walker.out.add(1, new PacketLog.Field(0, "channel", custom.type().id().toString()));
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // the payload is still shown below
                }
            }
        }
    }

    private static final class Walker {
        private final List<PacketLog.Field> out = new ArrayList<>();
        private final Set<Object> seen = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        private int nodes;

        void add(int depth, String name, String value) {
            if (nodes++ < MAX_NODES) {
                out.add(new PacketLog.Field(depth, name, value));
            } else if (nodes == MAX_NODES + 1) {
                out.add(new PacketLog.Field(0, "…", "more fields not shown"));
            }
        }

        void members(int depth, Object owner) {
            if (!seen.add(owner)) {
                return;
            }
            if (owner instanceof Record record) {
                for (RecordComponent component : record.getClass().getRecordComponents()) {
                    try {
                        var accessor = component.getAccessor();
                        accessor.trySetAccessible();
                        value(depth, component.getName(), accessor.invoke(record));
                    } catch (ReflectiveOperationException | RuntimeException e) {
                        add(depth, component.getName(), "<unreadable>");
                    }
                }
                return;
            }
            for (Class<?> type = owner.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
                for (Field field : type.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                        continue;
                    }
                    try {
                        if (!field.trySetAccessible()) {
                            continue;
                        }
                        value(depth, field.getName(), field.get(owner));
                    } catch (ReflectiveOperationException | RuntimeException e) {
                        add(depth, field.getName(), "<unreadable>");
                    }
                }
            }
        }

        void value(int depth, String name, Object value) {
            if (value == null) {
                add(depth, name, "null");
            } else if (value instanceof Optional<?> optional) {
                if (optional.isPresent()) {
                    value(depth, name, optional.get());
                } else {
                    add(depth, name, "empty");
                }
            } else if (value.getClass().isArray() && !(value instanceof byte[])) {
                int length = Array.getLength(value);
                add(depth, name, length + " items");
                for (int i = 0; i < Math.min(length, MAX_ITEMS) && depth < MAX_DEPTH; i++) {
                    value(depth + 1, "[" + i + "]", Array.get(value, i));
                }
            } else if (value instanceof Collection<?> collection) {
                add(depth, name, collection.size() + " items");
                int shown = 0;
                for (Object item : collection) {
                    if (shown++ >= MAX_ITEMS || depth >= MAX_DEPTH) {
                        break;
                    }
                    value(depth + 1, "[" + (shown - 1) + "]", item);
                }
            } else if (value instanceof Map<?, ?> map) {
                add(depth, name, map.size() + " entries");
                int shown = 0;
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    if (shown++ >= MAX_ITEMS || depth >= MAX_DEPTH) {
                        break;
                    }
                    value(depth + 1, text(entry.getKey()), entry.getValue());
                }
            } else if (isLeaf(value)) {
                add(depth, name, text(value));
            } else if (depth >= MAX_DEPTH) {
                add(depth, name, text(value));
            } else {
                add(depth, name, value.getClass().getSimpleName());
                members(depth + 1, value);
            }
        }
    }

    private static boolean isLeaf(Object value) {
        return value instanceof Number || value instanceof Boolean || value instanceof CharSequence
                || value instanceof Character || value instanceof Enum<?> || value instanceof byte[]
                || value instanceof UUID || value instanceof BlockPos || value instanceof Vec3
                || value instanceof ItemStack || value instanceof Component || value instanceof Holder<?>
                || value instanceof ByteBuf || value instanceof net.minecraft.resources.Identifier
                || value.getClass().getName().startsWith("java.")
                || value.getClass().getName().startsWith("net.minecraft.resources.ResourceKey");
    }

    /** One-line text for a value; long text is cut. */
    static String text(Object value) {
        String text;
        try {
            if (value == null) {
                text = "null";
            } else if (value instanceof BlockPos pos) {
                text = pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
            } else if (value instanceof Vec3 vec) {
                text = String.format(java.util.Locale.ROOT, "%.3f, %.3f, %.3f", vec.x, vec.y, vec.z);
            } else if (value instanceof ItemStack stack) {
                text = stack.isEmpty() ? "empty" : stack.getCount() + "x "
                        + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
            } else if (value instanceof Component component) {
                text = component.getString();
            } else if (value instanceof Holder<?> holder) {
                text = holder.getRegisteredName();
            } else if (value instanceof byte[] bytes) {
                text = bytes.length + " bytes" + hex(bytes);
            } else if (value instanceof ByteBuf buffer) {
                text = buffer.readableBytes() + " readable bytes";
            } else {
                text = String.valueOf(value);
            }
        } catch (RuntimeException e) {
            text = "<" + e.getClass().getSimpleName() + ">";
        }
        text = text.replace('\n', ' ').replace('\r', ' ');
        return text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) + "…" : text;
    }

    private static String hex(byte[] bytes) {
        if (bytes.length == 0) {
            return "";
        }
        StringBuilder out = new StringBuilder(": ");
        for (int i = 0; i < Math.min(bytes.length, 16); i++) {
            out.append(String.format("%02x", bytes[i])).append(' ');
        }
        return out.toString().trim() + (bytes.length > 16 ? " …" : "");
    }
}
