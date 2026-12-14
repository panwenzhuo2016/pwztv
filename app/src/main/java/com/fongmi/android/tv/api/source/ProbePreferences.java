package com.fongmi.android.tv.api.source;

import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public final class ProbePreferences implements SharedPreferences {
    private static final Object REMOVED = new Object();
    private final Map<String, Object> values = new HashMap<>();
    private final Set<OnSharedPreferenceChangeListener> listeners = new HashSet<>();

    // 复制原有设置供隔离检测读取。
    public ProbePreferences(SharedPreferences source) {
        values.putAll(source.getAll());
    }

    // 返回隔离设置的完整快照。
    @Override public synchronized Map<String, ?> getAll() { return new HashMap<>(values); }

    // 读取隔离设置中的字符串。
    @Override public synchronized String getString(String key, String fallback) { return values.containsKey(key) ? (String) values.get(key) : fallback; }

    // 读取隔离设置中的字符串集合。
    @Override public synchronized Set<String> getStringSet(String key, Set<String> fallback) {
        Object value = values.get(key);
        if (value == null) return fallback;
        return new HashSet<>((Set<String>) value);
    }

    // 读取隔离设置中的整数。
    @Override public synchronized int getInt(String key, int fallback) { return values.containsKey(key) ? (Integer) values.get(key) : fallback; }

    // 读取隔离设置中的长整数。
    @Override public synchronized long getLong(String key, long fallback) { return values.containsKey(key) ? (Long) values.get(key) : fallback; }

    // 读取隔离设置中的浮点数。
    @Override public synchronized float getFloat(String key, float fallback) { return values.containsKey(key) ? (Float) values.get(key) : fallback; }

    // 读取隔离设置中的布尔值。
    @Override public synchronized boolean getBoolean(String key, boolean fallback) { return values.containsKey(key) ? (Boolean) values.get(key) : fallback; }

    // 查询隔离设置是否存在指定键。
    @Override public synchronized boolean contains(String key) { return values.containsKey(key); }

    // 创建只作用于内存的设置编辑器。
    @Override public Editor edit() { return new MemoryEditor(); }

    // 注册隔离设置变化监听。
    @Override public synchronized void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) { listeners.add(listener); }

    // 移除隔离设置变化监听。
    @Override public synchronized void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener listener) { listeners.remove(listener); }

    private final class MemoryEditor implements Editor {
        private final Map<String, Object> updates = new HashMap<>();
        private boolean clear;

        // 暂存字符串设置。
        @Override public Editor putString(String key, String value) { updates.put(key, value == null ? REMOVED : value); return this; }

        // 暂存字符串集合设置。
        @Override public Editor putStringSet(String key, Set<String> value) { updates.put(key, value == null ? REMOVED : new HashSet<>(value)); return this; }

        // 暂存整数设置。
        @Override public Editor putInt(String key, int value) { updates.put(key, value); return this; }

        // 暂存长整数设置。
        @Override public Editor putLong(String key, long value) { updates.put(key, value); return this; }

        // 暂存浮点数设置。
        @Override public Editor putFloat(String key, float value) { updates.put(key, value); return this; }

        // 暂存布尔设置。
        @Override public Editor putBoolean(String key, boolean value) { updates.put(key, value); return this; }

        // 暂存指定设置的删除操作。
        @Override public Editor remove(String key) { updates.put(key, REMOVED); return this; }

        // 暂存隔离设置的清空操作。
        @Override public Editor clear() { clear = true; return this; }

        // 提交隔离设置且不写入真实文件。
        @Override public boolean commit() {
            Set<OnSharedPreferenceChangeListener> observers;
            synchronized (ProbePreferences.this) {
                if (clear) values.clear();
                updates.forEach((key, value) -> { if (value == REMOVED) values.remove(key); else values.put(key, value); });
                observers = new HashSet<>(listeners);
            }
            for (String key : updates.keySet()) for (OnSharedPreferenceChangeListener observer : observers) observer.onSharedPreferenceChanged(ProbePreferences.this, key);
            return true;
        }

        // 应用隔离设置且不写入真实文件。
        @Override public void apply() { commit(); }
    }
}
