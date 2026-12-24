/*
 * SPDX-FileCopyrightText: 2026 ZeroOne OS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.internal.util;

import android.annotation.Hide;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import sun.misc.Unsafe;

/**
 * Writes static fields such as {@link android.os.Build#MODEL} in the calling process.
 *
 * <p>Since Android 17 ART refuses {@link Field#set} on {@code static final} fields once the app
 * targets an SDK above 36 ("Cannot set public static final field"), which covers Play services
 * and the Play Store. A static field lives in its declaring {@link Class} object at the offset
 * ART gives it, so the value is stored there with {@link Unsafe}, which keeps the GC write
 * barrier. Only this process's copy of the class changes.
 */
@Hide
public final class StaticFieldWriter {

    private static volatile Method sGetOffset;

    private StaticFieldWriter() {}

    /**
     * Sets a static field to {@code value} (a boxed value for a primitive field).
     *
     * @throws ReflectiveOperationException when the field cannot be written
     */
    public static void set(Field field, Object value) throws ReflectiveOperationException {
        if (!Modifier.isStatic(field.getModifiers())) {
            throw new IllegalArgumentException(field + " is not static");
        }
        field.setAccessible(true);
        try {
            field.set(null, value);
            return;
        } catch (IllegalAccessException e) {
            // static final on Android 17 and later: store it directly below.
        } finally {
            field.setAccessible(false);
        }
        unsafeSet(field, value);
    }

    private static void unsafeSet(Field field, Object value) throws ReflectiveOperationException {
        Method getOffset = sGetOffset;
        if (getOffset == null) {
            getOffset = Field.class.getDeclaredMethod("getOffset");
            sGetOffset = getOffset;
        }
        final long offset = ((Integer) getOffset.invoke(field)).longValue();
        final Class<?> base = field.getDeclaringClass();
        final Class<?> type = field.getType();
        final Unsafe unsafe = Unsafe.getUnsafe();
        if (type == int.class) {
            unsafe.putInt(base, offset, (Integer) value);
        } else if (type == long.class) {
            unsafe.putLong(base, offset, (Long) value);
        } else if (type == boolean.class) {
            unsafe.putBoolean(base, offset, (Boolean) value);
        } else if (!type.isPrimitive()) {
            if (value != null && !type.isInstance(value)) {
                throw new IllegalArgumentException(
                        value.getClass().getName() + " is not a " + type.getName());
            }
            unsafe.putObject(base, offset, value);
        } else {
            throw new IllegalArgumentException("Unsupported field type " + type.getName());
        }
    }
}
