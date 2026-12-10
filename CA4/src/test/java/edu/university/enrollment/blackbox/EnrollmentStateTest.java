package edu.university.enrollment.blackbox;

import edu.university.enrollment.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.List;
import static edu.university.enrollment.CourseEnrollment.*;
import static org.junit.jupiter.api.Assertions.*;

class EnrollmentStateTest {
    private CourseEnrollment course(int capacity) { return new CourseEnrollment(capacity,1000,false); }
    private Participant p(String id) { return new Participant(id,25,0,false,false); }
    private void pending(CourseEnrollment c,String id) {
        assertEquals(RegistrationResult.PAYMENT_REQUIRED,c.register(p(id),0));
        assertEquals(Status.PENDING_PAYMENT,c.getStatus(id));
        assertEquals(950L,c.getPayableAmount(id));
        assertEquals(0,c.getFailedAttempts(id));
        assertEquals(0L,c.getLockedUntil(id));
    }
    private void waiting(CourseEnrollment c,String id) {
        assertEquals(RegistrationResult.WAITLISTED,c.register(p(id),0));
        assertEquals(Status.WAITLISTED,c.getStatus(id));
        assertEquals(950L,c.getPayableAmount(id));
    }
    private void lock(CourseEnrollment c,String id) {
        pending(c,id);
        assertEquals(PaymentResult.FAILED,c.pay(id,false,1));
        assertEquals(Status.PENDING_PAYMENT,c.getStatus(id));
        assertEquals(1,c.getFailedAttempts(id));
        assertEquals(PaymentResult.FAILED,c.pay(id,false,2));
        assertEquals(Status.PENDING_PAYMENT,c.getStatus(id));
        assertEquals(2,c.getFailedAttempts(id));
        assertEquals(PaymentResult.LOCKED,c.pay(id,false,3));
        assertEquals(Status.LOCKED,c.getStatus(id));
        assertEquals(3,c.getFailedAttempts(id));
        assertEquals(18L,c.getLockedUntil(id));
    }
    private void tail(CourseEnrollment c,String... events) {
        List<String> log = c.getAuditLog();
        assertEquals(List.of(events),log.subList(log.size()-events.length,log.size()));
    }

    @Test
    void activeCapacity() {
        CourseEnrollment c = course(3);
        lock(c,"a");
        pending(c,"b");
        assertEquals(PaymentResult.PAID,c.pay("b",true,4));
        pending(c,"p"); // two occupied seats before registration
        waiting(c,"q"); // three occupied seats
        assertEquals(List.of("q"),c.getWaitlistSnapshot());
        tail(c,"PAYMENT_REQUIRED:p:950:0","WAITLISTED:q");
    }

    @Test
    void failureThreshold() { // T5 -> T6
        CourseEnrollment c = course(1);
        lock(c,"p");
        assertEquals(List.of("PAYMENT_REQUIRED:p:950:0","PAYMENT_FAILED:p:1","PAYMENT_FAILED:p:2","PAYMENT_FAILED:p:3","LOCKED:p:18"),c.getAuditLog());
    }

    @ParameterizedTest
    @ValueSource(ints = {0,1,2})
    void acceptedPayment(int failures) {
        CourseEnrollment c = course(1);
        pending(c,"p");
        for(int i=0;i<failures;i++) assertEquals(PaymentResult.FAILED,c.pay("p",false,i+1));
        assertEquals(PaymentResult.PAID,c.pay("p",true,4));
        assertEquals(Status.ENROLLED,c.getStatus("p"));
        assertEquals(0,c.getFailedAttempts("p"));
        assertEquals(0L,c.getLockedUntil("p"));
        tail(c,"PAYMENT_ACCEPTED:p");
    }

    @ParameterizedTest
    @CsvSource({"17,true", "17,false", "18,true", "18,false", "19,true", "19,false"})
    void lockExpiry(long t,boolean accepted) { // T7, T8, T9; T6 -> T9
        CourseEnrollment c = course(1);
        lock(c,"p");
        List<String> before = List.copyOf(c.getAuditLog());
        if(t==17) {
            assertEquals(PaymentResult.LOCKED,c.pay("p",accepted,t));
            assertEquals(Status.LOCKED,c.getStatus("p"));
            assertEquals(3,c.getFailedAttempts("p"));
            assertEquals(18L,c.getLockedUntil("p"));
            assertEquals(before,c.getAuditLog());
        } else if(accepted) {
            assertEquals(PaymentResult.PAID,c.pay("p",true,t));
            assertEquals(Status.ENROLLED,c.getStatus("p"));
            assertEquals(0,c.getFailedAttempts("p"));
            assertEquals(18L,c.getLockedUntil("p"));
            tail(c,"UNLOCKED:p","PAYMENT_ACCEPTED:p");
        } else {
            assertEquals(PaymentResult.LOCKED,c.pay("p",false,t));
            assertEquals(Status.LOCKED,c.getStatus("p"));
            assertEquals(4,c.getFailedAttempts("p"));
            assertEquals(t+15,c.getLockedUntil("p"));
            tail(c,"UNLOCKED:p","PAYMENT_FAILED:p:4","LOCKED:p:"+(t+15));
        }
    }

    @ParameterizedTest
    @CsvSource({"PENDING_PAYMENT,0", "PENDING_PAYMENT,1", "PENDING_PAYMENT,2", "WAITLISTED,1", "WAITLISTED,2", "ENROLLED,0", "ENROLLED,1", "ENROLLED,2"})
    void cancelAndQueue(String state,int size) {
        CourseEnrollment c = course(1);
        if(state.equals("WAITLISTED")) { pending(c,"owner"); waiting(c,"p"); if(size==2) waiting(c,"q1"); }
        else {
            pending(c,"p");
            if(state.equals("ENROLLED")) assertEquals(PaymentResult.PAID,c.pay("p",true,1));
            if(size>=1) waiting(c,"q1");
            if(size==2) waiting(c,"q2");
        }
        boolean refund = state.equals("ENROLLED");
        assertEquals(refund ? CancelResult.REFUNDED : CancelResult.CANCELLED,c.cancel("p"));
        assertEquals(Status.CANCELLED,c.getStatus("p"));
        if(refund && size>0) {
            assertEquals(Status.PENDING_PAYMENT,c.getStatus("q1"));
            assertEquals(950L,c.getPayableAmount("q1"));
            assertEquals(0,c.getFailedAttempts("q1"));
            assertEquals(0L,c.getLockedUntil("q1"));
            assertEquals(size==2 ? List.of("q2") : List.of(),c.getWaitlistSnapshot());
            if(size==2) assertEquals(Status.WAITLISTED,c.getStatus("q2"));
            tail(c,"REFUNDED:p","PROMOTED:q1");
        } else if(state.equals("WAITLISTED")) {
            assertEquals(Status.PENDING_PAYMENT,c.getStatus("owner"));
            assertEquals(size==2 ? List.of("q1") : List.of(),c.getWaitlistSnapshot());
            if(size==2) assertEquals(Status.WAITLISTED,c.getStatus("q1"));
            tail(c,"CANCELLED:p");
        } else {
            assertEquals(size==2 ? List.of("q1","q2") : size==1 ? List.of("q1") : List.of(),c.getWaitlistSnapshot());
            if(size>=1) assertEquals(Status.WAITLISTED,c.getStatus("q1"));
            if(size==2) assertEquals(Status.WAITLISTED,c.getStatus("q2"));
            tail(c,refund ? "REFUNDED:p" : "CANCELLED:p");
        }
    }

    @Test
    void promotionThenPayment() { // T13 -> T4
        CourseEnrollment c = course(1);
        pending(c,"owner");
        assertEquals(PaymentResult.PAID,c.pay("owner",true,1));
        assertEquals(RegistrationResult.WAITLISTED,c.register(new ScholarshipParticipant("p",25,0,false,false,40,false),2));
        waiting(c,"q");
        assertEquals(CancelResult.REFUNDED,c.cancel("owner"));
        assertEquals(Status.CANCELLED,c.getStatus("owner"));
        assertEquals(Status.PENDING_PAYMENT,c.getStatus("p"));
        assertEquals(600L,c.getPayableAmount("p"));
        assertEquals(List.of("q"),c.getWaitlistSnapshot());
        assertEquals(PaymentResult.PAID,c.pay("p",true,3));
        assertEquals(Status.ENROLLED,c.getStatus("p"));
        assertEquals(Status.WAITLISTED,c.getStatus("q"));
        tail(c,"REFUNDED:owner","PROMOTED:p","PAYMENT_ACCEPTED:p");
    }

    private CourseEnrollment inState(String state) {
        CourseEnrollment c = course(1);
        switch(state) {
            case "NEW" -> assertNull(c.getStatus("p"));
            case "REJECTED" -> assertEquals(RegistrationResult.REJECTED,c.register(new Participant("p",15,0,false,false),0));
            case "PENDING_PAYMENT" -> pending(c,"p");
            case "LOCKED" -> lock(c,"p");
            case "ENROLLED" -> { pending(c,"p"); assertEquals(PaymentResult.PAID,c.pay("p",true,1)); }
            case "WAITLISTED" -> { pending(c,"owner"); waiting(c,"p"); }
            case "CANCELLED" -> { pending(c,"p"); assertEquals(CancelResult.CANCELLED,c.cancel("p")); }
            default -> throw new AssertionError(state);
        }
        assertEquals(state.equals("NEW") ? null : Status.valueOf(state),c.getStatus("p"));
        return c;
    }
    private record Snapshot(Status status,int failures,long expiry,Long amount,List<String> queue,List<String> audit) {}
    private Snapshot snapshot(CourseEnrollment c,String id) {
        Status state = c.getStatus(id);
        return new Snapshot(state,c.getFailedAttempts(id),c.getLockedUntil(id),state==null ? null : c.getPayableAmount(id),c.getWaitlistSnapshot(),List.copyOf(c.getAuditLog()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING_PAYMENT","WAITLISTED","ENROLLED","LOCKED","CANCELLED","REJECTED"})
    void duplicateRegistration(String state) { // I01
        CourseEnrollment c = inState(state);
        Snapshot before = snapshot(c,"p");
        assertEquals(RegistrationResult.ALREADY_PROCESSED,c.register(new Participant(" p ",15,-1,true,false),20));
        assertEquals(before,snapshot(c,"p"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"NEW","WAITLISTED","ENROLLED","CANCELLED","REJECTED"})
    void invalidPayment(String state) { // I02
        CourseEnrollment c = inState(state);
        Snapshot before = snapshot(c,"p");
        for(boolean accepted : new boolean[]{true,false}) {
            assertEquals(PaymentResult.NOT_PAYABLE,c.pay("p",accepted,20));
            assertEquals(before,snapshot(c,"p"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"NEW","LOCKED","CANCELLED","REJECTED"})
    void invalidCancellation(String state) { // I03
        CourseEnrollment c = inState(state);
        Snapshot before = snapshot(c,"p");
        assertEquals(CancelResult.NOT_CANCELLABLE,c.cancel("p"));
        assertEquals(before,snapshot(c,"p"));
    }

    @Test
    void lookupIds() {
        CourseEnrollment c = course(1);
        pending(c,"p");
        Snapshot before = snapshot(c,"p");
        for(String id : new String[]{" p ","unknown",null}) {
            assertNull(c.getStatus(id));
            assertEquals(0,c.getFailedAttempts(id));
            assertEquals(0L,c.getLockedUntil(id));
            assertThrows(IllegalArgumentException.class,() -> c.getPayableAmount(id));
            assertEquals(PaymentResult.NOT_PAYABLE,c.pay(id,true,0));
            assertEquals(PaymentResult.NOT_PAYABLE,c.pay(id,false,0));
            assertEquals(CancelResult.NOT_CANCELLABLE,c.cancel(id));
            assertEquals(before,snapshot(c,"p"));
        }
        assertEquals(PaymentResult.PAID,c.pay("p",true,1));
        assertEquals(Status.ENROLLED,c.getStatus("p"));
        assertEquals(CancelResult.REFUNDED,c.cancel("p"));
        assertEquals(Status.CANCELLED,c.getStatus("p"));
    }
    @Test
    void cancelMiddleOfWaitlistPreservesFifo() {
        CourseEnrollment c = course(1);
        pending(c,"owner");
        assertEquals(PaymentResult.PAID,c.pay("owner",true,1));
        waiting(c,"first");
        waiting(c,"middle");
        waiting(c,"last");

        assertEquals(CancelResult.CANCELLED,c.cancel("middle"));
        assertEquals(Status.CANCELLED,c.getStatus("middle"));
        assertEquals(Status.WAITLISTED,c.getStatus("first"));
        assertEquals(Status.WAITLISTED,c.getStatus("last"));
        assertEquals(Status.ENROLLED,c.getStatus("owner"));
        assertEquals(List.of("first","last"),c.getWaitlistSnapshot());
        tail(c,"CANCELLED:middle");

        assertEquals(CancelResult.REFUNDED,c.cancel("owner"));
        assertEquals(Status.PENDING_PAYMENT,c.getStatus("first"));
        assertEquals(Status.WAITLISTED,c.getStatus("last"));
        assertEquals(Status.CANCELLED,c.getStatus("middle"));
        assertEquals(List.of("last"),c.getWaitlistSnapshot());
        tail(c,"REFUNDED:owner","PROMOTED:first");
    }

    @Test
    void cancelPendingAfterTwoFailures() {
        CourseEnrollment c = course(1);
        pending(c,"p");
        waiting(c,"q");
        assertEquals(PaymentResult.FAILED,c.pay("p",false,1));
        assertEquals(PaymentResult.FAILED,c.pay("p",false,2));
        assertEquals(2,c.getFailedAttempts("p"));

        assertEquals(CancelResult.CANCELLED,c.cancel("p"));
        assertEquals(Status.CANCELLED,c.getStatus("p"));
        assertEquals(2,c.getFailedAttempts("p"));
        assertEquals(0L,c.getLockedUntil("p"));
        assertEquals(950L,c.getPayableAmount("p"));
        assertEquals(Status.WAITLISTED,c.getStatus("q"));
        assertEquals(List.of("q"),c.getWaitlistSnapshot());
        tail(c,"CANCELLED:p");

        Snapshot after = snapshot(c,"p");
        assertEquals(PaymentResult.NOT_PAYABLE,c.pay("p",true,3));
        assertEquals(after,snapshot(c,"p"));
    }

    @Test
    void repeatedRelockingRetainsFailuresUntilAcceptedPayment() {
        CourseEnrollment c = course(1);
        lock(c,"p"); // f = 3, L = 18
        assertEquals(PaymentResult.LOCKED,c.pay("p",false,18));
        assertEquals(4,c.getFailedAttempts("p"));
        assertEquals(33L,c.getLockedUntil("p"));
        tail(c,"UNLOCKED:p","PAYMENT_FAILED:p:4","LOCKED:p:33");

        Snapshot before = snapshot(c,"p");
        assertEquals(PaymentResult.LOCKED,c.pay("p",true,32));
        assertEquals(before,snapshot(c,"p"));
        assertEquals(PaymentResult.LOCKED,c.pay("p",false,33));
        assertEquals(Status.LOCKED,c.getStatus("p"));
        assertEquals(5,c.getFailedAttempts("p"));
        assertEquals(48L,c.getLockedUntil("p"));
        tail(c,"UNLOCKED:p","PAYMENT_FAILED:p:5","LOCKED:p:48");

        assertEquals(PaymentResult.PAID,c.pay("p",true,48));
        assertEquals(Status.ENROLLED,c.getStatus("p"));
        assertEquals(0,c.getFailedAttempts("p"));
        assertEquals(48L,c.getLockedUntil("p"));
        tail(c,"UNLOCKED:p","PAYMENT_ACCEPTED:p");
    }

    @Test
    void newRegistrationCanTakeSeatAfterPendingCancellation() {
        CourseEnrollment c = course(1);
        pending(c,"p");
        waiting(c,"q");
        assertEquals(CancelResult.CANCELLED,c.cancel("p"));
        assertEquals(Status.CANCELLED,c.getStatus("p"));
        assertEquals(Status.WAITLISTED,c.getStatus("q"));
        assertEquals(List.of("q"),c.getWaitlistSnapshot());
        tail(c,"CANCELLED:p");

        assertEquals(RegistrationResult.PAYMENT_REQUIRED,c.register(p("new"),2));
        assertEquals(Status.PENDING_PAYMENT,c.getStatus("new"));
        assertEquals(Status.WAITLISTED,c.getStatus("q"));
        assertEquals(List.of("q"),c.getWaitlistSnapshot());
        tail(c,"CANCELLED:p","PAYMENT_REQUIRED:new:950:2");
    }
}
