package de.cronn.reflection.util;

/**
 * A parameterless method without return value, typically given as method reference such as {@code
 * MyBean::reset}. It is not meant to be invoked by the caller: the library invokes it on a proxy to
 * find out which method it calls.
 *
 * @param <T> the bean type
 */
@FunctionalInterface
public interface VoidMethod<T> {
  /**
   * Calls the method.
   *
   * @param bean the bean to call the method on
   * @throws Exception if the method fails
   */
  void invoke(T bean) throws Exception;
}
