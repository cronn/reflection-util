package de.cronn.reflection.util.immutable;

import de.cronn.reflection.util.ClassUtils;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.bytebuddy.description.method.MethodDescription;
import net.bytebuddy.implementation.bind.annotation.AllArguments;
import net.bytebuddy.implementation.bind.annotation.FieldValue;
import net.bytebuddy.implementation.bind.annotation.Origin;
import net.bytebuddy.implementation.bind.annotation.RuntimeType;
import net.bytebuddy.matcher.ElementMatchers;

/** Internal: only public because generated proxy classes call it. Not part of the API. */
public final class GenericImmutableProxyForwarder {

  private static final Map<Method, Boolean> shouldProxyReturnValueCache = new ConcurrentHashMap<>();

  private GenericImmutableProxyForwarder() {}

  /**
   * Forwards the call to the delegate and wraps the result into an immutable proxy unless it is
   * immutable or the method is annotated with {@link ReadOnly#proxyReturnValue() proxyReturnValue =
   * false}.
   *
   * @param method the invoked method
   * @param delegate the original object
   * @param options the options of the proxy, may be {@code null}
   * @param args the arguments of the invocation
   * @return the result of the delegate, possibly wrapped
   * @throws InvocationTargetException if the delegate throws
   * @throws IllegalAccessException if the method is not accessible
   */
  @RuntimeType
  public static Object forward(
      @Origin Method method,
      @FieldValue(ImmutableProxy.DELEGATE_FIELD_NAME) Object delegate,
      @FieldValue(ImmutableProxy.OPTIONS) ImmutableProxyOption[] options,
      @AllArguments Object[] args)
      throws InvocationTargetException, IllegalAccessException {
    Object value = method.invoke(delegate, args);
    if (ImmutableProxy.isImmutable(value)) {
      return value;
    }
    if (!shouldProxyReturnValue(method)) {
      return value;
    }
    if (value instanceof Collection) {
      return createImmutableCollection(value, method, options);
    } else if (value instanceof Map) {
      return createImmutableMap(value, method, options);
    } else {
      return ImmutableProxy.create(value, options);
    }
  }

  @SuppressWarnings("boxing")
  private static boolean shouldProxyReturnValue(Method method) {
    return shouldProxyReturnValueCache
        .computeIfAbsent(
            method,
            m -> {
              if (isCloneMethod(m)) {
                return false;
              }
              ReadOnly readOnlyAnnotation = ClassUtils.findAnnotation(m, ReadOnly.class);
              return readOnlyAnnotation == null || readOnlyAnnotation.proxyReturnValue();
            })
        .booleanValue();
  }

  private static boolean isCloneMethod(Method method) {
    return ElementMatchers.isClone().matches(new MethodDescription.ForLoadedMethod(method));
  }

  private static Object createImmutableCollection(
      Object value, Method method, ImmutableProxyOption[] options) {
    Class<?> returnType = method.getReturnType();
    if (returnType.equals(Set.class)) {
      Set<?> collection = (Set<?>) value;
      return ImmutableProxy.create(collection, options);
    } else if (returnType.equals(List.class)) {
      List<?> collection = (List<?>) value;
      return ImmutableProxy.create(collection, options);
    } else if (returnType.equals(Collection.class) || returnType.equals(Iterable.class)) {
      Collection<?> collection = (Collection<?>) value;
      return ImmutableProxy.create(collection, options);
    } else {
      throw new UnsupportedOperationException(
          "Cannot create immutable collection for "
              + describeMethod(method)
              + "."
              + " The return type is unknown or too specific: "
              + returnType
              + "."
              + " Consider to define a more generic type: Set/List/Collection");
    }
  }

  private static Object createImmutableMap(
      Object value, Method method, ImmutableProxyOption[] options) {
    Class<?> returnType = method.getReturnType();
    if (returnType.equals(Map.class)) {
      Map<?, ?> map = (Map<?, ?>) value;
      return ImmutableProxy.create(map, options);
    } else {
      throw new UnsupportedOperationException(
          "Cannot create immutable map for "
              + describeMethod(method)
              + "."
              + " The return type is unknown or too specific: "
              + returnType
              + "."
              + " Consider to define a more generic type: Map");
    }
  }

  private static String describeMethod(Method method) {
    return method.getDeclaringClass().getSimpleName() + "." + method.getName();
  }
}
