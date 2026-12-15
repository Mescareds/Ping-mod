package com.example.pingmod.mixin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

import com.example.pingmod.PingMod;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;

public final class SectionGraphStorageAccessor {
    private static volatile Field sectionToNodeMapField;
    private static volatile Method sectionNodeLookup;
    private static volatile boolean fieldLookupAttempted;
    private static volatile boolean methodLookupAttempted;
    private static final AtomicBoolean WARNED = new AtomicBoolean();

    private SectionGraphStorageAccessor() {
    }

    public static Object pingmod$getSectionToNodeMap(Object storage) {
        if (storage == null) {
            return null;
        }

        Field field = sectionToNodeMapField;
        if (!fieldLookupAttempted) {
            synchronized (SectionGraphStorageAccessor.class) {
                if (!fieldLookupAttempted) {
                    try {
                        field = storage.getClass().getDeclaredField("sectionToNodeMap");
                        if (!field.trySetAccessible()) {
                            field = null;
                        }
                    } catch (ReflectiveOperationException | RuntimeException exception) {
                        field = null;
                    }
                    sectionToNodeMapField = field;
                    fieldLookupAttempted = true;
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

    /**
     * Returns true on lookup failure so the optimization fails open and never
     * hides a section just because a private implementation detail changed.
     */
    public static boolean pingmod$hasNode(Object nodeMap, SectionRenderDispatcher.RenderSection section) {
        if (nodeMap == null) {
            return true;
        }

        Method method = sectionNodeLookup;
        if (!methodLookupAttempted) {
            synchronized (SectionGraphStorageAccessor.class) {
                if (!methodLookupAttempted) {
                    try {
                        method = nodeMap.getClass().getDeclaredMethod(
                            "get", SectionRenderDispatcher.RenderSection.class
                        );
                        if (!method.trySetAccessible()) {
                            method = null;
                        }
                    } catch (ReflectiveOperationException | RuntimeException exception) {
                        method = null;
                    }
                    sectionNodeLookup = method;
                    methodLookupAttempted = true;
                }
            }
        }

        method = sectionNodeLookup;
        if (method == null) {
            warnOnce(null);
            return true;
        }

        try {
            return method.invoke(nodeMap, section) != null;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            warnOnce(exception);
            return true;
        }
    }

    private static void warnOnce(Throwable cause) {
        if (WARNED.compareAndSet(false, true)) {
            PingMod.LOGGER.warn(
                "Camera-culling ray cache could not access the section graph; visibility checks will fail open.",
                cause
            );
        }
    }
}
