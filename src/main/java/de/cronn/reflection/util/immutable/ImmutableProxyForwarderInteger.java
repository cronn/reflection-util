package de.cronn.reflection.util.immutable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import net.bytebuddy.implementation.bind.annotation.AllArguments;
import net.bytebuddy.implementation.bind.annotation.FieldValue;
import net.bytebuddy.implementation.bind.annotation.Origin;

/** Internal: only public because generated proxy classes call it. Not part of the API. */
public final class ImmutableProxyForwarderInteger {

  private ImmutableProxyForwarderInteger() {}

  /**
   * Forwards the call to the delegate.
   *
   * @param method the invoked method
   * @param delegate the original object
   * @param args the arguments of the invocation
   * @return the result of the delegate
   * @throws InvocationTargetException if the delegate throws
   * @throws IllegalAccessException if the method is not accessible
   */
  public static Integer forward(
      @Origin Method method,
      @FieldValue(ImmutableProxy.DELEGATE_FIELD_NAME) Object delegate,
      @AllArguments Object[] args)
      throws InvocationTargetException, IllegalAccessException {
    return (Integer) method.invoke(delegate, args);
  }
}
