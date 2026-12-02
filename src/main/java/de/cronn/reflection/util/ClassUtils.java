package de.cronn.reflection.util;

import java.lang.annotation.Annotation;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;

/**
 * Utilities for classes and methods.
 *
 * <p>{@code getMethod} and {@code getMethodName} determine the method behind a method reference
 * such as {@code MyPojo::doSomething}. Any method without parameters is supported, not only
 * getters. The lambda must not capture variables. Except for records, it is invoked on a proxy
 * subclass, so neither the class nor the method may be final, and the method must not be private.
 *
 * {@snippet file="de/cronn/reflection/util/JavadocExamplesTest.java" region="classUtils"}
 */
public final class ClassUtils {

  private static final String JAVASSIST_CLASS_SEPARATOR = "$$";
  private static final String BYTE_BUDDY_CLASS_SEPARATOR = "$ByteBuddy$";
  private static final String HIBERNATE_OLD_PROXY_CLASS_SEPARATOR = "$HibernateProxy$";
  private static final String HIBERNATE_NEW_PROXY_CLASS_SUFFIX = "$HibernateProxy";

  private static final ClassValue<Set<MethodSignature>> methodsSignaturesCache =
      ClassValues.create(ClassUtils::getAllDeclaredMethodSignatures);

  private ClassUtils() {}

  /**
   * Returns the real class of the given object, see {@link #getRealClass(Class)}.
   *
   * {@snippet file="de/cronn/reflection/util/JavadocExamplesTest.java" region="getRealClass"}
   *
   * @param object the object whose class to determine, not a {@link Class} and not {@code null}
   * @param <T> the type of the object
   * @return the proxied class or interface if the object is a proxy, otherwise its class
   * @throws IllegalArgumentException if the object is itself a {@link Class}
   */
  public static <T> Class<T> getRealClass(T object) {
    if (object instanceof Class<?>) {
      throw new IllegalArgumentException(
          "The provided object is already a class: "
              + object
              + ". "
              + "You probably want to call ClassUtils.getRealClass(Class) instead.");
    }
    @SuppressWarnings("unchecked")
    Class<T> entityClass = (Class<T>) object.getClass();
    return getRealClass(entityClass);
  }

  /**
   * Returns the real class: the class or interface that a proxy class stands in for, or the class
   * itself if it is not a proxy (see {@link #isProxyClass(Class)}).
   *
   * <p>Proxies are classes generated at runtime, e.g. by Hibernate or Byte Buddy, whose type
   * differs from the declared one. Methods of this library that take a bean instance resolve its
   * class this way, so that properties, annotations and the like are looked up on the declared
   * class and not on the generated one.
   *
   * @param clazz the class to resolve
   * @param <T> the type of the class
   * @return the real class
   */
  public static <T> Class<T> getRealClass(Class<T> clazz) {
    if (isProxyClass(clazz)) {
      if (Proxy.isProxyClass(clazz)) {
        Class<?>[] interfaces = clazz.getInterfaces();
        Assert.isTrue(
            interfaces.length == 1, () -> "Unexpected number of interfaces: " + interfaces.length);
        @SuppressWarnings("unchecked")
        Class<T> proxiedInterface = (Class<T>) interfaces[0];
        return proxiedInterface;
      }
      @SuppressWarnings("unchecked")
      Class<T> superclass = (Class<T>) clazz.getSuperclass();
      return getRealClass(superclass);
    }
    return clazz;
  }

  /**
   * Creates a new instance of the {@linkplain #getRealClass(Object) real class} of the given object
   * via its no-arg constructor, which may be private. The state of the source is not copied.
   *
   * @param source the object to create a new instance like, may be {@code null}
   * @param <T> the type of the object
   * @return the new instance, or {@code null} if {@code source} is {@code null}
   * @throws ReflectionRuntimeException if the instance cannot be created
   */
  public static <T> T createNewInstanceLike(T source) {
    if (source == null) {
      return null;
    }

    Class<T> sourceClass = getRealClass(source);
    return createNewInstance(sourceClass);
  }

  /**
   * Subpackages do not match.
   *
   * @param clazz the class to check
   * @param packageName the exact package name
   * @return {@code true} if the class is declared in exactly that package
   */
  public static boolean isFromPackage(Class<?> clazz, String packageName) {
    Package aPackage = clazz.getPackage();
    return aPackage != null && aPackage.getName().equals(packageName);
  }

  /**
   * Invokes the no-arg constructor, which may be private.
   *
   * @param sourceClass the class to instantiate
   * @param <T> the type of the class
   * @return the new instance
   * @throws ReflectionRuntimeException if the class has no no-arg constructor or the instantiation
   *     fails
   */
  public static <T> T createNewInstance(Class<T> sourceClass) {
    try {
      Constructor<T> constructor = sourceClass.getDeclaredConstructor();
      return createInstance(constructor);
    } catch (ReflectiveOperationException e) {
      throw new ReflectionRuntimeException("Failed to construct an instance of " + sourceClass, e);
    }
  }

  static <T> T createInstance(Constructor<T> constructor, Object... initArgs)
      throws ReflectiveOperationException {
    boolean accessible = constructor.canAccess(null);
    try {
      if (!accessible) {
        constructor.setAccessible(true);
      }
      return constructor.newInstance(initArgs);
    } finally {
      if (!accessible) {
        constructor.setAccessible(false);
      }
    }
  }

  /**
   * Returns the name of the method that the given lambda invokes, see {@link #getVoidMethod(Class,
   * VoidMethod)}.
   *
   * @param bean the bean whose real class is used
   * @param voidMethod a lambda that invokes exactly one method of the bean without capturing
   *     variables
   * @param <T> the bean type
   * @return the method name
   */
  @NotNull
  public static <T> String getVoidMethodName(T bean, VoidMethod<T> voidMethod) {
    Class<T> beanClass = getRealClass(bean);
    return getVoidMethodName(beanClass, voidMethod);
  }

  /**
   * Returns the name of the method that the given lambda invokes, see {@link #getVoidMethod(Class,
   * VoidMethod)}.
   *
   * @param beanClass the bean class
   * @param voidMethod a lambda that invokes exactly one method of the bean without capturing
   *     variables
   * @param <T> the bean type
   * @return the method name
   */
  @NotNull
  public static <T> String getVoidMethodName(Class<T> beanClass, VoidMethod<T> voidMethod) {
    Method method = getVoidMethod(beanClass, voidMethod);
    return method.getName();
  }

  /**
   * Determines the method that the given lambda invokes, for example {@code MyBean::reset}. The
   * lambda is not invoked on a real instance, so the method is not executed.
   *
   * @param beanClass the bean class
   * @param voidMethod a lambda that invokes exactly one parameterless method of the bean without
   *     capturing variables
   * @param <T> the bean type
   * @return the invoked method
   * @throws IllegalArgumentException if the lambda captures variables or the method cannot be
   *     captured, for example because it is final or private
   */
  @NotNull
  public static <T> Method getVoidMethod(Class<T> beanClass, VoidMethod<T> voidMethod) {
    PropertyDescriptorCache<T> cache = PropertyUtils.getCache(beanClass);
    return cache.getMethod(voidMethod);
  }

  /**
   * Determines the getter that the given method reference invokes, see {@link
   * PropertyUtils#findMethodByGetter(Class, TypedPropertyGetter)}.
   *
   * @param beanClass the bean class
   * @param getterMethod a lambda that calls exactly one getter of the bean without capturing
   *     variables
   * @param <T> the bean type
   * @return the invoked getter
   * @throws IllegalArgumentException if the lambda captures variables or the getter cannot be
   *     captured, for example because it is final or private
   */
  @NotNull
  public static <T> Method getMethod(Class<T> beanClass, PropertyGetter<T> getterMethod) {
    PropertyDescriptorCache<T> cache = PropertyUtils.getCache(beanClass);
    return cache.getMethod(getterMethod);
  }

  /**
   * Determines the getter that the given method reference invokes on the {@linkplain
   * #getRealClass(Object) real class} of the bean.
   *
   * @param bean the bean whose real class is used
   * @param getterMethod a lambda that calls exactly one getter of the bean without capturing
   *     variables
   * @param <T> the bean type
   * @return the invoked getter
   * @throws IllegalArgumentException if the lambda captures variables or the getter cannot be
   *     captured, for example because it is final or private
   */
  @NotNull
  public static <T> Method getMethod(T bean, PropertyGetter<T> getterMethod) {
    Class<T> beanClass = getRealClass(bean);
    return getMethod(beanClass, getterMethod);
  }

  /**
   * Returns the name of the getter that the given method reference invokes, see {@link
   * #getMethod(Object, PropertyGetter)}.
   *
   * @param bean the bean whose real class is used
   * @param getterMethod a lambda that calls exactly one getter of the bean without capturing
   *     variables
   * @param <T> the bean type
   * @return the getter name
   */
  @NotNull
  public static <T> String getMethodName(T bean, PropertyGetter<T> getterMethod) {
    Class<T> beanClass = getRealClass(bean);
    return getMethodName(beanClass, getterMethod);
  }

  /**
   * Returns the name of the getter that the given method reference invokes, see {@link
   * #getMethod(Class, PropertyGetter)}.
   *
   * @param beanClass the bean class
   * @param getterMethod a lambda that calls exactly one getter of the bean without capturing
   *     variables
   * @param <T> the bean type
   * @return the getter name
   */
  @NotNull
  public static <T> String getMethodName(Class<T> beanClass, PropertyGetter<T> getterMethod) {
    Method method = getMethod(beanClass, getterMethod);
    return method.getName();
  }

  /**
   * Alias for {@link #getVoidMethod(Class, VoidMethod)}.
   *
   * @param beanClass the bean class
   * @param voidMethod a lambda that invokes exactly one parameterless method of the bean without
   *     capturing variables
   * @param <T> the bean type
   * @return the invoked method
   */
  @NotNull
  public static <T> Method getMethod(Class<T> beanClass, VoidMethod<T> voidMethod) {
    return getVoidMethod(beanClass, voidMethod);
  }

  /**
   * Alias for {@link #getVoidMethodName(Object, VoidMethod)}.
   *
   * @param bean the bean whose real class is used
   * @param voidMethod a lambda that invokes exactly one parameterless method of the bean without
   *     capturing variables
   * @param <T> the bean type
   * @return the method name
   */
  @NotNull
  public static <T> String getMethodName(T bean, VoidMethod<T> voidMethod) {
    return getVoidMethodName(bean, voidMethod);
  }

  /**
   * Alias for {@link #getVoidMethodName(Class, VoidMethod)}.
   *
   * @param beanClass the bean class
   * @param voidMethod a lambda that invokes exactly one parameterless method of the bean without
   *     capturing variables
   * @param <T> the bean type
   * @return the method name
   */
  @NotNull
  public static <T> String getMethodName(Class<T> beanClass, VoidMethod<T> voidMethod) {
    return getVoidMethodName(beanClass, voidMethod);
  }

  /**
   * Checks whether the object is a proxy, see {@link #isProxyClass(Class)}.
   *
   * @param object the object to check, may be {@code null}
   * @return {@code true} if the object is a proxy, {@code false} otherwise, also for {@code null}
   */
  public static boolean isProxy(Object object) {
    return object != null && isProxyClass(object.getClass());
  }

  /**
   * Detects JDK proxies and, by their class name, proxies created by Byte Buddy, Hibernate, cglib
   * and javassist.
   *
   * @param clazz the class to check, may be {@code null}
   * @return {@code true} if the class is a proxy class, {@code false} otherwise, also for {@code
   *     null}
   */
  public static boolean isProxyClass(Class<?> clazz) {
    if (clazz == null) {
      return false;
    }

    if (Proxy.isProxyClass(clazz)) {
      return true;
    }

    return matchesWellKnownProxyClassNamePattern(clazz.getName());
  }

  static boolean matchesWellKnownProxyClassNamePattern(String className) {
    return className.contains(BYTE_BUDDY_CLASS_SEPARATOR)
        || className.contains(JAVASSIST_CLASS_SEPARATOR)
        || className.contains(HIBERNATE_OLD_PROXY_CLASS_SEPARATOR)
        || className.endsWith(HIBERNATE_NEW_PROXY_CLASS_SUFFIX);
  }

  /**
   * Compares the name and parameter types of two methods, ignoring the declaring class and the
   * return type.
   *
   * @param oneMethod the first method
   * @param otherMethod the second method
   * @return {@code true} if both methods have the same signature
   */
  public static boolean haveSameSignature(Method oneMethod, Method otherMethod) {
    return new MethodSignature(oneMethod).equals(new MethodSignature(otherMethod));
  }

  /**
   * Finds the public methods, including inherited ones, whose parameter types are exactly the given
   * ones.
   *
   * @param classToSearchIn the class to search in
   * @param argumentTypes the exact parameter types of the methods to find
   * @return the matching methods, in no particular order
   */
  public static List<Method> findMethodsByArgumentTypes(
      Class<?> classToSearchIn, Class<?>... argumentTypes) {
    return Stream.of(classToSearchIn.getMethods())
        .filter(method -> Arrays.equals(method.getParameterTypes(), argumentTypes))
        .collect(Collectors.toList());
  }

  /**
   * Checks whether the class or one of its superclasses or interfaces declares a method with the
   * signature of the given method, see {@link #getAllDeclaredMethods(Class)}.
   *
   * @param clazz the class to search in
   * @param method the method whose signature to look for
   * @return {@code true} if such a method exists
   */
  public static boolean hasMethodWithSameSignature(Class<?> clazz, Method method) {
    Set<MethodSignature> methods = methodsSignaturesCache.get(clazz);
    return methods.contains(new MethodSignature(method));
  }

  /**
   * Unlike {@link Class#getDeclaredMethods()}, also includes the methods declared in superclasses
   * and interfaces, except {@link Object}. Unlike {@link Class#getMethods()}, also includes
   * non-public methods.
   *
   * @param clazz the class to inspect
   * @return an unmodifiable set of methods
   */
  public static Set<Method> getAllDeclaredMethods(Class<?> clazz) {
    Set<Method> methods = new LinkedHashSet<>(Arrays.asList(clazz.getDeclaredMethods()));
    if (clazz.getSuperclass() != null && !clazz.getSuperclass().equals(Object.class)) {
      methods.addAll(getAllDeclaredMethods(clazz.getSuperclass()));
    }
    for (Class<?> interfaceClass : clazz.getInterfaces()) {
      methods.addAll(getAllDeclaredMethods(interfaceClass));
    }
    return Collections.unmodifiableSet(methods);
  }

  /**
   * Returns the signatures of all methods from {@link #getAllDeclaredMethods(Class)}.
   *
   * @param clazz the class to inspect
   * @return the signatures, sorted
   */
  public static Set<MethodSignature> getAllDeclaredMethodSignatures(Class<?> clazz) {
    return getAllDeclaredMethods(clazz).stream()
        .map(MethodSignature::new)
        .collect(Collectors.toCollection(TreeSet::new));
  }

  /**
   * Unlike {@link Method#getAnnotation(Class)}, also finds the annotation on overridden methods in
   * superclasses and interfaces.
   *
   * @param method the method to look at
   * @param annotationType the annotation to look for
   * @param <A> the annotation type
   * @return the annotation, or {@code null} if neither the method nor an overridden method has it
   */
  public static <A extends Annotation> A findAnnotation(Method method, Class<A> annotationType) {
    A annotation = method.getAnnotation(annotationType);
    if (annotation != null) {
      return annotation;
    }
    return findAnnotation(method.getDeclaringClass(), method, annotationType);
  }

  private static <A extends Annotation> A findAnnotation(
      Class<?> declaringClass, Method method, Class<A> annotationType) {
    if (declaringClass == null || declaringClass.equals(Object.class)) {
      return null;
    }
    if (declaringClass.getSuperclass() != null) {
      for (Method methodCandidate : declaringClass.getSuperclass().getMethods()) {
        if (isOverride(method, methodCandidate)) {
          A annotation = findAnnotation(methodCandidate, annotationType);
          if (annotation != null) {
            return annotation;
          }
        }
      }
    }
    for (Class<?> interfaceClass : declaringClass.getInterfaces()) {
      for (Method methodCandidate : interfaceClass.getDeclaredMethods()) {
        if (isOverride(method, methodCandidate)) {
          A annotation = findAnnotation(methodCandidate, annotationType);
          if (annotation != null) {
            return annotation;
          }
        }
      }
      A annotation = findAnnotation(interfaceClass, method, annotationType);
      if (annotation != null) {
        return annotation;
      }
    }
    return findAnnotation(declaringClass.getSuperclass(), method, annotationType);
  }

  private static boolean isOverride(Method method, Method candidate) {
    return method.getName().equals(candidate.getName())
        && candidate.getParameterCount() == method.getParameterCount()
        && Arrays.equals(candidate.getParameterTypes(), method.getParameterTypes());
  }
}
