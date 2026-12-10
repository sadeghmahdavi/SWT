package edu.university.enrollment.blackbox;

import edu.university.enrollment.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;
import static edu.university.enrollment.CourseEnrollment.*;
import static org.junit.jupiter.api.Assertions.*;

class InputDomainTest {
    private CourseEnrollment course() { return new CourseEnrollment(3, 1000, false); }
    private Participant regular(String id, int age, int history, boolean blocked, boolean passed) {
        return new Participant(id, age, history, blocked, passed);
    }
    private void reject(CourseEnrollment c, Participant p, String reason) {
        assertEquals(RegistrationResult.REJECTED, c.register(p, 0));
        assertEquals(Status.REJECTED, c.getStatus(p.getId()));
        assertEquals(0L, c.getPayableAmount(p.getId()));
        assertEquals(List.of("REJECTED:" + p.getId() + ":" + reason), c.getAuditLog());
        assertTrue(c.getWaitlistSnapshot().isEmpty());
    }
    private void accept(CourseEnrollment c, Participant p) {
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(p, 0));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus(p.getId()));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void capacityBounds(int capacity) {
        if (capacity == 0) assertThrows(IllegalArgumentException.class, () -> new CourseEnrollment(capacity, 1000, false));
        else assertEquals(capacity, new CourseEnrollment(capacity, 1000, false).getCapacity());
    }

    @ParameterizedTest
    @ValueSource(longs = {-1, 0, 1})
    void basePriceBounds(long price) {
        if (price == -1) assertThrows(IllegalArgumentException.class, () -> new CourseEnrollment(1, price, false));
        else assertEquals(price, new CourseEnrollment(1, price, false).calculatePayableAmount(regular("p",25,0,false,false)));
    }

    @Test
    void nullInputs() {
        CourseEnrollment c = course();
        assertThrows(NullPointerException.class, () -> new Participant(null,25,0,false,false));
        assertThrows(NullPointerException.class, () -> new ScholarshipParticipant(null,25,0,false,false,20,false));
        assertThrows(NullPointerException.class, () -> c.register(null,0));
        assertThrows(NullPointerException.class, () -> c.calculatePayableAmount(null));
        assertTrue(c.getAuditLog().isEmpty());
        assertTrue(c.getWaitlistSnapshot().isEmpty());
        accept(c,regular("p",25,0,false,false));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\u2003", "p", " p "})
    void idPartitions(String id) {
        CourseEnrollment c = course();
        Participant p = regular(id,25,0,false,false);
        if (id.isBlank()) reject(c,p,"EMPTY_ID");
        else {
            assertEquals("p",p.getId());
            accept(c,p);
        }
        List<String> before = List.copyOf(c.getAuditLog());
        Status status = c.getStatus(p.getId());
        assertEquals(RegistrationResult.ALREADY_PROCESSED,c.register(p,1));
        assertEquals(status,c.getStatus(p.getId()));
        assertEquals(before,c.getAuditLog());
    }

    @ParameterizedTest
    @CsvSource({"15,false", "16,true", "17,true", "99,true", "100,true", "101,false"})
    void ageBounds(int age, boolean valid) {
        CourseEnrollment c = course();
        Participant p = regular("p",age,0,false,false);
        if (valid) accept(c,p); else reject(c,p,"AGE_OUT_OF_RANGE");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true,false})
    void blacklistCases(boolean blocked) {
        CourseEnrollment c = course();
        Participant p = regular("p",25,0,blocked,false);
        if (blocked) reject(c,p,"BLACKLISTED"); else accept(c,p);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1,0,1,2})
    void historyBounds(int history) {
        CourseEnrollment c = course();
        Participant p = regular("p",25,history,false,false);
        if (history == -1) reject(c,p,"INVALID_HISTORY");
        else { accept(c,p); assertEquals(history == 0 ? 950L : 850L,c.getPayableAmount("p")); }
    }

    @ParameterizedTest
    @ValueSource(ints = {-1,0,1,99,100,101})
    void scholarshipBounds(int percent) {
        CourseEnrollment c = course();
        Participant p = new ScholarshipParticipant("p",25,0,false,false,percent,false);
        if (percent == -1 || percent == 101) reject(c,p,"INVALID_SCHOLARSHIP"); else accept(c,p);
    }

    @ParameterizedTest
    @CsvSource({"false,false,false,false,true", "false,false,true,false,true", "true,false,false,false,false", "true,false,true,false,true",
        "false,true,false,false,true", "false,true,false,true,true", "false,true,true,false,true", "false,true,true,true,true",
        "true,true,false,false,false", "true,true,false,true,true", "true,true,true,false,true", "true,true,true,true,true"})
    void prerequisiteCases(boolean advanced, boolean scholarship, boolean passed, boolean waiver, boolean valid) {
        CourseEnrollment c = new CourseEnrollment(1,1000,advanced);
        Participant p = scholarship ? new ScholarshipParticipant("p",25,0,false,passed,20,waiver) : regular("p",25,0,false,passed);
        assertEquals(valid,p.satisfiesCoursePrerequisite(advanced));
        if (valid) accept(c,p); else reject(c,p,"PREREQUISITE");
    }

    @ParameterizedTest
    @CsvSource({"true,15,false,0,true,20,EMPTY_ID", "false,15,true,0,true,20,AGE_OUT_OF_RANGE",
        "false,25,true,-1,true,20,BLACKLISTED", "false,25,false,-1,false,20,INVALID_HISTORY",
        "false,25,false,0,false,101,PREREQUISITE"})
    void validationOrder(boolean blank, int age, boolean blocked, int history, boolean passed, int percent, String reason) {
        CourseEnrollment c = new CourseEnrollment(1,1000,true);
        reject(c,new ScholarshipParticipant(blank ? "" : "p",age,history,blocked,passed,percent,false),reason);
    }

    @ParameterizedTest
    @CsvSource({"-1,950", "0,950", "1,850", "2,850"})
    void regularDiscount(int history,long amount) {
        Participant p = regular("p",25,history,false,false);
        assertEquals(amount,course().calculatePayableAmount(p));
    }

    @ParameterizedTest
    @CsvSource({"false,29,1,true,false,750", "false,30,1,true,false,750", "false,31,1,true,false,850",
        "false,25,0,false,false,950", "false,25,0,true,false,950", "false,25,1,false,false,850", "false,25,-1,true,false,950",
        "true,29,1,true,false,500", "true,30,1,true,false,500", "true,31,1,true,false,500", "true,40,1,true,false,500",
        "true,25,0,false,false,600", "true,25,0,true,false,600", "true,25,-1,true,false,600", "true,25,1,false,false,600", "true,25,1,false,true,600"})
    void loyaltyCases(boolean scholarship,int age,int history,boolean passed,boolean waiver,long amount) {
        Participant p = scholarship ? new ScholarshipParticipant("p",age,history,false,passed,40,waiver) : regular("p",age,history,false,passed);
        assertEquals(amount,course().calculatePayableAmount(p));
    }

    @ParameterizedTest
    @CsvSource({"0,-1,950", "0,4,950", "0,5,950", "0,6,940", "0,99,10", "0,100,0", "0,101,0",
        "1,14,850", "1,15,850", "1,16,840", "1,99,10", "1,100,0", "1,101,0"})
    void scholarshipPricing(int history,int percent,long amount) {
        assertEquals(amount,course().calculatePayableAmount(new ScholarshipParticipant("p",25,history,false,false,percent,false)));
    }

    @ParameterizedTest
    @CsvSource({"89,10", "90,0", "91,0"})
    void loyaltyCap(int percent,long amount) {
        assertEquals(amount,course().calculatePayableAmount(new ScholarshipParticipant("p",31,1,false,true,percent,false)));
    }

    @ParameterizedTest
    @CsvSource({"19,19", "20,19", "21,20"})
    void integerRounding(long price,long amount) {
        assertEquals(amount,new CourseEnrollment(1,price,false).calculatePayableAmount(regular("p",25,0,false,false)));
    }

    @Test
    void pricingInvalidInputs() {
        CourseEnrollment c = course();
        for (Participant p : List.of(regular("p",15,0,false,false), regular("",25,0,false,false), regular("p",25,0,true,false), regular("p",25,-1,false,false), new ScholarshipParticipant("p",25,0,false,false,-1,false)))
            assertEquals(950L,c.calculatePayableAmount(p));
        assertEquals(0L,c.calculatePayableAmount(new ScholarshipParticipant("p",25,0,false,false,101,false)));
        assertTrue(c.getAuditLog().isEmpty());
        assertNull(c.getStatus("p"));
    }

    // Characterization of Java long overflow, not a desired business rule.
    @ParameterizedTest
    @ValueSource(ints = {-1,0,1})
    void numericExtremes(int offset) {
        long price = Long.MAX_VALUE / 5 + offset;
        java.math.BigInteger product = java.math.BigInteger.valueOf(price).multiply(java.math.BigInteger.valueOf(5));
        long expected = price - product.longValue() / 100;
        assertEquals(expected,new CourseEnrollment(1,price,false).calculatePayableAmount(regular("p",25,0,false,false)));
        CourseEnrollment c = course();
        accept(c,regular("p",25,0,false,false));
        assertEquals(PaymentResult.FAILED,c.pay("p",false,0));
        assertEquals(PaymentResult.FAILED,c.pay("p",false,1));
        long t = Long.MAX_VALUE - 15 + offset;
        assertEquals(PaymentResult.LOCKED,c.pay("p",false,t));
        assertEquals(offset == 1 ? Long.MIN_VALUE : Long.MAX_VALUE + offset,c.getLockedUntil("p"));
    }
}
