package airplane;

import airplane.components.Engine;
import airplane.components.FuelSystem;
import airplane.components.LandingGear;
import airplane.components.NavigationSystem;
import airplane.exceptions.FlightException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ComponentsTest {

    @Test
    void newEngineIsOperationalButNotRunning() {
        Engine engine = new Engine();
        assertTrue(engine.isOperational());
        assertFalse(engine.isRunning());
    }

    @Test
    void engineCanStartAndStop() {
        Engine engine = new Engine();
        engine.start();
        assertTrue(engine.isRunning());
        engine.stop();
        assertFalse(engine.isRunning());
    }

    @Test
    void failedEngineStopsRunningAndCannotRestart() {
        Engine engine = new Engine();
        engine.start();
        engine.fail();
        assertFalse(engine.isOperational());
        assertFalse(engine.isRunning());
        assertThrows(IllegalStateException.class, engine::start);
    }

    @Test
    void initiallyBrokenEngineCannotStart() {
        Engine engine = new Engine(false);
        assertThrows(IllegalStateException.class, engine::start);
        assertFalse(engine.isRunning());
    }

    @Test
    void landingGearStartsDeployedAndCanChangeState() {
        LandingGear gear = new LandingGear();
        assertTrue(gear.isDeployed());
        gear.retract();
        assertFalse(gear.isDeployed());
        gear.deploy();
        assertTrue(gear.isDeployed());
    }

    @Test
    void fuelExactlyAtTakeoffMinimumIsSufficient() {
        FuelSystem fuel = new FuelSystem(20.0, 20.0);
        assertTrue(fuel.hasEnoughFuel());
        assertEquals(20.0, fuel.getRemainingFuel(), 1e-9);
    }

    @Test
    void consumingFuelReducesQuantityAndMayMakeTakeoffImpossible() {
        FuelSystem fuel = new FuelSystem(30.0, 20.0);
        fuel.consumeFuel(15.0);
        assertEquals(15.0, fuel.getRemainingFuel(), 1e-9);
        assertFalse(fuel.hasEnoughFuel());
    }

    @Test
    void fuelConstructorRejectsNegativeQuantities() {
        assertThrows(IllegalArgumentException.class, () -> new FuelSystem(-1, 20));
        assertThrows(IllegalArgumentException.class, () -> new FuelSystem(20, -1));
    }

    @Test
    void fuelConsumptionRejectsZeroAndNegativeAmounts() {
        FuelSystem fuel = new FuelSystem(30, 10);
        assertThrows(IllegalArgumentException.class, () -> fuel.consumeFuel(0));
        assertThrows(IllegalArgumentException.class, () -> fuel.consumeFuel(-5));
        assertEquals(30.0, fuel.getRemainingFuel(), 1e-9);
    }

    @Test
    void fuelConsumptionRejectsAmountsLargerThanAvailable() {
        FuelSystem fuel = new FuelSystem(10, 1);
        assertThrows(IllegalStateException.class, () -> fuel.consumeFuel(11));
        assertEquals(10.0, fuel.getRemainingFuel(), 1e-9);
    }

    @Test
    void navigationRouteIsAvailableByDefaultAndCanBeDisabled() {
        NavigationSystem navigation = new NavigationSystem("Tehran");
        assertEquals("Tehran", navigation.getDestination());
        assertTrue(navigation.isRouteAvailable());
        navigation.setRouteAvailable(false);
        assertFalse(navigation.isRouteAvailable());
    }

    @Test
    void navigationRejectsBlankOrNullDestination() {
        assertThrows(IllegalArgumentException.class, () -> new NavigationSystem(null));
        assertThrows(IllegalArgumentException.class, () -> new NavigationSystem("  "));
    }

    @Test
    void flightExceptionPreservesMessageAndOriginalCause() {
        RuntimeException cause = new RuntimeException("hardware fault");
        FlightException exception = new FlightException("takeoff failed", cause);
        assertEquals("takeoff failed", exception.getMessage());
        assertSame(cause, exception.getCause());
    }
}
