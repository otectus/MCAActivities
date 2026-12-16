package dev.otectus.mcaactivities.core.lifecycle;

public enum WeatherRequirement {
    ANY,
    CLEAR,
    NOT_THUNDERING,
    SHELTERED_OR_CLEAR;

    public boolean matches(boolean raining, boolean thundering, boolean sheltered) {
        return switch (this) {
            case ANY -> true;
            case CLEAR -> !raining && !thundering;
            case NOT_THUNDERING -> !thundering;
            case SHELTERED_OR_CLEAR -> sheltered || (!raining && !thundering);
        };
    }
}
