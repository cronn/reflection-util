package de.cronn.reflection.util.immutable.collection;

import de.cronn.reflection.util.immutable.Immutable;
import de.cronn.reflection.util.immutable.ImmutableProxy;
import de.cronn.reflection.util.immutable.ImmutableProxyOption;
import java.io.Serial;
import java.io.Serializable;
import java.util.AbstractCollection;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;

/**
 * Read-only view of a collection whose elements are wrapped into immutable proxies when they are
 * accessed, see {@link ImmutableProxy#create(Collection, ImmutableProxyOption...)}. All modifying
 * methods throw {@link UnsupportedOperationException}.
 *
 * <p>Internal: only public because {@link ImmutableProxy} creates it from another package, and it
 * cannot move without breaking the deserialization of existing views. Not part of the API, use the
 * type that {@code ImmutableProxy.create} returns.
 *
 * @param <E> the element type
 */
public class DeepImmutableCollection<E> extends AbstractCollection<E>
    implements Collection<E>, Immutable, Serializable {

  @Serial private static final long serialVersionUID = 1L;

  /** The wrapped collection. */
  private final Collection<E> delegate;

  /** The options for wrapping the elements. */
  protected final ImmutableProxyOption[] options;

  /** The message of the exception thrown on modification. */
  private final String immutableMessage;

  /** The proxies of the elements by identity of the original. */
  private final Map<E, E> immutableProxyCache = new IdentityHashMap<>();

  /**
   * Creates a view of the collection.
   *
   * @param delegate the collection to wrap, not {@code null}
   * @param options the options to apply to the elements
   */
  public DeepImmutableCollection(Collection<E> delegate, ImmutableProxyOption[] options) {
    this(delegate, options, "This collection is immutable");
  }

  DeepImmutableCollection(
      Collection<E> delegate, ImmutableProxyOption[] options, String immutableMessage) {
    this.delegate = Objects.requireNonNull(delegate);
    this.options = options;
    this.immutableMessage = immutableMessage;
  }

  E getImmutableElement(E element) {
    return immutableProxyCache.computeIfAbsent(element, this::createImmutableElement);
  }

  E createImmutableElement(E value) {
    return ImmutableProxy.create(value, options);
  }

  @Override
  public int size() {
    return delegate.size();
  }

  @Override
  public boolean isEmpty() {
    return delegate.isEmpty();
  }

  @Override
  public boolean contains(Object o) {
    return delegate.contains(o);
  }

  @NotNull
  @Override
  public Iterator<E> iterator() {
    return new ImmutableIterator<>(this, delegate.iterator(), immutableMessage);
  }

  @Override
  public boolean containsAll(@NotNull Collection<?> c) {
    return delegate.containsAll(c);
  }

  @Override
  public boolean equals(Object o) {
    return delegate.equals(o);
  }

  @Override
  public int hashCode() {
    return delegate.hashCode();
  }

  @Override
  public boolean add(E t) {
    throw new UnsupportedOperationException(immutableMessage);
  }

  @Override
  public boolean remove(Object o) {
    throw new UnsupportedOperationException(immutableMessage);
  }

  @Override
  public boolean addAll(@NotNull Collection<? extends E> c) {
    throw new UnsupportedOperationException(immutableMessage);
  }

  @Override
  public boolean removeAll(@NotNull Collection<?> c) {
    throw new UnsupportedOperationException(immutableMessage);
  }

  @Override
  public boolean retainAll(@NotNull Collection<?> c) {
    throw new UnsupportedOperationException(immutableMessage);
  }

  @Override
  public void clear() {
    throw new UnsupportedOperationException(immutableMessage);
  }
}
