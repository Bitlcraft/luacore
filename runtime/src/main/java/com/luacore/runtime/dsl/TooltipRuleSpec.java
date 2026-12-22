package com.luacore.runtime.dsl;

import java.util.List;
import java.util.Map;

/**
 * Pure-JVM declarative tooltip modification spec.
 * Can be declared in server_scripts (auto-synced to all clients!) OR client_scripts,
 * and supports per-frame dynamic client callbacks via dynamicId.
 */
public final class TooltipRuleSpec {
    public record Requirements(
            Boolean shift,
            Boolean ctrl,
            Boolean alt,
            Boolean advanced,
            Boolean creative,
            Map<String, Boolean> stages
    ) {
        public static final Requirements NONE = new Requirements(null, null, null, null, null, Map.of());

        public Requirements {
            stages = stages == null ? Map.of() : Map.copyOf(stages);
        }

        public boolean matches(boolean isShift, boolean isCtrl, boolean isAlt,
                               boolean isAdvanced, boolean isCreative,
                               java.util.function.Predicate<String> hasStage) {
            if (shift != null && shift != isShift) return false;
            if (ctrl != null && ctrl != isCtrl) return false;
            if (alt != null && alt != isAlt) return false;
            if (advanced != null && advanced != isAdvanced) return false;
            if (creative != null && creative != isCreative) return false;
            for (Map.Entry<String, Boolean> entry : stages.entrySet()) {
                if (hasStage.test(entry.getKey()) != entry.getValue()) {
                    return false;
                }
            }
            return true;
        }
    }

    public enum ActionType {
        ADD,
        INSERT,
        REMOVE_LINE,
        REMOVE_CONTAINS,
        REMOVE_EXACT,
        CLEAR,
        DYNAMIC
    }

    public record Action(
            ActionType type,
            int index,
            List<String> lines,
            String matchText,
            String dynamicHandlerId
    ) {}

    public record Rule(
            String filterSpec,
            Requirements requirements,
            List<Action> actions
    ) {
        public Rule {
            requirements = requirements == null ? Requirements.NONE : requirements;
            actions = actions == null ? List.of() : List.copyOf(actions);
        }
    }

    private TooltipRuleSpec() {}
}
