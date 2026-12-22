package com.luacore.runtime.vm;

import org.squiddev.cobalt.LuaError;
import org.squiddev.cobalt.LuaState;
import org.squiddev.cobalt.debug.DebugFrame;
import org.squiddev.cobalt.debug.DebugHook;
import org.squiddev.cobalt.debug.DebugState;

/**
 * Instruction-count and wall-clock watchdog attached to Cobalt's DebugState.
 * Prevents runaway infinite loops in user Lua scripts from freezing a Minecraft server or client.
 */
public final class ExecutionWatchdog implements DebugHook {
    public static final int HOOK_INTERVAL_INSTRUCTIONS = 10_000;
    public static final long DEFAULT_MAX_INSTRUCTIONS = 5_000_000L;
    public static final long DEFAULT_MAX_MILLIS = 3_000L;

    private long maxInstructions;
    private long maxMillis;
    private long executedInstructions;
    private long deadlineNanos;
    private boolean active;

    public ExecutionWatchdog() {
        this(DEFAULT_MAX_INSTRUCTIONS, DEFAULT_MAX_MILLIS);
    }

    public ExecutionWatchdog(long maxInstructions, long maxMillis) {
        this.maxInstructions = Math.max(HOOK_INTERVAL_INSTRUCTIONS, maxInstructions);
        this.maxMillis = Math.max(50L, maxMillis);
    }

    public void attach(LuaState state) {
        DebugState.get(state).setHook(this, false, false, false, HOOK_INTERVAL_INSTRUCTIONS);
    }

    public void setLimits(long maxInstructions, long maxMillis) {
        this.maxInstructions = Math.max(HOOK_INTERVAL_INSTRUCTIONS, maxInstructions);
        this.maxMillis = Math.max(50L, maxMillis);
    }

    public void beginExecution() {
        this.executedInstructions = 0L;
        this.deadlineNanos = System.nanoTime() + (maxMillis * 1_000_000L);
        this.active = true;
    }

    public void endExecution() {
        this.active = false;
    }

    @Override
    public boolean inheritHook() {
        return true;
    }

    @Override
    public void onCount(LuaState state, DebugState ds, DebugFrame frame) throws LuaError {
        if (!active) {
            return;
        }
        executedInstructions += HOOK_INTERVAL_INSTRUCTIONS;
        if (executedInstructions > maxInstructions) {
            throw new LuaError("LuaCore watchdog aborted script: exceeded " + maxInstructions
                    + " instructions (possible infinite loop at " + safeLocation(frame) + ")");
        }
        if (System.nanoTime() > deadlineNanos) {
            throw new LuaError("LuaCore watchdog aborted script: exceeded " + maxMillis
                    + "ms execution timeout at " + safeLocation(frame));
        }
    }

    private static String safeLocation(DebugFrame frame) {
        if (frame == null) {
            return "<unknown>";
        }
        String src = frame.sourceLine();
        return src == null ? "<lua>" : src;
    }
}
