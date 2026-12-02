package de.cronn.reflection.util;

import java.util.function.Function;

/** Internal: only public for use across packages. Not part of the API. */
public final class ClassValues {

  private ClassValues() {}

  /**
   * Creates a {@link ClassValue} that computes its values with the given function.
   *
   * @param mapper computes the value for a class on first access
   * @param <T> the value type
   * @return the class value
   */
  public static <T> ClassValue<T> create(Function<Class<?>, T> mapper) {
    return new ClassValue<>() {
      @Override
      protected T computeValue(Class<?> type) {
        return mapper.apply(type);
      }
    };
  }
}
