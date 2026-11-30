package pt.ua.tqs.omnicampus.simulator;

/**
 * Rates of the simulation, in simulated time. Probabilities are rates of a Poisson process: with
 * {@code faultsPerHour = 0.02}, each bike has a fault about once every 50 hours.
 *
 * @param chargePctPerMinute battery gained per minute while docked at a terminal with a working charger
 * @param drainPctPerMinute  battery lost per minute while riding
 * @param speedKmh           riding speed between terminals
 * @param minBatteryToDepart a docked bike below this battery is not taken (the platform's threshold, BR-04)
 * @param departuresPerHour  how often each docked bike with enough battery leaves for another terminal
 * @param faultsPerHour      how often each bike reports a fault
 */
public record SimulationSettings(double chargePctPerMinute, double drainPctPerMinute, double speedKmh,
                                 double minBatteryToDepart, double departuresPerHour, double faultsPerHour) {

    public SimulationSettings {
        requireNonNegative("chargePctPerMinute", chargePctPerMinute);
        requireNonNegative("drainPctPerMinute", drainPctPerMinute);
        requireNonNegative("speedKmh", speedKmh);
        requireNonNegative("minBatteryToDepart", minBatteryToDepart);
        requireNonNegative("departuresPerHour", departuresPerHour);
        requireNonNegative("faultsPerHour", faultsPerHour);
    }

    public static SimulationSettings defaults() {
        return new SimulationSettings(0.5, 0.5, 15.0, 20.0, 1.0, 0.02);
    }

    public SimulationSettings withDeparturesPerHour(double rate) {
        return new SimulationSettings(chargePctPerMinute, drainPctPerMinute, speedKmh, minBatteryToDepart, rate, faultsPerHour);
    }

    public SimulationSettings withFaultsPerHour(double rate) {
        return new SimulationSettings(chargePctPerMinute, drainPctPerMinute, speedKmh, minBatteryToDepart, departuresPerHour, rate);
    }

    private static void requireNonNegative(String name, double value) {
        if (!(value >= 0) || Double.isInfinite(value)) {
            throw new IllegalArgumentException(name + " must be a non-negative number");
        }
    }
}
