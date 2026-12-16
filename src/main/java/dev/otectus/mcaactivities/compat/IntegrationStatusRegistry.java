package dev.otectus.mcaactivities.compat;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Tracks detected optional companion integrations, enabled state, and quarantine diagnostics.
 */
public final class IntegrationStatusRegistry {
    public enum Status {
        ACTIVE,
        DISABLED_BY_CONFIG,
        NOT_INSTALLED,
        UNAVAILABLE_API,
        ERROR
    }

    public record Entry(String modId, String displayName, Status status, String detail) {}

    private final Map<String, Entry> entries = Collections.synchronizedMap(new LinkedHashMap<>());

    public void record(String modId, String displayName, Status status, String detail) {
        entries.put(modId, new Entry(modId, displayName, status, detail == null ? "" : detail));
    }

    public Entry get(String modId) {
        return entries.get(modId);
    }

    public Map<String, Entry> all() {
        synchronized (entries) {
            return Collections.unmodifiableMap(new LinkedHashMap<>(entries));
        }
    }

    public void clear() {
        entries.clear();
    }
}
