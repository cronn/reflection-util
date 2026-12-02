package de.cronn.reflection.util.immutable.collection;

import de.cronn.reflection.util.immutable.ImmutableProxy;
import de.cronn.reflection.util.immutable.ImmutableProxyOption;
import java.io.Serial;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.ListIterator;
import org.jetbrains.annotations.NotNull;

/**
 * Read-only view of a list whose elements are wrapped into immutable proxies when they are
 * accessed, see {@link ImmutableProxy#create(List, ImmutableProxyOption...)}. All modifying methods
 * throw {@link UnsupportedOperationException}.
 *
 * <p>Internal: only public because {@link ImmutableProxy} creates it from another package, and it
 * cannot move without breaking the deserialization of existing views. Not part of the API, use the
 * type that {@code ImmutableProxy.create} returns.
 *
 * @param <E> the element type
 */
public class DeepImmutableList<E> extends DeepImmutableCollection<E> implements List<E> {

  @Serial private static final long serialVersionUID = 1L;

  private static final String IMMUTABLE_MESSAGE = "This list is immutable";

  /** The wrapped list. */
  private final List<E> listDelegate;

  /**
   * Creates a view of the list.
   *
   * @param list the list to wrap, not {@code null}
   * @param options the options to apply to the elements
   */
  public DeepImmutableList(List<E> list, ImmutableProxyOption[] options) {
    super(list, options, IMMUTABLE_MESSAGE);
    this.listDelegate = list;
  }

  /**
   * Creates a view of a single-element list.
   *
   * @param elements the only element
   * @param options the options to apply to the element
   * @param <T> the element type
   * @return the view
   */
  public static <T> DeepImmutableList<T> of(T elements, ImmutableProxyOption... options) {
    return new DeepImmutableList<>(Collections.singletonList(elements), options);
  }

  /**
   * Creates a view of a two-element list.
   *
   * @param e1 the first element
   * @param e2 the second element
   * @param options the options to apply to the elements
   * @param <T> the element type
   * @return the view
   */
  public static <T> DeepImmutableList<T> of(T e1, T e2, ImmutableProxyOption... options) {
    return new DeepImmutableList<>(Arrays.asList(e1, e2), options);
  }

  /**
   * Creates a view of a three-element list.
   *
   * @param e1 the first element
   * @param e2 the second element
   * @param e3 the third element
   * @param options the options to apply to the elements
   * @param <T> the element type
   * @return the view
   */
  public static <T> DeepImmutableList<T> of(T e1, T e2, T e3, ImmutableProxyOption... options) {
    return new DeepImmutableList<>(Arrays.asList(e1, e2, e3), options);
  }

  @Override
  public E get(int index) {
    E element = listDelegate.get(index);
    return getImmutableElement(element);
  }

  @Override
  public int indexOf(Object o) {
    return listDelegate.indexOf(o);
  }

  @Override
  public int lastIndexOf(Object o) {
    return listDelegate.lastIndexOf(o);
  }

  @NotNull
  @Override
  public ListIterator<E> listIterator() {
    return new ImmutableListIterator<>(this, listDelegate.listIterator());
  }

  @NotNull
  @Override
  public ListIterator<E> listIterator(int index) {
    return new ImmutableListIterator<>(this, listDelegate.listIterator(index));
  }

  @NotNull
  @Override
  public List<E> subList(int fromIndex, int toIndex) {
    return new DeepImmutableList<>(listDelegate.subList(fromIndex, toIndex), options);
  }

  @Override
  public E set(int index, E element) {
    throw new UnsupportedOperationException(IMMUTABLE_MESSAGE);
  }

  @Override
  public void add(int index, E element) {
    throw new UnsupportedOperationException(IMMUTABLE_MESSAGE);
  }

  @Override
  public E remove(int index) {
    throw new UnsupportedOperationException(IMMUTABLE_MESSAGE);
  }

  @Override
  public boolean addAll(int index, @NotNull Collection<? extends E> c) {
    throw new UnsupportedOperationException(IMMUTABLE_MESSAGE);
  }

  @Override
  public void sort(Comparator<? super E> c) {
    throw new UnsupportedOperationException(IMMUTABLE_MESSAGE);
  }
}
