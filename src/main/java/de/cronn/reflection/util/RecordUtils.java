package de.cronn.reflection.util;

import de.cronn.reflection.util.immutable.ImmutableProxy;
import java.lang.reflect.Constructor;
import java.util.function.Function;

/** Utilities for records. */
public final class RecordUtils {

  private static final ClassValue<Boolean> recordImmutabilityCache =
      ClassValues.create(recordClass -> {
        return RecordSupport.getRecordComponents(recordClass)
            .allMatch(recordComponent -> ImmutableProxy.isImmutable(recordComponent.getType()));
      });

  private RecordUtils() {}

  /**
   * Checks whether the types of all record components are immutable, see {@link
   * ImmutableProxy#isImmutable(Class)}. The result is cached per class.
   *
   * @param recordClass the record class to check
   * @return {@code true} if no component can be modified, so that instances need no wrapping
   */
  public static boolean hasOnlyImmutableRecordComponents(Class<?> recordClass) {
    return recordImmutabilityCache.get(recordClass);
  }

  /**
   * Creates a new record of the same {@linkplain ClassUtils#getRealClass(Object) real class} with
   * every component value replaced by its mapped value.
   *
   * @param record the record to clone, not {@code null}
   * @param valueMapping maps each component value, which may be {@code null}, to the value for the
   *     clone
   * @param <T> the record type
   * @return the new record
   * @throws ReflectionRuntimeException if the record cannot be instantiated
   */
  public static <T> T cloneRecord(T record, Function<Object, Object> valueMapping) {
    Object[] values =
        RecordSupport.getRecordComponents(record.getClass())
            .map(recordComponent -> {
              try {
                Object value = recordComponent.getAccessor().invoke(record);
                return valueMapping.apply(value);
              } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
              }
            })
            .toArray(Object[]::new);
    try {
      Constructor<T> recordConstructor =
          RecordSupport.getRecordConstructor(ClassUtils.getRealClass(record));
      return ClassUtils.createInstance(recordConstructor, values);
    } catch (ReflectiveOperationException e) {
      throw new ReflectionRuntimeException(e);
    }
  }
}
