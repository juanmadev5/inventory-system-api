package com.jm.inventory.infrastructure.platform.cache;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
class FailOpenCacheManager implements CacheManager {

    private final CacheManager target;
    private final Map<String, Cache> decoratedCachesByName = new ConcurrentHashMap<>();

    @Override
    public Cache getCache(String name) {
        Cache targetCache = target.getCache(name);
        if (targetCache == null) {
            return null;
        }
        return decoratedCachesByName.computeIfAbsent(name, cacheName -> new FailOpenCache(targetCache));
    }

    @Override
    public Collection<String> getCacheNames() {
        return target.getCacheNames();
    }
}
