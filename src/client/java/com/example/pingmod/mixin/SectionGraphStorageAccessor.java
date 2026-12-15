package com.example.pingmod.mixin;

import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicBoolean;

import com.example.pingmod.PingMod;

/**
 * Reads the private graph-storage map without declaring an accessor with the
 * wrong JVM descriptor. The map's concrete nested type is private and differs
 * from Object, so a normal Object-returning @Accessor fails mixin validation.
 */
public final class SectionGraphStorageAccessor {
    private static volatile Field sectionToNodeMapField;
    private static volatile boolean lookupAttempted;
    private static final AtomicBoolean WARNED = new AtomicBoolean();

    private SectionGraphStorageAccessor() {
    }

    public static Object pingmod$getSectionToNodeMap(Object storage) {
        if (storage == null) {
            return null;
        }

        Field field = sectionToNodeMapField;
        if (!lookupAttempted) {
            synchronized (SectionGraphStorageAccessor.class) {
                if (!lookupAttempted) {
                    try {
                        field = storage.getClass().getDeclaredField("sectionToNodeMap");
                        if (!field.trySetAccessible()) {
                            field = null;
                        }
                    } catch (ReflectiveOperationException | RuntimeException exception) {
                        field = null;
                    }
                    sectionToNodeMapField = field;
                    lookupAttempted = true;
                }
            }
        }

        field = sectionToNodeMapField;
        if (field == null) {
            warnOnce(null);
            return null;
        }

        try {
            return field.get(storage);
        } catch (IllegalAccessException | RuntimeException exception) {
            warnOnce(exception);
            return null;
        }
    }

    private static void warnOnce(Throwable cause) {
        if (WARNED.compareAndSet(false, true)) {
            PingMod.LOGGER.warn(
                "Camera-culling ray cache could not access the section graph; vanilla visibility will be used.",
                cause
            );
        }
    }
}
