package com.asterion.foundry;
/** Copy-on-write render visibility, with independent identity beyond the first 64 parts. */
public final class PartVisibility {
    private volatile boolean[] hidden;
    public PartVisibility(int count) {
        if (count < 0) throw new IllegalArgumentException("Invalid part count");
        hidden = new boolean[count];
    }
    public boolean visible(int part) { return !hidden[part]; }
    public synchronized void set(int part, boolean visible) {
        boolean[] next = hidden.clone(); next[part] = !visible; hidden = next;
    }
    public boolean[] snapshot() { return hidden.clone(); }
}
