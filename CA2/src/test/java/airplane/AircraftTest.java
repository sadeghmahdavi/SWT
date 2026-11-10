package airplane;

import airplane.components.Engine;
import airplane.components.FuelSystem;
import airplane.components.LandingGear;
import airplane.components.NavigationSystem;
import airplane.exceptions.FlightException;
import airplane.models.FlightStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.*;

class AircraftTest {

    private Engine engine;
    private FuelSystem fuelSystem;
    private LandingGear landingGear;
    private NavigationSystem navigationSystem;
    private Aircraft aircraft;

    @BeforeEach
    void setUp() {
        engine = mock(Engine.class);
        fuelSystem = mock(FuelSystem.class);
        landingGear = mock(LandingGear.class);
        navigationSystem = mock(NavigationSystem.class);
        aircraft = new Aircraft(engine, fuelSystem, landingGear, navigationSystem);
    }

    private void stubReadySystems() {
        when(engine.isOperational()).thenReturn(true);
        when(fuelSystem.hasEnoughFuel()).thenReturn(true);
        when(navigationSystem.isRouteAvailable()).thenReturn(true);
    }

    private void moveToFlight() {
        stubReadySystems();
        aircraft.prepareForTakeoff();
        aircraft.takeOff();
        assertEquals(FlightStatus.IN_FLIGHT, aircraft.getStatus());
    }

    @Test
    void newAircraftStartsGrounded() {
        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
        verifyNoInteractions(engine, fuelSystem, landingGear, navigationSystem);
    }

    @Test
    void successfulPreparationChecksAllDependenciesAndBecomesReady() {
        stubReadySystems();
        aircraft.prepareForTakeoff();
        assertEquals(FlightStatus.READY, aircraft.getStatus());
        verify(engine, times(1)).isOperational();
        verify(fuelSystem, times(1)).hasEnoughFuel();
        verify(navigationSystem, times(1)).isRouteAvailable();
        verifyNoInteractions(landingGear);
    }

    @Test
    void brokenEngineBlocksPreparationBeforeCheckingFuelOrRoute() {
        when(engine.isOperational()).thenReturn(false);
        assertThrows(FlightException.class, aircraft::prepareForTakeoff);
        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
        verify(engine, times(1)).isOperational();
        verifyNoInteractions(fuelSystem, navigationSystem, landingGear);
    }

    @Test
    void insufficientFuelBlocksPreparationBeforeCheckingRoute() {
        when(engine.isOperational()).thenReturn(true);
        when(fuelSystem.hasEnoughFuel()).thenReturn(false);
        assertThrows(FlightException.class, aircraft::prepareForTakeoff);
        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
        verify(engine).isOperational();
        verify(fuelSystem).hasEnoughFuel();
        verifyNoInteractions(navigationSystem, landingGear);
    }

    @Test
    void unavailableRouteBlocksPreparation() {
        when(engine.isOperational()).thenReturn(true);
        when(fuelSystem.hasEnoughFuel()).thenReturn(true);
        when(navigationSystem.isRouteAvailable()).thenReturn(false);
        assertThrows(FlightException.class, aircraft::prepareForTakeoff);
        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
        verify(navigationSystem).isRouteAvailable();
    }

    @Test
    void unexpectedNavigationFailureIsPropagatedWithoutChangingStatus() {
        RuntimeException failure = new RuntimeException("Navigation unavailable");
        when(engine.isOperational()).thenReturn(true);
        when(fuelSystem.hasEnoughFuel()).thenReturn(true);
        when(navigationSystem.isRouteAvailable()).thenThrow(failure);
        RuntimeException thrown = assertThrows(RuntimeException.class,
                aircraft::prepareForTakeoff);
        assertSame(failure, thrown);
        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
    }

    @Test
    void preparingTwiceIsRejectedBeforeCheckingDependenciesAgain() {
        stubReadySystems();
        aircraft.prepareForTakeoff();
        assertThrows(FlightException.class, aircraft::prepareForTakeoff);
        assertEquals(FlightStatus.READY, aircraft.getStatus());
        verify(engine, times(1)).isOperational();
        verify(fuelSystem, times(1)).hasEnoughFuel();
        verify(navigationSystem, times(1)).isRouteAvailable();
    }

    @Test
    void takeOffBeforePreparationIsRejectedWithoutComponentInteractions() {
        assertThrows(FlightException.class, aircraft::takeOff);
        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
        verifyNoInteractions(engine, fuelSystem, landingGear, navigationSystem);
    }

    @Test
    void takeOffStartsEngineBeforeRetractingLandingGear() {
        stubReadySystems();
        aircraft.prepareForTakeoff();
        doNothing().when(engine).start();
        doNothing().when(landingGear).retract();
        aircraft.takeOff();
        assertEquals(FlightStatus.IN_FLIGHT, aircraft.getStatus());
        InOrder order = inOrder(engine, landingGear);
        order.verify(engine, times(1)).start();
        order.verify(landingGear, times(1)).retract();
    }

    @Test
    void engineStartFailureAbortsTakeoffWithoutRetractingGear() {
        stubReadySystems();
        aircraft.prepareForTakeoff();
        IllegalStateException failure = new IllegalStateException("Engine cannot start");
        doThrow(failure).when(engine).start();
        FlightException thrown = assertThrows(FlightException.class, aircraft::takeOff);
        assertSame(failure, thrown.getCause());
        assertEquals(FlightStatus.ABORTED, aircraft.getStatus());
        verify(engine).start();
        verify(landingGear, never()).retract();
    }

    @Test
    void landingGearRetractionFailureAbortsTakeoffAndPreservesCause() {
        stubReadySystems();
        aircraft.prepareForTakeoff();
        IllegalStateException failure = new IllegalStateException("Gear stuck");
        doThrow(failure).when(landingGear).retract();
        FlightException thrown = assertThrows(FlightException.class, aircraft::takeOff);
        assertSame(failure, thrown.getCause());
        assertEquals(FlightStatus.ABORTED, aircraft.getStatus());
        verify(engine).start();
        verify(landingGear).retract();
    }

    @Test
    void abortedTakeoffCannotBeRetriedWithoutAnAllowedStateTransition() {
        stubReadySystems();
        aircraft.prepareForTakeoff();
        doThrow(new IllegalStateException("Failure")).when(engine).start();
        assertThrows(FlightException.class, aircraft::takeOff);
        assertThrows(FlightException.class, aircraft::takeOff);
        assertEquals(FlightStatus.ABORTED, aircraft.getStatus());
        verify(engine, times(1)).start();
    }

    @Test
    void cruiseConsumesExactAmountAndRemainsInFlight() {
        moveToFlight();
        doNothing().when(fuelSystem).consumeFuel(anyDouble());
        aircraft.cruise(150.5);
        assertEquals(FlightStatus.IN_FLIGHT, aircraft.getStatus());
        verify(fuelSystem, times(1)).consumeFuel(150.5);
        // any(Double.class) is safe with a primitive-double parameter;
        // plain any() would return null and fail when Java unboxes it.
        verify(fuelSystem, times(1)).consumeFuel(any(Double.class));
    }

    @Test
    void cruiseCanConsumeFuelMoreThanOnce() {
        moveToFlight();
        aircraft.cruise(10.0);
        aircraft.cruise(20.0);
        verify(fuelSystem, times(2)).consumeFuel(anyDouble());
        assertEquals(FlightStatus.IN_FLIGHT, aircraft.getStatus());
    }

    @Test
    void cruiseWhenGroundedIsRejectedBeforeCheckingEngine() {
        assertThrows(FlightException.class, () -> aircraft.cruise(10.0));
        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
        verifyNoInteractions(engine, fuelSystem, landingGear, navigationSystem);
    }

    @Test
    void cruiseRejectsZeroAndNegativeFuelWithoutConsumingFuel() {
        moveToFlight();
        assertThrows(IllegalArgumentException.class, () -> aircraft.cruise(0.0));
        assertThrows(IllegalArgumentException.class, () -> aircraft.cruise(-1.0));
        assertEquals(FlightStatus.IN_FLIGHT, aircraft.getStatus());
        verify(fuelSystem, never()).consumeFuel(anyDouble());
        verify(engine, times(1)).isOperational();
    }

    @Test
    void engineFailureDuringCruiseTriggersEmergencyLandingWithoutFuelConsumption() {
        moveToFlight();
        when(engine.isOperational()).thenReturn(false);
        aircraft.cruise(10.0);
        assertEquals(FlightStatus.LANDED, aircraft.getStatus());
        verify(fuelSystem, never()).consumeFuel(anyDouble());
        verify(landingGear, times(1)).deploy();
        verify(engine, times(1)).stop();
    }

    @Test
    void fuelConsumptionFailureTriggersLandingAndWrapsOriginalException() {
        moveToFlight();
        IllegalStateException failure = new IllegalStateException("Fuel unavailable");
        doThrow(failure).when(fuelSystem).consumeFuel(10.0);
        FlightException thrown = assertThrows(FlightException.class,
                () -> aircraft.cruise(10.0));
        assertSame(failure, thrown.getCause());
        assertEquals(FlightStatus.LANDED, aircraft.getStatus());
        verify(landingGear, times(1)).deploy();
        verify(engine, times(1)).stop();
    }

    @Test
    void normalLandingDeploysGearBeforeStoppingEngine() {
        moveToFlight();
        aircraft.land();
        assertEquals(FlightStatus.LANDED, aircraft.getStatus());
        InOrder order = inOrder(landingGear, engine);
        order.verify(landingGear).deploy();
        order.verify(engine).stop();
    }

    @Test
    void emergencyLandingDeploysGearBeforeStoppingEngine() {
        moveToFlight();
        aircraft.emergencyLand();
        assertEquals(FlightStatus.LANDED, aircraft.getStatus());
        InOrder order = inOrder(landingGear, engine);
        order.verify(landingGear).deploy();
        order.verify(engine).stop();
    }

    @Test
    void landingWhileGroundedIsRejected() {
        assertThrows(FlightException.class, aircraft::land);
        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
        verifyNoInteractions(landingGear, engine);
    }

    @Test
    void emergencyLandingWhileGroundedIsRejected() {
        assertThrows(FlightException.class, aircraft::emergencyLand);
        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
        verifyNoInteractions(landingGear, engine);
    }

    @Test
    void secondLandingIsRejectedWithoutRepeatingComponentCalls() {
        moveToFlight();
        aircraft.land();
        assertThrows(FlightException.class, aircraft::land);
        assertEquals(FlightStatus.LANDED, aircraft.getStatus());
        verify(landingGear, times(1)).deploy();
        verify(engine, times(1)).stop();
    }

    @Test
    void aircraftCanPrepareAgainAfterLanding() {
        moveToFlight();
        aircraft.land();
        aircraft.prepareForTakeoff();
        assertEquals(FlightStatus.READY, aircraft.getStatus());
        verify(engine, times(2)).isOperational();
        verify(navigationSystem, times(2)).isRouteAvailable();
    }

    @Test
    void resetErasesMockHistoryAndStubbingButDoesNotChangeAircraftStatus() {
        moveToFlight();
        reset(engine, landingGear);
        assertEquals(FlightStatus.IN_FLIGHT, aircraft.getStatus());
        aircraft.land();
        assertEquals(FlightStatus.LANDED, aircraft.getStatus());
        verify(landingGear, times(1)).deploy();
        verify(engine, times(1)).stop();
        verify(engine, never()).start();
        verify(landingGear, never()).retract();
    }

    @Test
    void nullDependenciesAreRejectedAtConstruction() {
        assertThrows(NullPointerException.class,
                () -> new Aircraft(null, fuelSystem, landingGear, navigationSystem));
        assertThrows(NullPointerException.class,
                () -> new Aircraft(engine, null, landingGear, navigationSystem));
        assertThrows(NullPointerException.class,
                () -> new Aircraft(engine, fuelSystem, null, navigationSystem));
        assertThrows(NullPointerException.class,
                () -> new Aircraft(engine, fuelSystem, landingGear, null));
    }
}
