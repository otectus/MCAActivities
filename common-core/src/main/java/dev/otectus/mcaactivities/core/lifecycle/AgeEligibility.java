package dev.otectus.mcaactivities.core.lifecycle;

public enum AgeEligibility {
    ANY,
    ADULTS_AND_TEENS,
    ADULTS_ONLY,
    FAMILY_ALL_AGES;

    public boolean isEligible(String mcaAgeGroup) {
        if (mcaAgeGroup == null || mcaAgeGroup.isBlank()) {
            return this == ANY || this == FAMILY_ALL_AGES;
        }
        String norm = mcaAgeGroup.trim().toLowerCase();
        boolean isAdult = norm.equals("adult");
        boolean isTeen = norm.equals("teen");
        boolean isChild = norm.equals("child") || norm.equals("toddler");
        boolean isBaby = norm.equals("baby");
        if (isBaby) {
            return false;
        }
        return switch (this) {
            case ANY -> isAdult || isTeen || isChild;
            case ADULTS_AND_TEENS -> isAdult || isTeen;
            case ADULTS_ONLY -> isAdult;
            case FAMILY_ALL_AGES -> isAdult || isTeen || isChild;
        };
    }
}
