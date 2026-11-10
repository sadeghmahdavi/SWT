package airplane;

import airplane.components.Engine;
import airplane.components.FuelSystem;
import airplane.components.LandingGear;
import airplane.components.NavigationSystem;
import airplane.exceptions.FlightException;
import airplane.models.FlightStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.*;

public class AircraftTest {

    private Engine engine;
    private FuelSystem fuelSystem;
    private LandingGear landingGear;
    private NavigationSystem navigationSystem;
    private Aircraft aircraft;

    @BeforeEach
    void setUp() {
        // 1. استفاده از mock() برای ساخت بدل‌های آزمایشی (Test Doubles)
        engine = mock(Engine.class);
        fuelSystem = mock(FuelSystem.class);
        landingGear = mock(LandingGear.class);
        navigationSystem = mock(NavigationSystem.class);

        aircraft = new Aircraft(engine, fuelSystem, landingGear, navigationSystem);
    }

    /**
     * هلپر متد برای رساندن هواپیما به وضعیت IN_FLIGHT جهت جلوگیری از تکرار کد در تست‌ها
     */
    private void moveAircraftToInFlightStatus() {
        when(engine.isOperational()).thenReturn(true);
        when(fuelSystem.hasEnoughFuel()).thenReturn(true);
        when(navigationSystem.isRouteAvailable()).thenReturn(true);
        aircraft.prepareForTakeoff();
        aircraft.takeOff();
    }

    // =========================================================================
    // تست ۱: بررسی آماده‌سازی موفق پرواز (استفاده از when و thenReturn - نقش Stub)
    // =========================================================================
    @Test
    void testPrepareForTakeoff_WhenAllComponentsReady_ChangesStatusToReady() {
        // تنظیم رفتار بدل‌ها (Stubbing) با استفاده از when() و thenReturn()
        when(engine.isOperational()).thenReturn(true);
        when(fuelSystem.hasEnoughFuel()).thenReturn(true);
        when(navigationSystem.isRouteAvailable()).thenReturn(true);

        // اجرای متد مورد آزمایش
        aircraft.prepareForTakeoff();

        // بررسی تغییر وضعیت هواپیما به READY
        assertEquals(FlightStatus.READY, aircraft.getStatus());
    }

    // =========================================================================
    // تست ۲: بررسی خرابی موتور پیش از پرواز (استفاده از verify و times - نقش Mock)
    // =========================================================================
    @Test
    void testPrepareForTakeoff_WhenEngineNotOperational_ThrowsFlightException() {
        // موتور اعلام می‌کند که خراب است (Stub)
        when(engine.isOperational()).thenReturn(false);

        // بررسی پرتاب شدن FlightException
        assertThrows(FlightException.class, () -> aircraft.prepareForTakeoff());
        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());

        // استفاده از verify() و times() برای اطمینان از اینکه وضعیت موتور دقیقا ۱ بار پرسیده شده
        // و به دلیل اتصال کوتاه (Short-circuit)، سراغ بررسی سوخت نرفته است (۰ بار)
        verify(engine, times(1)).isOperational();
        verify(fuelSystem, times(0)).hasEnoughFuel();
    }

    // =========================================================================
    // تست ۳: بررسی برخاستن موفق هواپیما (استفاده از doNothing، verify و times)
    // =========================================================================
    @Test
    void testTakeOff_Success_StartsEngineAndRetractsLandingGear() {
        // رساندن هواپیما به وضعیت READY
        when(engine.isOperational()).thenReturn(true);
        when(fuelSystem.hasEnoughFuel()).thenReturn(true);
        when(navigationSystem.isRouteAvailable()).thenReturn(true);
        aircraft.prepareForTakeoff();

        // استفاده از doNothing() برای متدهای void (تضمین اجرای بدون خطای روشن شدن موتور و جمع شدن چرخ‌ها)
        doNothing().when(engine).start();
        doNothing().when(landingGear).retract();

        // اجرای عملیات برخاستن
        aircraft.takeOff();

        // صحت‌سنجی وضعیت و بررسی اینکه آیا واقعا موتور روشن شده و چرخ‌ها جمع شده‌اند؟ (Mock)
        assertEquals(FlightStatus.IN_FLIGHT, aircraft.getStatus());
        verify(engine, times(1)).start();
        verify(landingGear, times(1)).retract();
    }

    // =========================================================================
    // تست ۴: بررسی پرواز عادی و مصرف سوخت (استفاده از any / anyDouble و doNothing)
    // =========================================================================
    @Test
    void testCruise_NormalOperation_ConsumesFuelWithAnyValidAmount() {
        moveAircraftToInFlightStatus();

        // موتور در حین پرواز سالم است و مصرف هر مقدار سوختی (anyDouble) بدون خطا انجام می‌شود
        when(engine.isOperational()).thenReturn(true);
        doNothing().when(fuelSystem).consumeFuel(anyDouble());

        // اجرای کروز با مقدار سوخت 150.5
        aircraft.cruise(150.5);

        // بررسی اینکه متد consumeFuel با یک آرگومان از جنس double دقیقا ۱ بار صدا زده شده است
        verify(fuelSystem, times(1)).consumeFuel(anyDouble());
        assertEquals(FlightStatus.IN_FLIGHT, aircraft.getStatus());
    }

    // =========================================================================
    // تست ۵: بررسی پرتاب استثنا از سمت قطعات و مدیریت خطا (استفاده از thenThrow)
    // =========================================================================
    @Test
    void testPrepareForTakeoff_WhenNavigationSystemThrowsException_PropagatesException() {
        // موتور و سوخت سالم هستند
        when(engine.isOperational()).thenReturn(true);
        when(fuelSystem.hasEnoughFuel()).thenReturn(true);

        // استفاده از thenThrow: فرض می‌کنیم سیستم ناوبری هنگام بررسی مسیر دچار خطای سیستمی می‌شود
        when(navigationSystem.isRouteAvailable())
                .thenThrow(new RuntimeException("Navigation radar connection lost!"));

        // وقتی prepareForTakeoff اجرا می‌شود، با رسیدن به بررسی سیستم ناوبری باید همین استثنا پرتاب شود
        // و وضعیت هواپیما همچنان GROUNDED باقی بماند (به READY تغییر نکند)
        RuntimeException exception = assertThrows(
                RuntimeException.class,
                () -> aircraft.prepareForTakeoff()
        );

        assertEquals("Navigation radar connection lost!", exception.getMessage());
        assertEquals(FlightStatus.GROUNDED, aircraft.getStatus());
    }

    // =========================================================================
    // تست ۶: بررسی فرود عادی و بازنشانی بدل‌ها (استفاده از reset)
    // =========================================================================
    @Test
    void testLand_DeploysGearStopsEngineAndResetsMocks() {
        moveAircraftToInFlightStatus();

        // تا این لحظه متدهای engine و landingGear در مرحله برخاستن صدا زده شده‌اند.
        // با استفاده از reset() تمام تاریخچه تعاملات و Stubهای قبلی را پاک می‌کنیم:
        reset(engine, landingGear);

        // اجرای عملیات فرود
        aircraft.land();

        // بررسی اینکه پس از reset، فقط تعاملات مربوط به فرود ثبت شده‌اند
        assertEquals(FlightStatus.LANDED, aircraft.getStatus());
        verify(landingGear, times(1)).deploy();
        verify(engine, times(1)).stop();
        verify(engine, times(0)).start(); // چون reset شده، سابقه start قبلی پاک شده است
    }
}