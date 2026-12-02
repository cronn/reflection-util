package de.cronn.reflection.util;

import java.beans.PropertyDescriptor;
import java.lang.annotation.Annotation;
import java.lang.reflect.AccessibleObject;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;
import org.objenesis.ObjenesisException;
import org.objenesis.ObjenesisHelper;

/**
 * Reads, writes and inspects bean properties.
 *
 * <p>Properties are determined via {@link java.beans.Introspector}, including properties declared
 * in interfaces. For records, each component is a read-only property. Like with the Introspector,
 * the {@code class} property from {@link Object#getClass()} is included. The property descriptors
 * of a class are cached and ordered by name.
 *
 * {@snippet file="de/cronn/reflection/util/JavadocExamplesTest.java" region="propertyUtils"}
 *
 * <p>Methods that take a bean instance instead of a class resolve the class via {@link
 * ClassUtils#getRealClass(Object)}, so proxies (e.g. from Hibernate) are handled transparently.
 *
 * <p>The <em>default value</em> of a property (see {@link #getDefaultValue}, {@link
 * #hasDefaultValue}, {@link #copyNonDefaultValues}) is the value it has in an instance created via
 * the no-arg constructor, so a field initializer counts as default. This requires a no-arg
 * constructor, which may be private. In contrast, {@link #getDefaultValueObject(Class)} returns the
 * Java default value of a type.
 *
 * <p>An annotation of a property is looked up on its getter, its setter and the field with the same
 * name, in this order.
 *
 * <p>A property can be retrieved via a method reference such as {@code MyPojo::getNumber}. The
 * lambda must not capture variables. Except for records, it is invoked on a proxy subclass, so
 * neither the class nor the getter may be final, and the getter must not be private.
 *
 * <p>Reflective failures are wrapped in {@link ReflectionRuntimeException}.
 */
public final class PropertyUtils {

  private static final ClassValue<PropertyDescriptorCache<?>> cache =
      ClassValues.create(PropertyDescriptorCache::new);

  private PropertyUtils() {}

  /**
   * Finds a property by name, resolving the {@linkplain ClassUtils#getRealClass(Object) real class}
   * of the bean.
   *
   * @param bean the bean to inspect
   * @param propertyName the name of the property
   * @return the descriptor, or {@code null} if there is no such property
   */
  @Nullable
  public static PropertyDescriptor getPropertyDescriptorByName(Object bean, String propertyName) {
    return getPropertyDescriptorByName(ClassUtils.getRealClass(bean), propertyName);
  }

  /**
   * Finds a property by name.
   *
   * @param beanClass the class to inspect
   * @param propertyName the name of the property
   * @return the descriptor, or {@code null} if there is no such property
   */
  @Nullable
  public static PropertyDescriptor getPropertyDescriptorByName(
      Class<?> beanClass, String propertyName) {
    PropertyDescriptorCache<?> propertyDescriptorCache = getCache(beanClass);
    return propertyDescriptorCache.getDescriptorByName(propertyName);
  }

  /**
   * Finds a property by name, resolving the {@linkplain ClassUtils#getRealClass(Object) real class}
   * of the bean.
   *
   * @param bean the bean to inspect
   * @param propertyName the name of the property
   * @return the descriptor
   * @throws IllegalArgumentException if there is no such property
   */
  @NotNull
  public static PropertyDescriptor getPropertyDescriptorByNameOrThrow(
      Object bean, String propertyName) {
    Class<Object> beanClass = ClassUtils.getRealClass(bean);
    return getPropertyDescriptorByNameOrThrow(beanClass, propertyName);
  }

  /**
   * Finds a property by name.
   *
   * @param beanClass the class to inspect
   * @param propertyName the name of the property
   * @return the descriptor
   * @throws IllegalArgumentException if there is no such property
   */
  @NotNull
  public static PropertyDescriptor getPropertyDescriptorByNameOrThrow(
      Class<?> beanClass, String propertyName) {
    PropertyDescriptor propertyDescriptor = getPropertyDescriptorByName(beanClass, propertyName);
    Assert.notNull(
        propertyDescriptor,
        () ->
            String.format(
                "Property '%s' not found for '%s'", propertyName, beanClass.getSimpleName()));
    return propertyDescriptor;
  }

  /**
   * Returns all properties of a class, ordered by name.
   *
   * @param type the class to inspect
   * @return the descriptors, including the {@code class} property
   */
  public static Collection<PropertyDescriptor> getPropertyDescriptors(Class<?> type) {
    PropertyDescriptorCache<?> propertyDescriptorCache = getCache(type);
    return propertyDescriptorCache.getDescriptors();
  }

  /**
   * Returns all properties of a bean, ordered by name, resolving its {@linkplain
   * ClassUtils#getRealClass(Object) real class}.
   *
   * @param object the bean to inspect
   * @return the descriptors, including the {@code class} property
   */
  public static Collection<PropertyDescriptor> getPropertyDescriptors(Object object) {
    return getPropertyDescriptors(ClassUtils.getRealClass(object));
  }

  /**
   * Finds the properties that have the given annotation, resolving the {@linkplain
   * ClassUtils#getRealClass(Object) real class} of the bean. See the class description for where
   * the annotation is looked up.
   *
   * @param object the bean to inspect
   * @param annotationClass the annotation to look for
   * @param <A> the annotation type
   * @return the annotation instance by property, empty if there is none
   */
  public static <A extends Annotation>
      Map<PropertyDescriptor, A> getPropertyDescriptorsWithAnnotation(
          Object object, Class<A> annotationClass) {
    Class<Object> objectClass = ClassUtils.getRealClass(object);
    return getPropertyDescriptorsWithAnnotation(objectClass, annotationClass);
  }

  /**
   * Finds the properties that have the given annotation. See the class description for where the
   * annotation is looked up.
   *
   * @param type the class to inspect
   * @param annotationClass the annotation to look for
   * @param <A> the annotation type
   * @return the annotation instance by property, empty if there is none
   */
  public static <A extends Annotation>
      Map<PropertyDescriptor, A> getPropertyDescriptorsWithAnnotation(
          Class<?> type, Class<A> annotationClass) {
    PropertyDescriptorCache<?> propertyDescriptorCache = getCache(type);
    return propertyDescriptorCache.getDescriptorsForAnnotation(annotationClass);
  }

  @SuppressWarnings("unchecked")
  static <T> PropertyDescriptorCache<T> getCache(Class<T> type) {
    return (PropertyDescriptorCache<T>) cache.get(type);
  }

  /**
   * Copies the values of all properties from the source to the destination that are neither
   * read-only nor write-only and differ from their default value.
   *
   * @param source the bean to copy from
   * @param destination the bean to copy to
   * @param <T> the bean type
   * @return the destination
   */
  public static <T> T copyNonDefaultValues(T source, T destination) {
    return copyNonDefaultValues(source, destination, Collections.emptySet());
  }

  /**
   * Like {@link #copyNonDefaultValues(Object, Object)}, but skips the given properties.
   *
   * @param source the bean to copy from
   * @param destination the bean to copy to
   * @param excludedProperties the properties not to copy
   * @param <T> the bean type
   * @return the destination
   */
  public static <T> T copyNonDefaultValues(
      T source, T destination, PropertyDescriptor... excludedProperties) {
    return copyNonDefaultValues(
        source, destination, Stream.of(excludedProperties).collect(Collectors.toSet()));
  }

  /**
   * Like {@link #copyNonDefaultValues(Object, Object)}, but skips the given properties.
   *
   * @param source the bean to copy from
   * @param destination the bean to copy to
   * @param excludedProperties the properties not to copy
   * @param <T> the bean type
   * @return the destination
   */
  public static <T> T copyNonDefaultValues(
      T source, T destination, Collection<PropertyDescriptor> excludedProperties) {
    getPropertyDescriptors(source).stream()
        .filter(property -> !excludedProperties.contains(property))
        .filter(PropertyUtils::isFullyAccessible)
        .filter(propertyDescriptor -> !hasDefaultValue(source, propertyDescriptor))
        .forEach(propertyDescriptor -> copyValue(source, destination, propertyDescriptor));
    return destination;
  }

  /**
   * Copies the value of a single property, regardless of whether it is the default value. The value
   * is not cloned.
   *
   * @param source the bean to copy from
   * @param destination the bean to copy to
   * @param propertyDescriptor the property to copy
   * @param <T> the bean type
   * @return the copied value
   * @throws ReflectionRuntimeException if the property cannot be read or written
   */
  public static <T> Object copyValue(
      T source, T destination, PropertyDescriptor propertyDescriptor) {
    Object value = read(source, propertyDescriptor);
    write(destination, propertyDescriptor, value);
    return value;
  }

  /**
   * Checks whether the current value of the property equals its default value, see the class
   * description.
   *
   * @param bean the bean to inspect
   * @param propertyDescriptor the property to check
   * @param <T> the bean type
   * @return {@code true} if the value is the default value
   */
  public static <T> boolean hasDefaultValue(T bean, PropertyDescriptor propertyDescriptor) {
    Object value = read(bean, propertyDescriptor);
    Class<?> beanClass = ClassUtils.getRealClass(bean);
    return isDefaultValue(beanClass, propertyDescriptor, value);
  }

  /**
   * Compares the value of a property in two beans with {@link Objects#equals(Object, Object)}.
   *
   * @param a the first bean
   * @param b the second bean
   * @param propertyDescriptor the property to compare
   * @param <T> the bean type
   * @return {@code true} if the values are equal
   */
  public static <T> boolean hasSameValue(T a, T b, PropertyDescriptor propertyDescriptor) {
    Object valueFromA = read(a, propertyDescriptor);
    Object valueFromB = read(b, propertyDescriptor);
    return Objects.equals(valueFromA, valueFromB);
  }

  /**
   * Negation of {@link #hasSameValue(Object, Object, PropertyDescriptor)}.
   *
   * @param a the first bean
   * @param b the second bean
   * @param propertyDescriptor the property to compare
   * @param <T> the bean type
   * @return {@code true} if the values differ
   */
  public static <T> boolean hasDifferentValue(T a, T b, PropertyDescriptor propertyDescriptor) {
    return !hasSameValue(a, b, propertyDescriptor);
  }

  /**
   * Checks whether a value equals the default value of the property that the getter reads, see
   * {@link #isDefaultValue(Class, PropertyDescriptor, Object)}.
   *
   * @param objectClass the bean class
   * @param propertyGetter a getter reference such as {@code MyBean::getName}
   * @param value the value to check, may be {@code null}
   * @param <T> the bean type
   * @return {@code true} if the value is the default value
   */
  public static <T> boolean isDefaultValue(
      Class<T> objectClass, TypedPropertyGetter<T, ?> propertyGetter, Object value) {
    return isDefaultValue(objectClass, getPropertyDescriptor(objectClass, propertyGetter), value);
  }

  /**
   * Checks whether a value equals the default value of the property, see the class description.
   * {@code float} and {@code double} values are compared with {@code ==}, so {@code 0.0} and {@code
   * -0.0} are equal and {@code NaN} is not equal to itself. Other values are compared with {@link
   * Objects#equals(Object, Object)}.
   *
   * @param objectClass the bean class
   * @param propertyDescriptor the property
   * @param value the value to check, may be {@code null}
   * @param <T> the bean type
   * @return {@code true} if the value is the default value
   * @throws ReflectionRuntimeException if the default value cannot be determined, for example
   *     because there is no no-arg constructor
   */
  public static <T> boolean isDefaultValue(
      Class<T> objectClass, PropertyDescriptor propertyDescriptor, Object value) {
    Object defaultValue = getDefaultValue(objectClass, propertyDescriptor);
    if (defaultValue instanceof Float defaultFloat && value instanceof Float floatValue) {
      return defaultFloat.floatValue() == floatValue.floatValue();
    } else if (defaultValue instanceof Double defaultDouble
        && value instanceof Double doubleValue) {
      return defaultDouble.doubleValue() == doubleValue.doubleValue();
    } else {
      return Objects.equals(value, defaultValue);
    }
  }

  /**
   * Returns the default value of the property, see the class description. It is determined once per
   * property and then cached.
   *
   * @param objectClass the bean class
   * @param propertyDescriptor the property
   * @param <T> the bean type
   * @return the default value, may be {@code null}
   * @throws ReflectionRuntimeException if the default value cannot be determined, for example
   *     because there is no no-arg constructor
   */
  public static <T> Object getDefaultValue(
      Class<T> objectClass, PropertyDescriptor propertyDescriptor) {
    return getCache(objectClass).getDefaultValue(propertyDescriptor);
  }

  /**
   * Writes a property by name using its setter.
   *
   * @param destination the bean to write to
   * @param propertyName the name of the property
   * @param value the new value
   * @throws IllegalArgumentException if there is no such property
   * @throws ReflectionRuntimeException if the property is not writable or the setter fails
   */
  public static void write(Object destination, String propertyName, Object value) {
    PropertyDescriptor propertyDescriptor =
        getPropertyDescriptorByNameOrThrow(destination, propertyName);
    write(destination, propertyDescriptor, value);
  }

  /**
   * Writes a property by name using its setter, if the property exists.
   *
   * @param destination the bean to write to
   * @param propertyName the name of the property
   * @param valueSupplier supplies the new value, only invoked if the property exists
   * @param <T> the value type
   * @throws ReflectionRuntimeException if the property is not writable or the setter fails
   */
  public static <T> void writeIfPropertyExists(
      Object destination, String propertyName, Supplier<T> valueSupplier) {
    PropertyDescriptor property = getPropertyDescriptorByName(destination, propertyName);
    if (property != null) {
      T value = valueSupplier.get();
      write(destination, property, value);
    }
  }

  /**
   * Writes a property using its setter.
   *
   * @param destination the bean to write to
   * @param propertyDescriptor the property to write
   * @param value the new value
   * @throws ReflectionRuntimeException if the property is not writable or the setter fails
   */
  public static void write(
      Object destination, PropertyDescriptor propertyDescriptor, Object value) {
    write(destination, propertyDescriptor, value, false);
  }

  /**
   * With {@code force}, a property without setter is written directly to its field instead of
   * failing, and a setter that is not accessible is invoked anyway.
   *
   * @param destination the bean to write to
   * @param propertyDescriptor the property to write
   * @param value the new value
   * @param force whether to write regardless of missing setter or access restrictions
   * @throws ReflectionRuntimeException if the property is not writable and {@code force} is not
   *     set, or if writing fails
   */
  public static void write(
      Object destination, PropertyDescriptor propertyDescriptor, Object value, boolean force) {
    try {
      if (!isWritable(propertyDescriptor)) {
        if (force) {
          writeDirectly(destination, propertyDescriptor, value);
        } else {
          throw new IllegalArgumentException(propertyDescriptor.getName() + " is not writable");
        }
      } else {
        Object[] args = new Object[] {value};
        Method writeMethod = propertyDescriptor.getWriteMethod();
        withAccessibleObject(
            destination, writeMethod, (dest, method) -> method.invoke(dest, args), force);
      }
    } catch (ReflectiveOperationException | RuntimeException e) {
      throw new ReflectionRuntimeException(
          "Failed to write " + getQualifiedPropertyName(destination, propertyDescriptor), e);
    }
  }

  /**
   * Writes the field that has the name of the property, bypassing the setter. See {@link
   * #writeDirectly(Object, String, Object)}.
   *
   * @param destination the bean to write to
   * @param propertyDescriptor the property whose field to write
   * @param value the new value
   * @throws ReflectionRuntimeException if the field cannot be found or written
   */
  public static void writeDirectly(
      Object destination, PropertyDescriptor propertyDescriptor, Object value) {
    writeDirectly(destination, propertyDescriptor.getName(), value);
  }

  /**
   * Writes a field by name, bypassing the setter and access restrictions. The field is searched in
   * the class of the destination and its superclasses, excluding {@link Object}.
   *
   * @param destination the bean to write to
   * @param propertyName the name of the field
   * @param value the new value
   * @throws ReflectionRuntimeException if the field cannot be found or written
   */
  public static void writeDirectly(Object destination, String propertyName, Object value) {
    try {
      Field field = findField(destination.getClass(), propertyName);
      writeDirectly(destination, field, value);
    } catch (NoSuchFieldException e) {
      throw new ReflectionRuntimeException(
          "Failed to write " + getQualifiedPropertyName(destination, propertyName), e);
    }
  }

  /**
   * Writes a field, bypassing the setter and access restrictions.
   *
   * @param destination the bean to write to
   * @param field the field to write
   * @param value the new value
   * @throws IllegalArgumentException if the destination is {@code null}
   * @throws ReflectionRuntimeException if the field cannot be written
   */
  public static void writeDirectly(Object destination, Field field, Object value) {
    Assert.notNull(destination, () -> "Destination must not be null");
    try {
      withAccessibleObject(destination, field, (obj, f) -> f.set(obj, value));
    } catch (ReflectiveOperationException e) {
      throw new ReflectionRuntimeException(
          "Failed to write " + getQualifiedPropertyName(destination, field), e);
    }
  }

  private static Field findField(Class<?> objectClass, String propertyName)
      throws NoSuchFieldException {
    try {
      return objectClass.getDeclaredField(propertyName);
    } catch (NoSuchFieldException e) {
      Class<?> superclass = objectClass.getSuperclass();
      if (!superclass.equals(Object.class)) {
        return findField(superclass, propertyName);
      }
      throw e;
    }
  }

  /**
   * Reads the field that has the name of the property, bypassing the getter. See {@link
   * #readDirectly(Object, String)}.
   *
   * @param object the bean to read from
   * @param propertyDescriptor the property whose field to read
   * @param <T> the expected value type, not checked
   * @return the value
   * @throws ReflectionRuntimeException if the field cannot be found or read
   */
  public static <T> T readDirectly(Object object, PropertyDescriptor propertyDescriptor) {
    return readDirectly(object, propertyDescriptor.getName());
  }

  /**
   * Reads a field by name, bypassing the getter and access restrictions. The field is searched in
   * the class of the object and its superclasses, excluding {@link Object}.
   *
   * @param object the bean to read from
   * @param propertyName the name of the field
   * @param <T> the expected value type, not checked
   * @return the value
   * @throws ReflectionRuntimeException if the field cannot be found or read
   */
  public static <T> T readDirectly(Object object, String propertyName) {
    try {
      Field field = findField(object.getClass(), propertyName);
      return readDirectly(object, field);
    } catch (NoSuchFieldException e) {
      throw new ReflectionRuntimeException(
          "Failed to read " + getQualifiedPropertyName(object, propertyName), e);
    }
  }

  /**
   * Reads a field, bypassing the getter and access restrictions.
   *
   * @param object the bean to read from
   * @param field the field to read
   * @param <T> the expected value type, not checked
   * @return the value
   * @throws ReflectionRuntimeException if the field cannot be read
   */
  public static <T> T readDirectly(Object object, Field field) {
    try {
      return withAccessibleObject(
          object,
          field,
          (obj, f) -> {
            @SuppressWarnings("unchecked")
            T value = (T) field.get(obj);
            return value;
          },
          true);
    } catch (ReflectiveOperationException e) {
      throw new ReflectionRuntimeException(
          "Failed to read " + getQualifiedPropertyName(object, field), e);
    }
  }

  /**
   * Reads a property using its getter.
   *
   * @param source the bean to read from
   * @param propertyDescriptor the property to read
   * @param <T> the expected value type, not checked
   * @return the value
   * @throws ReflectionRuntimeException if the property is not readable or the getter fails
   */
  public static <T> T read(Object source, PropertyDescriptor propertyDescriptor) {
    return read(source, propertyDescriptor, false);
  }

  /**
   * With {@code force}, a property without getter is read directly from its field instead of
   * failing, and a getter that is not accessible is invoked anyway.
   *
   * @param source the bean to read from
   * @param propertyDescriptor the property to read
   * @param force whether to read regardless of missing getter or access restrictions
   * @param <T> the expected value type, not checked
   * @return the value
   * @throws ReflectionRuntimeException if the property is not readable and {@code force} is not
   *     set, or if reading fails
   */
  public static <T> T read(Object source, PropertyDescriptor propertyDescriptor, boolean force) {
    final Object result;
    try {
      if (!isReadable(propertyDescriptor)) {
        if (force) {
          return readDirectly(source, propertyDescriptor);
        } else {
          throw new IllegalArgumentException(
              String.format("%s must be readable", propertyDescriptor.getName()));
        }
      } else {
        Method readMethod = propertyDescriptor.getReadMethod();
        result =
            withAccessibleObject(source, readMethod, (src, method) -> method.invoke(src), force);
      }
    } catch (ReflectiveOperationException | RuntimeException e) {
      throw new ReflectionRuntimeException(
          "Failed to read " + getQualifiedPropertyName(source, propertyDescriptor), e);
    }
    @SuppressWarnings("unchecked")
    T castedResult = (T) result;
    return castedResult;
  }

  /**
   * Reads a property by name using its getter, if the property exists.
   *
   * @param source the bean to read from
   * @param propertyName the name of the property
   * @param <T> the expected value type, not checked
   * @return the value, or {@code null} if there is no such property
   * @throws ReflectionRuntimeException if the property is not readable or the getter fails
   */
  public static <T> T readIfPropertyExists(Object source, String propertyName) {
    PropertyDescriptor property = getPropertyDescriptorByName(source, propertyName);
    if (property != null) {
      return read(source, property);
    } else {
      return null;
    }
  }

  /**
   * Reads a property using its getter after checking its declared type.
   *
   * @param entity the bean to read from
   * @param propertyDescriptor the property to read
   * @param expectedType the type that the property must be assignable to
   * @param <T> the expected value type
   * @return the value
   * @throws IllegalArgumentException if the type of the property is not assignable to the expected
   *     type
   * @throws ReflectionRuntimeException if the property is not readable or the getter fails
   */
  public static <T> T readProperty(
      Object entity, PropertyDescriptor propertyDescriptor, Class<T> expectedType) {
    Class<?> clazz = ClassUtils.getRealClass(entity);
    String propertyName = propertyDescriptor.getName();
    Class<?> propertyType = propertyDescriptor.getPropertyType();
    if (!expectedType.isAssignableFrom(propertyType)) {
      throw new IllegalArgumentException(
          String.format(
              "%s.%s is of type %s but %s is expected",
              clazz, propertyName, propertyType, expectedType));
    }
    return PropertyUtils.read(entity, propertyDescriptor);
  }

  /**
   * Determines the property that the getter reference reads, resolving the {@linkplain
   * ClassUtils#getRealClass(Object) real class} of the bean.
   *
   * @param bean the bean whose real class is used
   * @param propertyGetter a getter reference such as {@code MyBean::getName}, see the class
   *     description for its restrictions
   * @param <T> the bean type
   * @return the descriptor
   * @throws IllegalArgumentException if the getter cannot be captured or does not belong to a
   *     property
   */
  @NotNull
  public static <T> PropertyDescriptor getPropertyDescriptor(
      T bean, TypedPropertyGetter<T, ?> propertyGetter) {
    Class<T> beanClass = ClassUtils.getRealClass(bean);
    return getPropertyDescriptor(beanClass, propertyGetter);
  }

  /**
   * Determines the property that the getter reference reads.
   *
   * @param beanClass the bean class
   * @param propertyGetter a getter reference such as {@code MyBean::getName}, see the class
   *     description for its restrictions
   * @param <T> the bean type
   * @return the descriptor
   * @throws IllegalArgumentException if the getter cannot be captured or does not belong to a
   *     property
   */
  @NotNull
  public static <T> PropertyDescriptor getPropertyDescriptor(
      Class<T> beanClass, TypedPropertyGetter<T, ?> propertyGetter) {
    Method method = getMethod(beanClass, propertyGetter);
    PropertyDescriptor propertyDescriptor = getPropertyDescriptorByMethod(beanClass, method);
    Assert.notNull(
        propertyDescriptor,
        () -> String.format("Found no property for %s on %s", method, beanClass));
    return propertyDescriptor;
  }

  /**
   * Determines the name of the property that the getter reference reads.
   *
   * {@snippet file="de/cronn/reflection/util/JavadocExamplesTest.java" region="getPropertyName"}
   *
   * @param beanClass the bean class
   * @param propertyGetter a getter reference such as {@code MyBean::getName}, see the class
   *     description for its restrictions
   * @param <T> the bean type
   * @return the property name
   * @throws IllegalArgumentException if the getter cannot be captured or does not belong to a
   *     property
   */
  @NotNull
  public static <T> String getPropertyName(
      Class<T> beanClass, TypedPropertyGetter<T, ?> propertyGetter) {
    PropertyDescriptor propertyDescriptor = getPropertyDescriptor(beanClass, propertyGetter);
    return propertyDescriptor.getName();
  }

  /**
   * Determines the name of the property that the getter reference reads, resolving the {@linkplain
   * ClassUtils#getRealClass(Object) real class} of the bean.
   *
   * @param bean the bean whose real class is used
   * @param propertyGetter a getter reference such as {@code MyBean::getName}, see the class
   *     description for its restrictions
   * @param <T> the bean type
   * @return the property name
   * @throws IllegalArgumentException if the getter cannot be captured or does not belong to a
   *     property
   */
  @NotNull
  public static <T> String getPropertyName(T bean, TypedPropertyGetter<T, ?> propertyGetter) {
    Class<T> beanClass = ClassUtils.getRealClass(bean);
    return getPropertyName(beanClass, propertyGetter);
  }

  /**
   * Finds the property that a getter or setter belongs to.
   *
   * @param beanClass the bean class
   * @param method the getter or setter method
   * @param <T> the bean type
   * @return the descriptor, or {@code null} if the method does not belong to a property
   */
  @Nullable
  public static <T> PropertyDescriptor getPropertyDescriptorByMethod(
      Class<T> beanClass, Method method) {
    PropertyDescriptorCache<?> propertyDescriptorCache = getCache(beanClass);
    return propertyDescriptorCache.getDescriptorByMethod(method);
  }

  /**
   * Finds the property that a field belongs to.
   *
   * @param beanClass the bean class
   * @param field the field
   * @param <T> the bean type
   * @return the descriptor, or {@code null} if the field does not belong to a property
   */
  @Nullable
  public static <T> PropertyDescriptor getPropertyDescriptorByField(
      Class<T> beanClass, Field field) {
    PropertyDescriptorCache<?> propertyDescriptorCache = getCache(beanClass);
    return propertyDescriptorCache.getDescriptorByField(field);
  }

  /**
   * Determines the getter that the getter reference invokes. The result is cached per lambda. See
   * {@link #findMethodByGetter(Class, TypedPropertyGetter)}.
   *
   * @param beanClass the bean class
   * @param propertyGetter a getter reference such as {@code MyBean::getName}, see the class
   *     description for its restrictions
   * @param <T> the bean type
   * @return the getter
   * @throws IllegalArgumentException if the lambda captures variables or the getter cannot be
   *     captured
   */
  @NotNull
  public static <T> Method getMethod(Class<T> beanClass, TypedPropertyGetter<T, ?> propertyGetter) {
    PropertyDescriptorCache<T> cache = getCache(beanClass);
    return cache.getMethod(propertyGetter);
  }

  /**
   * Determines the getter that the getter reference invokes. For records, this is the accessor
   * method. Otherwise, the reference is invoked on a proxy that records the called method. In
   * contrast to {@link #getMethod(Class, TypedPropertyGetter)}, the result is not cached.
   *
   * @param beanClass the bean class
   * @param propertyGetter a getter reference such as {@code MyBean::getName}, see the class
   *     description for its restrictions
   * @param <T> the bean type
   * @return the getter
   * @throws IllegalArgumentException if the class is final or the getter cannot be captured, for
   *     example because no method is called or it is final or private
   * @throws ReflectionRuntimeException if the proxy cannot be created due to access restrictions
   */
  public static <T> Method findMethodByGetter(
      Class<T> beanClass, TypedPropertyGetter<T, ?> propertyGetter) {
    if (beanClass.isRecord()) {
      return RecordSupport.findMethod(beanClass, propertyGetter);
    } else {
      MethodCaptor methodCaptor = new MethodCaptor();
      T proxy = createProxy(beanClass, methodCaptor);

      propertyGetter.get(proxy);

      return methodCaptor.getCapturedMethod();
    }
  }

  private static <T> T createProxy(Class<T> beanClass, MethodCaptor methodCaptor) {
    Class<? extends T> proxyClass = getCache(beanClass).getMethodCapturingProxy();
    try {
      T proxyInstance = ObjenesisHelper.newInstance(proxyClass);
      writeDirectly(proxyInstance, MethodCaptor.FIELD_NAME, methodCaptor);
      return proxyInstance;
    } catch (ObjenesisException e) {
      if (e.getCause() instanceof InvocationTargetException invocationTargetException) {
        if (invocationTargetException.getTargetException()
            instanceof IllegalAccessError illegalAccessError) {
          throw new ReflectionRuntimeException(
              "Failed to create proxy on " + beanClass, illegalAccessError);
        }
      }
      throw e;
    } catch (IllegalAccessError e) {
      throw new ReflectionRuntimeException("Failed to create proxy on " + beanClass, e);
    }
  }

  /**
   * Checks whether the property has the annotation, see the class description for where it is
   * looked up.
   *
   * @param entityType the bean class
   * @param descriptor the property
   * @param annotationClass the annotation to look for
   * @return {@code true} if the annotation is present
   */
  public static boolean hasAnnotationOfProperty(
      Class<?> entityType,
      PropertyDescriptor descriptor,
      Class<? extends Annotation> annotationClass) {
    return getAnnotationOfProperty(entityType, descriptor, annotationClass) != null;
  }

  /**
   * Returns the annotation of the property that the getter reference reads, see the class
   * description for where it is looked up.
   *
   * @param entityType the bean class
   * @param propertyGetter a getter reference such as {@code MyBean::getName}, see the class
   *     description for its restrictions
   * @param annotationClass the annotation to look for
   * @param <T> the bean type
   * @param <A> the annotation type
   * @return the annotation, or {@code null} if the property does not have it
   */
  public static <T, A extends Annotation> A getAnnotationOfProperty(
      Class<T> entityType, TypedPropertyGetter<T, ?> propertyGetter, Class<A> annotationClass) {
    PropertyDescriptor propertyDescriptor = getPropertyDescriptor(entityType, propertyGetter);
    return getAnnotationOfProperty(entityType, propertyDescriptor, annotationClass);
  }

  /**
   * Returns the annotation of the property, resolving the {@linkplain
   * ClassUtils#getRealClass(Object) real class} of the bean. See the class description for where it
   * is looked up.
   *
   * @param object the bean whose real class is used
   * @param descriptor the property
   * @param annotationClass the annotation to look for
   * @param <A> the annotation type
   * @return the annotation, or {@code null} if the property does not have it
   */
  public static <A extends Annotation> A getAnnotationOfProperty(
      Object object, PropertyDescriptor descriptor, Class<A> annotationClass) {
    Class<Object> objectClass = ClassUtils.getRealClass(object);
    return getAnnotationOfProperty(objectClass, descriptor, annotationClass);
  }

  /**
   * Returns the annotation of the property, see the class description for where it is looked up.
   *
   * @param entityType the bean class
   * @param descriptor the property
   * @param annotationClass the annotation to look for
   * @param <A> the annotation type
   * @return the annotation, or {@code null} if the property does not have it
   */
  public static <A extends Annotation> A getAnnotationOfProperty(
      Class<?> entityType, PropertyDescriptor descriptor, Class<A> annotationClass) {
    PropertyDescriptorCache<?> cache = getCache(entityType);
    Map<PropertyDescriptor, A> descriptorsForAnnotation =
        cache.getDescriptorsForAnnotation(annotationClass);
    return descriptorsForAnnotation.get(descriptor);
  }

  /**
   * Checks whether the property has both a getter and a setter.
   *
   * @param descriptor the property
   * @return {@code true} if the property is readable and writable
   */
  public static boolean isFullyAccessible(PropertyDescriptor descriptor) {
    return isReadable(descriptor) && isWritable(descriptor);
  }

  /**
   * Checks whether the property has a setter.
   *
   * @param descriptor the property
   * @return {@code true} if there is a setter
   */
  public static boolean isWritable(PropertyDescriptor descriptor) {
    return descriptor.getWriteMethod() != null;
  }

  /**
   * Checks whether the property has a getter.
   *
   * @param descriptor the property
   * @return {@code true} if there is a getter
   */
  public static boolean isReadable(PropertyDescriptor descriptor) {
    return descriptor.getReadMethod() != null;
  }

  /**
   * Checks whether the getter of the property is declared in exactly the given class, as opposed to
   * being inherited.
   *
   * @param propertyDescriptor the property
   * @param entityClass the class to check
   * @return {@code true} if the getter is declared in the class, {@code false} also if the property
   *     has no getter
   */
  public static boolean isDeclaredInClass(
      PropertyDescriptor propertyDescriptor, Class<?> entityClass) {
    Method readMethod = propertyDescriptor.getReadMethod();
    return readMethod != null && Objects.equals(readMethod.getDeclaringClass(), entityClass);
  }

  /**
   * Checks whether the bean has a property with the given name, resolving the {@linkplain
   * ClassUtils#getRealClass(Object) real class}.
   *
   * @param bean the bean to inspect
   * @param propertyName the name of the property
   * @return {@code true} if the property exists
   */
  public static boolean hasProperty(Object bean, String propertyName) {
    return getPropertyDescriptorByName(bean, propertyName) != null;
  }

  /**
   * Checks whether the class has a property with the given name.
   *
   * @param beanClass the class to inspect
   * @param propertyName the name of the property
   * @return {@code true} if the property exists
   */
  public static boolean hasProperty(Class<?> beanClass, String propertyName) {
    return getPropertyDescriptorByName(beanClass, propertyName) != null;
  }

  /**
   * Returns the Java default value of a type, as opposed to the default value of a property, see
   * the class description.
   *
   * @param type the type
   * @return the zero value, wrapped, for a primitive type, otherwise {@code null}
   */
  public static Object getDefaultValueObject(Class<?> type) {
    if (type.isPrimitive()) {
      if (type.equals(byte.class)) {
        return Byte.valueOf((byte) 0);
      } else if (type.equals(char.class)) {
        return Character.valueOf('\0');
      } else if (type.equals(short.class)) {
        return Short.valueOf((short) 0);
      } else if (type.equals(int.class)) {
        return Integer.valueOf(0);
      } else if (type.equals(long.class)) {
        return Long.valueOf(0L);
      } else if (type.equals(float.class)) {
        return Float.valueOf(0.0f);
      } else if (type.equals(double.class)) {
        return Double.valueOf(0.0);
      } else if (type.equals(boolean.class)) {
        return Boolean.valueOf(false);
      } else if (type.equals(void.class)) {
        return null;
      } else {
        throw new IllegalArgumentException("Unhandled primitive type: " + type);
      }
    }

    return null;
  }

  /**
   * Returns the qualified name of the property that the getter reference reads, in the form {@code
   * SimpleClassName.property}.
   *
   * @param bean the bean whose real class is used
   * @param propertyGetter a getter reference such as {@code MyBean::getName}, see the class
   *     description for its restrictions
   * @param <T> the bean type
   * @return the qualified name
   */
  public static <T> String getQualifiedPropertyName(
      T bean, TypedPropertyGetter<T, ?> propertyGetter) {
    Class<T> beanClass = ClassUtils.getRealClass(bean);
    return getQualifiedPropertyName(beanClass, propertyGetter);
  }

  /**
   * Returns the qualified name of the property that the getter reference reads, in the form {@code
   * SimpleClassName.property}.
   *
   * @param type the bean class
   * @param propertyGetter a getter reference such as {@code MyBean::getName}, see the class
   *     description for its restrictions
   * @param <T> the bean type
   * @return the qualified name
   */
  public static <T> String getQualifiedPropertyName(
      Class<T> type, TypedPropertyGetter<T, ?> propertyGetter) {
    PropertyDescriptor propertyDescriptor = getPropertyDescriptor(type, propertyGetter);
    return getQualifiedPropertyName(type, propertyDescriptor);
  }

  /**
   * Returns the qualified name of the property in the form {@code SimpleClassName.property},
   * resolving the {@linkplain ClassUtils#getRealClass(Object) real class} of the bean.
   *
   * @param bean the bean whose real class is used
   * @param propertyDescriptor the property
   * @return the qualified name
   */
  public static String getQualifiedPropertyName(
      Object bean, PropertyDescriptor propertyDescriptor) {
    return getQualifiedPropertyName(ClassUtils.getRealClass(bean), propertyDescriptor);
  }

  /**
   * Returns the qualified name of the property in the form {@code SimpleClassName.property}.
   *
   * @param type the bean class
   * @param propertyDescriptor the property
   * @return the qualified name
   */
  public static String getQualifiedPropertyName(
      Class<?> type, PropertyDescriptor propertyDescriptor) {
    return getQualifiedPropertyName(type, propertyDescriptor.getName());
  }

  /**
   * Returns the qualified name of a property in the form {@code SimpleClassName.property}, for
   * example for error messages. The property does not need to exist.
   *
   * @param type the bean class
   * @param name the property name
   * @return the qualified name
   */
  public static String getQualifiedPropertyName(Class<?> type, String name) {
    return type.getSimpleName() + "." + name;
  }

  static String getQualifiedPropertyName(Object bean, Field field) {
    return getQualifiedPropertyName(bean, field.getName());
  }

  private static String getQualifiedPropertyName(Object bean, String name) {
    return getQualifiedPropertyName(ClassUtils.getRealClass(bean), name);
  }

  /**
   * Checks whether the declared type of the property is a {@link Collection}. Maps and arrays do
   * not count.
   *
   * @param propertyDescriptor the property
   * @return {@code true} if the type is a collection type
   */
  public static boolean isCollectionType(PropertyDescriptor propertyDescriptor) {
    return Collection.class.isAssignableFrom(propertyDescriptor.getPropertyType());
  }

  /**
   * Negation of {@link #isCollectionType(PropertyDescriptor)}.
   *
   * @param propertyDescriptor the property
   * @return {@code true} if the type is not a collection type
   */
  public static boolean isNotCollectionType(PropertyDescriptor propertyDescriptor) {
    return !isCollectionType(propertyDescriptor);
  }

  private interface AccessibleObjectFunction<E, T extends AccessibleObject, R> {
    R access(E object, T accessibleObject) throws ReflectiveOperationException;
  }

  private interface AccessibleObjectConsumer<E, T extends AccessibleObject> {
    void access(E object, T accessibleObject) throws ReflectiveOperationException;
  }

  private static <E, T extends AccessibleObject> void withAccessibleObject(
      E object, T accessibleObject, AccessibleObjectConsumer<E, T> accessibleObjectConsumer)
      throws ReflectiveOperationException {
    withAccessibleObject(
        object,
        accessibleObject,
        (obj, accObj) -> {
          accessibleObjectConsumer.access(obj, accObj);
          return null;
        },
        true);
  }

  private static <E, T extends AccessibleObject, R> R withAccessibleObject(
      E object, T accessibleObject, AccessibleObjectFunction<E, T, R> function, boolean force)
      throws ReflectiveOperationException {
    boolean accessible = accessibleObject.canAccess(object);
    try {
      if (force && !accessible) {
        accessibleObject.setAccessible(true);
      }
      return function.access(object, accessibleObject);
    } finally {
      if (force && !accessible) {
        accessibleObject.setAccessible(false);
      }
    }
  }

  @VisibleForTesting
  static void removeClassFromCache(Class<?> type) {
    cache.remove(type);
  }
}
