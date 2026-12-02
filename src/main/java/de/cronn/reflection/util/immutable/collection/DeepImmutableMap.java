package de.cronn.reflection.util.immutable.collection;

import de.cronn.reflection.util.immutable.Immutable;
import de.cronn.reflection.util.immutable.ImmutableProxy;
import de.cronn.reflection.util.immutable.ImmutableProxyOption;
import java.io.Serial;
import java.io.Serializable;
import java.util.AbstractMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Read-only view of a map whose keys and values are wrapped into immutable proxies when they are
 * accessed, see {@link ImmutableProxy#create(Map, ImmutableProxyOption...)}. All modifying methods
 * throw {@link UnsupportedOperationException}.
 *
 * <p>Internal: only public because {@link ImmutableProxy} creates it from another package, and it
 * cannot move without breaking the deserialization of existing views. Not part of the API, use the
 * type that {@code ImmutableProxy.create} returns.
 *
 * @param <K> the key type
 * @param <V> the value type
 */
public class DeepImmutableMap<K, V> extends AbstractMap<K, V> implements Immutable, Serializable {

  @Serial private static final long serialVersionUID = 1L;

  static final String IMMUTABLE_MESSAGE = "This map is immutable";

  /** The wrapped map. */
  private final Map<K, V> delegate;

  /** The options for wrapping keys and values. */
  final ImmutableProxyOption[] options;

  /** The proxies of the keys by identity of the original. */
  private final Map<K, K> immutableKeyCache = new IdentityHashMap<>();

  /** The proxies of the values by identity of the original. */
  private final Map<V, V> immutableValueCache = new IdentityHashMap<>();

  /**
   * Creates a view of the map.
   *
   * @param delegate the map to wrap
   * @param options the options to apply to the keys and values
   */
  public DeepImmutableMap(Map<K, V> delegate, ImmutableProxyOption[] options) {
    this.delegate = delegate;
    this.options = options;
  }

  K getImmutableKey(K key) {
    return immutableKeyCache.computeIfAbsent(key, this::createImmutableProxy);
  }

  private <T> T createImmutableProxy(T object) {
    return ImmutableProxy.create(object, options);
  }

  V getImmutableValue(V value) {
    return immutableValueCache.computeIfAbsent(value, this::createImmutableProxy);
  }

  @Override
  public V get(Object key) {
    V value = delegate.get(key);
    return getImmutableValue(value);
  }

  @Override
  public Set<Entry<K, V>> entrySet() {
    return new DeepImmutableEntrySet<>(delegate.entrySet(), this);
  }

  @Override
  public V put(K key, V value) {
    throw new UnsupportedOperationException(IMMUTABLE_MESSAGE);
  }

  @Override
  public V remove(Object key) {
    throw new UnsupportedOperationException(IMMUTABLE_MESSAGE);
  }
}
