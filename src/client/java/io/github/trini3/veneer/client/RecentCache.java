package io.github.trini3.veneer.client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;

/**
 * A small thread-safe cache that keeps what was used recently. New entries go into a young map; once it holds more
 * than {@code capacity} entries it becomes the old map and the previous old map is dropped. Entries found in the old
 * map move back into the young one. Unlike clearing everything when full, a working set a little over capacity keeps
 * most of its entries, and lookups never lock. A race can only cost a duplicate computation, never a wrong value.
 */
final class RecentCache<K, V> {
	private final int capacity;
	private volatile ConcurrentHashMap<K, V> young = new ConcurrentHashMap<>();
	private volatile Map<K, V> old = Map.of();

	RecentCache(int capacity) {
		this.capacity = capacity;
	}

	@Nullable V get(K key) {
		V value = young.get(key);

		if (value == null) {
			value = old.get(key);

			if (value != null) {
				put(key, value);
			}
		}

		return value;
	}

	void put(K key, V value) {
		ConcurrentHashMap<K, V> map = young;
		map.put(key, value);

		if (map.size() > capacity) {
			synchronized (this) {
				if (young == map) {
					old = map;
					young = new ConcurrentHashMap<>();
				}
			}
		}
	}
}
