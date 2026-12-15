package com.fongmi.android.tv.model;

public final class HomeUpdateGate<T> {
    private T pending;

    // 浏览当前来源时暂存最新首页结果。
    public boolean defer(T value, boolean sameSource, boolean browsing) {
        if (sameSource && browsing) {
            pending = value;
            return true;
        }
        pending = null;
        return false;
    }

    // 取出并清除待展示的首页结果。
    public T take() {
        T value = pending;
        pending = null;
        return value;
    }

    // 换源或销毁时丢弃旧结果。
    public void clear() { pending = null; }
}
