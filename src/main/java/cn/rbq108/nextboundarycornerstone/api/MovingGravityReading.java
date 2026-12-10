package cn.rbq108.nextboundarycornerstone.api;

/** Acceleration at a fixed point in a moving frame, expressed in Minecraft player gravity. */
public record MovingGravityReading(double gravityG, double loadG, Status status) {
    public enum Status { NO_SUPPORT, STABLE, NEAR_LIMIT, OVERLOAD }
}
