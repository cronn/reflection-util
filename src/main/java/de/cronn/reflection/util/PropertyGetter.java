package de.cronn.reflection.util;

/**
 * A getter of any type, typically given as method reference such as {@code MyBean::getName}.
 *
 * @param <T> the bean type
 */
@FunctionalInterface
public interface PropertyGetter<T> extends TypedPropertyGetter<T, Object> {}
