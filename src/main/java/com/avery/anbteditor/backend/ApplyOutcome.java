package com.avery.anbteditor.backend;

/**
 * 後端寫回操作的結果。
 */
public record ApplyOutcome(boolean success, String message) {
    public static ApplyOutcome ok(String message) {
        return new ApplyOutcome(true, message);
    }

    public static ApplyOutcome fail(String message) {
        return new ApplyOutcome(false, message);
    }
}
