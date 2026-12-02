package de.cronn.reflection.util.immutable;

import static net.bytebuddy.matcher.ElementMatchers.*;

import de.cronn.reflection.util.ClassUtils;
import de.cronn.reflection.util.ClassValues;
import de.cronn.reflection.util.PropertyUtils;
import de.cronn.reflection.util.RecordUtils;
import de.cronn.reflection.util.ReflectionRuntimeException;
import de.cronn.reflection.util.immutable.collection.DeepImmutableCollection;
import de.cronn.reflection.util.immutable.collection.DeepImmutableList;
import de.cronn.reflection.util.immutable.collection.DeepImmutableMap;
import de.cronn.reflection.util.immutable.collection.DeepImmutableSet;
import java.io.File;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.file.Path;
import java.time.temporal.Temporal;
import java.time.temporal.TemporalAmount;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.description.method.MethodDescription;
import net.bytebuddy.description.method.MethodDescription.SignatureToken;
import net.bytebuddy.description.type.TypeDefinition;
import net.bytebuddy.description.type.TypeDescription;
import net.bytebuddy.dynamic.DynamicType;
import net.bytebuddy.implementation.ExceptionMethod;
import net.bytebuddy.implementation.MethodDelegation;
import net.bytebuddy.matcher.ElementMatcher;
import net.bytebuddy.matcher.ElementMatcher.Junction;
import net.bytebuddy.matcher.ElementMatchers;
import org.jetbrains.annotations.UnmodifiableView;
import org.jetbrains.annotations.VisibleForTesting;
import org.objenesis.ObjenesisHelper;

/**
 * Creates deep read-only views of mutable objects without copying them.
 *
 * <p>The view is a proxy subclass that delegates read-only methods to the original object: getters,
 * {@code equals}, {@code hashCode}, {@code toString}, {@code clone} and methods annotated with
 * {@link ReadOnly}. All other methods, including setters, throw {@link
 * UnsupportedOperationException}. Changes to the original object remain visible through the view.
 *
 * <p>Return values are wrapped as well, so the protection extends to nested objects. Values of an
 * immutable type (see {@link #isImmutable(Class)}) are returned as they are. Collections and maps
 * are wrapped only if the declared return type is exactly {@code List}, {@code Set}, {@code
 * Collection}, {@code Iterable} or {@code Map}. Other types, such as {@code ArrayList}, cause an
 * {@link UnsupportedOperationException}.
 *
 * <p>Records are never proxied. A deeply immutable record is returned as it is. Otherwise, it is
 * copied with its components wrapped, which requires {@link
 * ImmutableProxyOption#ALLOW_CLONING_RECORDS}.
 *
 * <p>Apart from records and immutable types, final classes are rejected, as are classes with public
 * final methods, unless such a method is annotated with {@link ReadOnly}.
 *
 * {@snippet file="de/cronn/reflection/util/JavadocExamplesTest.java" region="immutableProxyDeep"}
 */
public final class ImmutableProxy {

  static final String DELEGATE_FIELD_NAME = "$delegate";
  static final String OPTIONS = "$options";

  private static final ClassValue<Class<?>> immutableProxyClassCache =
      ClassValues.create(ImmutableProxy::createProxyClass);

  private ImmutableProxy() {}

  /**
   * Creates a read-only view of the given object, see the class description. Lists, sets and maps
   * are delegated to the respective overloads. The proxy is created without copying and reflects
   * later changes of the original.
   *
   * {@snippet file="de/cronn/reflection/util/JavadocExamplesTest.java" region="immutableProxy"}
   *
   * @param instance the object to wrap, may be {@code null}
   * @param options the options to apply, also to nested objects
   * @param <T> the type of the object
   * @return the proxy, or the instance itself if it is {@code null}, of an immutable type or
   *     already a proxy
   * @throws IllegalArgumentException if the instance cannot be proxied, for example because it is a
   *     final class or a record that needs {@link ImmutableProxyOption#ALLOW_CLONING_RECORDS}
   */
  public static <T> T create(T instance, ImmutableProxyOption... options) {
    if (isImmutable(instance)) {
      return instance;
    }
    return switch (instance) {
      case List<?> list -> uncheckedCast(create(list, options));
      case Set<?> set -> uncheckedCast(create(set, options));
      case Map<?, ?> map -> uncheckedCast(create(map, options));
      case Record ignored -> createImmutableRecord(instance, options);
      default -> createProxy(instance, options);
    };
  }

  @SuppressWarnings("unchecked")
  private static <T> T uncheckedCast(Object value) {
    return (T) value;
  }

  private static <T> T createImmutableRecord(T record, ImmutableProxyOption[] options) {
    if (isOptionEnabled(options, ImmutableProxyOption.ALLOW_CLONING_RECORDS)) {
      return RecordUtils.cloneRecord(record, value -> create(value, options));
    }
    throw new IllegalArgumentException(
        record.getClass()
            + " is a record that potentially contains mutable components."
            + " Consider using ImmutableProxy.create(bean, "
            + ImmutableProxyOption.class.getSimpleName()
            + "."
            + ImmutableProxyOption.ALLOW_CLONING_RECORDS
            + ") to enable cloning of such records.");
  }

  private static <T> T createProxy(T instance, ImmutableProxyOption[] options) {
    Class<? extends T> proxyClass = getOrCreateProxyClass(instance);
    T proxy = ObjenesisHelper.newInstance(proxyClass);
    PropertyUtils.writeDirectly(proxy, DELEGATE_FIELD_NAME, instance);
    if (options != null && options.length > 0) {
      PropertyUtils.writeDirectly(proxy, OPTIONS, options);
    }
    return proxy;
  }

  /**
   * Creates a read-only view of the collection. The elements are wrapped into immutable proxies
   * when they are accessed. Changes of the original remain visible.
   *
   * @param collection the collection to wrap
   * @param options the options to apply to the elements
   * @param <T> the element type
   * @return the unmodifiable view, which throws {@link UnsupportedOperationException} on
   *     modification
   */
  @UnmodifiableView
  public static <T> Collection<T> create(
      Collection<T> collection, ImmutableProxyOption... options) {
    return new DeepImmutableCollection<>(collection, options);
  }

  /**
   * Creates a read-only view of the list. The elements are wrapped into immutable proxies when they
   * are accessed. Changes of the original remain visible.
   *
   * @param list the list to wrap
   * @param options the options to apply to the elements
   * @param <T> the element type
   * @return the unmodifiable view, which throws {@link UnsupportedOperationException} on
   *     modification
   */
  @UnmodifiableView
  public static <T> List<T> create(List<T> list, ImmutableProxyOption... options) {
    return new DeepImmutableList<>(list, options);
  }

  /**
   * Creates a read-only view of the set. The elements are wrapped into immutable proxies when they
   * are accessed. Changes of the original remain visible.
   *
   * @param set the set to wrap
   * @param options the options to apply to the elements
   * @param <T> the element type
   * @return the unmodifiable view, which throws {@link UnsupportedOperationException} on
   *     modification
   */
  @UnmodifiableView
  public static <T> Set<T> create(Set<T> set, ImmutableProxyOption... options) {
    return new DeepImmutableSet<>(set, options);
  }

  /**
   * Creates a read-only view of the map. Keys and values are wrapped into immutable proxies when
   * they are accessed. Changes of the original remain visible.
   *
   * @param map the map to wrap
   * @param options the options to apply to the keys and values
   * @param <K> the key type
   * @param <V> the value type
   * @return the unmodifiable view, which throws {@link UnsupportedOperationException} on
   *     modification
   */
  @UnmodifiableView
  public static <K, V> Map<K, V> create(Map<K, V> map, ImmutableProxyOption... options) {
    return new DeepImmutableMap<>(map, options);
  }

  /**
   * Returns the original object of a proxy created for a bean.
   *
   * @param immutableProxy the proxy, or any other object
   * @param <T> the type of the object
   * @return the original object, or the argument itself if it is not an immutable proxy
   * @throws ReflectionRuntimeException if the argument is a collection or map view, which has no
   *     accessible delegate
   */
  public static <T> T unwrap(T immutableProxy) {
    if (!isImmutableProxy(immutableProxy)) {
      return immutableProxy;
    } else {
      return PropertyUtils.readDirectly(immutableProxy, DELEGATE_FIELD_NAME);
    }
  }

  static boolean isImmutable(Object value) {
    if (value == null) {
      return true;
    }
    return isImmutable(value.getClass());
  }

  /**
   * Checks whether instances of the type can be returned without a proxy because they cannot be
   * modified. These are immutable proxies, strings, primitives and their wrappers, {@link
   * BigDecimal}, {@link Temporal}, {@link TemporalAmount}, {@link UUID}, {@link File}, {@link
   * Path}, {@link URI}, enums and records whose components are all of immutable types.
   *
   * @param type the type to check
   * @return {@code true} if the type is immutable
   */
  public static boolean isImmutable(Class<?> type) {
    if (isImmutableProxyClass(type)) {
      return true;
    } else if (String.class.isAssignableFrom(type)) {
      return true;
    } else if (Byte.class.isAssignableFrom(type) || byte.class.isAssignableFrom(type)) {
      return true;
    } else if (Short.class.isAssignableFrom(type) || short.class.isAssignableFrom(type)) {
      return true;
    } else if (Integer.class.isAssignableFrom(type) || int.class.isAssignableFrom(type)) {
      return true;
    } else if (Long.class.isAssignableFrom(type) || long.class.isAssignableFrom(type)) {
      return true;
    } else if (Float.class.isAssignableFrom(type) || float.class.isAssignableFrom(type)) {
      return true;
    } else if (Double.class.isAssignableFrom(type) || double.class.isAssignableFrom(type)) {
      return true;
    } else if (Boolean.class.isAssignableFrom(type) || boolean.class.isAssignableFrom(type)) {
      return true;
    } else if (Character.class.isAssignableFrom(type) || char.class.isAssignableFrom(type)) {
      return true;
    } else if (BigDecimal.class.isAssignableFrom(type)) {
      return true;
    } else if (Temporal.class.isAssignableFrom(type)) {
      return true;
    } else if (TemporalAmount.class.isAssignableFrom(type)) {
      return true;
    } else if (UUID.class.isAssignableFrom(type)) {
      return true;
    } else if (File.class.isAssignableFrom(type)) {
      return true;
    } else if (Path.class.isAssignableFrom(type)) {
      return true;
    } else if (URI.class.isAssignableFrom(type)) {
      return true;
    } else if (isEnumType(type)) {
      return true;
    } else if (type.isRecord()) {
      return RecordUtils.hasOnlyImmutableRecordComponents(type);
    } else {
      return false;
    }
  }

  private static boolean isEnumType(Class<?> type) {
    return type.isEnum() || (type.getSuperclass() != null && type.getSuperclass().isEnum());
  }

  @SuppressWarnings("unchecked")
  private static <T> Class<? extends T> getOrCreateProxyClass(T instance) {
    Class<T> realClass = ClassUtils.getRealClass(instance);
    return (Class<? extends T>) immutableProxyClassCache.get(realClass);
  }

  private static <T> Class<? extends T> createProxyClass(Class<T> clazz) {
    assertPublicMethodsAreNotFinal(clazz);
    try (DynamicType.Unloaded<T> unloadedType =
        new ByteBuddy()
            .subclass(clazz)
            .implement(Immutable.class)
            .defineField(DELEGATE_FIELD_NAME, clazz)
            .defineField(OPTIONS, ImmutableProxyOption[].class)
            .method(any())
            .intercept(
                ExceptionMethod.throwing(
                    UnsupportedOperationException.class,
                    "This instance is immutable."
                        + " Annotate the method with @"
                        + ReadOnly.class.getSimpleName()
                        + " if this is a false-positive."))
            .method(isReadOnlyMethod())
            .intercept(MethodDelegation.to(GenericImmutableProxyForwarder.class))
            .method(isReadOnlyMethod().and(returns(Long.class).or(returns(long.class))))
            .intercept(MethodDelegation.to(ImmutableProxyForwarderLong.class))
            .method(isReadOnlyMethod().and(returns(Integer.class).or(returns(int.class))))
            .intercept(MethodDelegation.to(ImmutableProxyForwarderInteger.class))
            .method(isReadOnlyMethod().and(returns(Boolean.class).or(returns(boolean.class))))
            .intercept(MethodDelegation.to(ImmutableProxyForwarderBoolean.class))
            .method(isReadOnlyMethod().and(returns(String.class)))
            .intercept(MethodDelegation.to(ImmutableProxyForwarderString.class))
            .make()) {
      return unloadedType.load(ImmutableProxy.class.getClassLoader()).getLoaded();
    }
  }

  private static <T> void assertPublicMethodsAreNotFinal(Class<T> clazz) {
    for (Method method : clazz.getMethods()) {
      if (Modifier.isFinal(method.getModifiers())) {
        if (method.getDeclaringClass().equals(Object.class)
            || isHashCodeMethod(method)
            || isEqualsMethod(method)
            || isToStringMethod(method)
            || isCloneMethod(method)
            || method.getDeclaredAnnotation(ReadOnly.class) != null) {
          continue;
        }
        throw new IllegalArgumentException(
            "Cannot create an immutable proxy for "
                + clazz
                + ". "
                + "Method "
                + method
                + " is final.");
      }
    }
  }

  private static boolean isHashCodeMethod(Method method) {
    return method.getName().equals("hashCode")
        && method.getReturnType().equals(int.class)
        && method.getParameterCount() == 0;
  }

  private static boolean isEqualsMethod(Method method) {
    return method.getName().equals("equals")
        && method.getReturnType().equals(boolean.class)
        && method.getParameterCount() == 1
        && method.getParameterTypes()[0].equals(Object.class);
  }

  static boolean isToStringMethod(Method method) {
    return method.getName().equals("toString")
        && method.getReturnType().equals(String.class)
        && method.getParameterCount() == 0;
  }

  static boolean isCloneMethod(Method method) {
    return method.getName().equals("clone") && method.getParameterCount() == 0;
  }

  private static Junction<MethodDescription> isReadOnlyMethod() {
    return not(isSetter())
        .and(
            isGetter()
                .or(isHashCode())
                .or(isEquals())
                .or(isToString())
                .or(isClone())
                .or(isDeclaredBy(Object.class))
                .or(isAnnotatedWith(ReadOnly.class)));
  }

  private static ElementMatcher<MethodDescription> isAnnotatedWith(
      Class<? extends Annotation> annotation) {
    return target -> {
      TypeDefinition type = target.getDeclaringType();
      SignatureToken methodSignature = target.asSignatureToken();
      return isAnnotatedWith(methodSignature, type, annotation);
    };
  }

  private static boolean isAnnotatedWith(
      SignatureToken methodSignature, TypeDefinition type, Class<? extends Annotation> annotation) {
    if (type == null || type.equals(TypeDescription.ForLoadedType.of(Object.class))) {
      return false;
    }

    if (hasMethodAnnotatedWith(methodSignature, type, annotation)) {
      return true;
    }

    Iterable<? extends TypeDefinition> interfaces = type.getInterfaces();
    for (TypeDefinition interfaceType : interfaces) {
      if (hasMethodAnnotatedWith(methodSignature, interfaceType, annotation)) {
        return true;
      }
      for (TypeDescription.Generic interfaceSuperclass : interfaceType.getInterfaces()) {
        if (isAnnotatedWith(methodSignature, interfaceSuperclass, annotation)) {
          return true;
        }
      }
    }

    return isAnnotatedWith(methodSignature, type.getSuperClass(), annotation);
  }

  private static boolean hasMethodAnnotatedWith(
      SignatureToken methodSignature, TypeDefinition type, Class<? extends Annotation> annotation) {
    return !type.getDeclaredMethods()
        .filter(
            hasMethodName(methodSignature.getName())
                .and(takesArguments(methodSignature.getParameterTypes()))
                .and(ElementMatchers.isAnnotatedWith(annotation)))
        .isEmpty();
  }

  /**
   * Checks whether the object is a proxy or collection view created by this class.
   *
   * @param object the object to check, may be {@code null}
   * @return {@code true} if the object is {@link Immutable}, {@code false} also for {@code null}
   */
  public static boolean isImmutableProxy(Object object) {
    if (object == null) {
      return false;
    }
    return isImmutableProxyClass(object.getClass());
  }

  /**
   * Checks whether the class is a proxy or collection view class created by this class.
   *
   * @param beanClass the class to check
   * @return {@code true} if the class implements {@link Immutable}
   */
  public static boolean isImmutableProxyClass(Class<?> beanClass) {
    return Immutable.class.isAssignableFrom(beanClass);
  }

  @VisibleForTesting
  static void removeClassFromCache(Class<?> type) {
    immutableProxyClassCache.remove(type);
  }

  private static boolean isOptionEnabled(
      ImmutableProxyOption[] options, ImmutableProxyOption optionToTest) {
    if (options == null) {
      return false;
    }
    for (ImmutableProxyOption option : options) {
      if (option == optionToTest) {
        return true;
      }
    }
    return false;
  }
}
