
package airplane;

import airplane.components.Engine;
import airplane.components.FuelSystem;
import airplane.components.LandingGear;
import airplane.components.NavigationSystem;
import airplane.exceptions.FlightException;
import airplane.models.FlightStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

public class AircraftTest {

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

        aircraft = new Aircraft(
                engine, fuelSystem, landingGear, navigationSystem
        );
    }

    private void prepareReadyComponents() {
        when(engine.isOperational()).thenReturn(true);
        when(fuelSystem.hasEnoughFuel()).thenReturn(true);
        when(navigationSystem.isRouteAvailable()).thenReturn(true);
    }

    private void moveToFlight() {
        prepareReadyComponents();
        aircraft.prepareForTakeoff();
        aircraft.takeOff();
    }

    @Test
    void prepareForTakeoffSucceedsWhenAllComponentsAreReady() {
        prepareReadyComponents();

        aircraft.prepareForTakeoff();

        assertEquals(FlightStatus.READY, aircraft.getStatus());
        verify(engine, times(1)).isOperational();
        verify(fuelSystem, times(1)).hasEnoughFuel();
        verify(navigationSystem, times(1)).isRouteAvailable();
    }

    @Test
    void brokenEnginePreventsPreparation() {
        when(engine.isOperational()).thenReturn(false);

        assertThrows(
                FlightException.class,
                aircraft::prepareForTakeoff
        );

        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
        verify(engine, times(1)).isOperational();
        verify(fuelSystem, times(0)).hasEnoughFuel();
    }

    @Test
    void insufficientFuelPreventsPreparation() {
        when(engine.isOperational()).thenReturn(true);
        when(fuelSystem.hasEnoughFuel()).thenReturn(false);

        assertThrows(
                FlightException.class,
                aircraft::prepareForTakeoff
        );

        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
        verify(fuelSystem, times(1)).hasEnoughFuel();
        verify(navigationSystem, times(0)).isRouteAvailable();
    }

    @Test
    void unavailableRoutePreventsPreparation() {
        when(engine.isOperational()).thenReturn(true);
        when(fuelSystem.hasEnoughFuel()).thenReturn(true);
        when(navigationSystem.isRouteAvailable()).thenReturn(false);

        assertThrows(
                FlightException.class,
                aircraft::prepareForTakeoff
        );

        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
        verify(navigationSystem, times(1)).isRouteAvailable();
    }

    @Test
    void navigationExceptionIsPropagated() {
        when(engine.isOperational()).thenReturn(true);
        when(fuelSystem.hasEnoughFuel()).thenReturn(true);
        when(navigationSystem.isRouteAvailable())
                .thenThrow(new IllegalStateException("Navigation error"));

        assertThrows(
                IllegalStateException.class,
                aircraft::prepareForTakeoff
        );

        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
    }

    @Test
    void takeOffStartsEngineAndRetractsLandingGear() {
        prepareReadyComponents();
        aircraft.prepareForTakeoff();

        doNothing().when(engine).start();
        doNothing().when(landingGear).retract();

        aircraft.takeOff();

        assertEquals(FlightStatus.IN_FLIGHT, aircraft.getStatus());
        verify(engine, times(1)).start();
        verify(landingGear, times(1)).retract();
    }

    @Test
    void takeOffBeforePreparationIsRejected() {
        assertThrows(
                FlightException.class,
                aircraft::takeOff
        );

        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
        verify(engine, times(0)).start();
        verify(landingGear, times(0)).retract();
    }

    @Test
    void cruiseConsumesFuelAndKeepsAircraftInFlight() {
        moveToFlight();

        doNothing().when(fuelSystem)
                .consumeFuel(any(Double.class));

        aircraft.cruise(12.5);

        assertEquals(FlightStatus.IN_FLIGHT, aircraft.getStatus());
        verify(fuelSystem, times(1)).consumeFuel(12.5);
    }

    @Test
    void engineFailureDuringCruiseTriggersEmergencyLanding() {
        moveToFlight();

        when(engine.isOperational()).thenReturn(false);

        aircraft.cruise(10.0);

        assertEquals(FlightStatus.LANDED, aircraft.getStatus());
        verify(landingGear, times(1)).deploy();
        verify(engine, times(1)).stop();
        verify(fuelSystem, times(0))
                .consumeFuel(any(Double.class));
    }

    @Test
    void normalLandingStopsEngineAndDeploysLandingGear() {
        moveToFlight();

        reset(engine, landingGear);

        aircraft.land();

        assertEquals(FlightStatus.LANDED, aircraft.getStatus());
        verify(landingGear, times(1)).deploy();
        verify(engine, times(1)).stop();
        verify(engine, times(0)).start();
    }

    @Test
    void emergencyLandingStopsEngineAndDeploysLandingGear() {
        moveToFlight();

        aircraft.emergencyLand();

        assertEquals(FlightStatus.LANDED, aircraft.getStatus());
        verify(landingGear, times(1)).deploy();
        verify(engine, times(1)).stop();
    }

    @Test
    void cruiseRejectsNonPositiveFuelAmounts() {
        moveToFlight();

        assertThrows(
                IllegalArgumentException.class,
                () -> aircraft.cruise(0.0)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> aircraft.cruise(-2.0)
        );

        assertEquals(FlightStatus.IN_FLIGHT, aircraft.getStatus());
        verify(fuelSystem, times(0))
                .consumeFuel(any(Double.class));
    }
}
