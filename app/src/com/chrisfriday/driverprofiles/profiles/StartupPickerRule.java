package com.chrisfriday.driverprofiles.profiles;

import java.util.function.Consumer;

/**
 * What the car does to the floating picker once it is up. It waits for the driver: leaving Park or entering a mode does not
 * take it away. It steps aside while the car is in Reverse, so it is never over the camera view, and comes back after.
 * Only switching the car off removes it. (The bubble and the check panel have a stricter rule, {@link PickerDismissal}.)
 * Calls come from the car's thread: the Consumers are where the screen moves to its own.
 */
public final class StartupPickerRule implements CarBackend.CarListener {
    private final Consumer<Boolean> stepAside;
    private final Consumer<String> dismiss;

    public StartupPickerRule(Consumer<Boolean> stepAside, Consumer<String> dismiss) {
        this.stepAside = stepAside;
        this.dismiss = dismiss;
    }

    @Override public void onGear(CarState.Gear g, int kph) { stepAside.accept(g == CarState.Gear.R); }
    @Override public void onPower(CarState.Power p) { if (p == CarState.Power.OFF) dismiss.accept("car off"); }
}
