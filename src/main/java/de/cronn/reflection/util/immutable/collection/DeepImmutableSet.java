package de.cronn.reflection.util.immutable.collection;

import de.cronn.reflection.util.immutable.ImmutableProxy;
import de.cronn.reflection.util.immutable.ImmutableProxyOption;
import java.io.Serial;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Read-only view of a set whose elements are wrapped into immutable proxies when they are accessed,
 * see {@link ImmutableProxy#create(Set, ImmutableProxyOption...)}. All modifying methods throw
 * {@link UnsupportedOperationException}.
 *
 * <p>Internal: only public because {@link ImmutableProxy} creates it from another package, and it
 * cannot move without breaking the deserialization of existing views. Not part of the API, use the
 * type that {@code ImmutableProxy.create} returns.
 *
 * @param <E> the element type
 */
public class DeepImmutableSet<E> extends DeepImmutableCollection<E> implements Set<E> {

  @Serial private static final long serialVersionUID = 1L;

  /**
   * Creates a view of the set.
   *
   * @param set the set to wrap, not {@code null}
   * @param options the options to apply to the elements
   */
  public DeepImmutableSet(Set<E> set, ImmutableProxyOption[] options) {
    super(set, options, "This set is immutable");
  }

  /**
   * Creates a view of a single-element set.
   *
   * @param element the only element
   * @param options the options to apply to the element
   * @param <T> the element type
   * @return the view
   */
  public static <T> DeepImmutableSet<T> of(T element, ImmutableProxyOption... options) {
    return new DeepImmutableSet<>(Collections.singleton(element), options);
  }

  /**
   * Creates a view of a two-element set that iterates in the given order.
   *
   * @param e1 the first element
   * @param e2 the second element
   * @param options the options to apply to the elements
   * @param <T> the element type
   * @return the view
   */
  public static <T> DeepImmutableSet<T> of(T e1, T e2, ImmutableProxyOption... options) {
    return new DeepImmutableSet<>(new LinkedHashSet<>(Arrays.asList(e1, e2)), options);
  }

  /**
   * Creates a view of a three-element set that iterates in the given order. Equal elements are
   * merged.
   *
   * @param e1 the first element
   * @param e2 the second element
   * @param e3 the third element
   * @param options the options to apply to the elements
   * @param <T> the element type
   * @return the view
   */
  public static <T> DeepImmutableSet<T> of(T e1, T e2, T e3, ImmutableProxyOption... options) {
    return new DeepImmutableSet<>(new LinkedHashSet<>(Arrays.asList(e1, e2, e3)), options);
  }
}
