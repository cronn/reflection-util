package de.cronn.reflection.util;

/**
 * A getter, typically given as method reference such as {@code MyBean::getName}. It is not meant to
 * be invoked by the caller: the library invokes it on a proxy to find out which getter it calls.
 *
 * @param <T> the bean type
 * @param <V> the property type
 */
@FunctionalInterface
public interface TypedPropertyGetter<T, V> {
  /**
   * Calls the getter.
   *
   * @param bean the bean to read from
   * @return the property value
   */
  V get(T bean);
}
