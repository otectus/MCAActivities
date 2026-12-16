package dev.otectus.mcaactivities.ai;

/**
 * Decides when a villager taking part in an activity has been given something else to do by a player.
 *
 * <p>An activity steers and seats its villagers every tick, so it has to notice MCA's own orders and let go:
 * otherwise Follow, Stay, Go Home and chores are accepted and then silently overridden until it ends.
 */
final class PlayerOrderWatch {
    /** MCA ends the interaction in the same tick it sends a villager home, so attention is remembered briefly. */
    static final int ATTENTION_TICKS = 20;

    private boolean first = true;
    private boolean ordered;
    private boolean walkingHome;
    private int sinceAttended = Integer.MAX_VALUE;

    /**
     * @param hasOrder   the villager has a chore, follows or stays
     * @param attended   a player is talking to or has the menu of this villager open
     * @param headedHome the villager is walking to its own home
     * @return whether a player gave a new order since the last call; an order older than the activity does not count
     */
    boolean orderGiven(boolean hasOrder, boolean attended, boolean headedHome) {
        boolean given = hasOrder && !ordered && !first;
        boolean startedHome = !first && !walkingHome && headedHome;
        walkingHome = headedHome;
        first = false;
        ordered = hasOrder;
        if (attended) {
            sinceAttended = 0;
        } else if (sinceAttended < Integer.MAX_VALUE) {
            sinceAttended++;
        }
        return given || startedHome && !attended && sinceAttended <= ATTENTION_TICKS;
    }
}
