package dev.otectus.mcaactivities.core.lifecycle;

public record RelationshipRequirement(
        int minHearts,
        boolean requiresFamily,
        boolean requiresRomanticOrSpouse,
        boolean requiresNonHostile
) {
    public static final RelationshipRequirement CASUAL = new RelationshipRequirement(0, false, false, true);
    public static final RelationshipRequirement FRIENDLY = new RelationshipRequirement(20, false, false, true);
    public static final RelationshipRequirement FAMILY_ONLY = new RelationshipRequirement(10, true, false, true);
    public static final RelationshipRequirement ROMANTIC = new RelationshipRequirement(60, false, true, true);

    public boolean satisfies(int hearts, boolean isFamily, boolean isRomanticOrSpouse) {
        if (requiresNonHostile && hearts < -20) {
            return false;
        }
        if (hearts < minHearts) {
            return false;
        }
        if (requiresFamily && !isFamily) {
            return false;
        }
        return !requiresRomanticOrSpouse || isRomanticOrSpouse;
    }
}
