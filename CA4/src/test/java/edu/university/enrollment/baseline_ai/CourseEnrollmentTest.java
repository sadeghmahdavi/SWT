package edu.university.enrollment.baseline_ai;

import edu.university.enrollment.CourseEnrollment;
import edu.university.enrollment.Participant;
import edu.university.enrollment.ScholarshipParticipant;

import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static edu.university.enrollment.CourseEnrollment.*;

class CourseEnrollmentTest {
    private static final long NOW = 100L;
    private static final long PRICE = 1000L;

    private CourseEnrollment course(int capacity) {
        return new CourseEnrollment(capacity, PRICE, false);
    }

    private Participant regular(String id) {
        return new Participant(id, 25, 0, false, false);
    }

    private void registerPending(CourseEnrollment c, String id) {
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(regular(id), NOW));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus(id));
    }

    private void lock(CourseEnrollment c, String id) {
        registerPending(c, id);
        assertEquals(PaymentResult.FAILED, c.pay(id, false, NOW));
        assertEquals(PaymentResult.FAILED, c.pay(id, false, NOW + 1));
        assertEquals(PaymentResult.LOCKED, c.pay(id, false, NOW + 2));
        assertEquals(Status.LOCKED, c.getStatus(id));
        assertEquals(3, c.getFailedAttempts(id));
        assertEquals(NOW + 17, c.getLockedUntil(id));
    }

    private void assertRejected(CourseEnrollment c, Participant p, String reason) {
        assertEquals(RegistrationResult.REJECTED, c.register(p, NOW));
        assertEquals(Status.REJECTED, c.getStatus(p.getId()));
        assertEquals(0L, c.getPayableAmount(p.getId()));
        assertEquals(List.of("REJECTED:" + p.getId() + ":" + reason), c.getAuditLog());
        assertTrue(c.getWaitlistSnapshot().isEmpty());
    }

    // Participant and ScholarshipParticipant

    @Test
    void participantStoresFieldsAndTrimsId() {
        Participant p = new Participant("  P1  ", 24, 2, true, true);
        assertEquals("P1", p.getId());
        assertEquals(24, p.getAge());
        assertEquals(2, p.getCompletedCourses());
        assertTrue(p.isBlacklisted());
        assertTrue(p.hasPassedPlacementTest());
    }

    @Test
    void nullIdIsRejectedByParticipantConstructor() {
        assertThrows(NullPointerException.class,
                () -> new Participant(null, 25, 0, false, false));
        assertThrows(NullPointerException.class,
                () -> new ScholarshipParticipant(null, 25, 0, false, false, 20, false));
    }

    @Test
    void regularDiscountDependsOnCompletedCourses() {
        assertEquals(5, new Participant("a", 25, -1, false, false).getMaximumDiscountPercent());
        assertEquals(5, regular("b").getMaximumDiscountPercent());
        assertEquals(15, new Participant("c", 25, 1, false, false).getMaximumDiscountPercent());
    }

    @Test
    void regularPrerequisitesDependOnCourseAndPlacementTest() {
        Participant failed = regular("a");
        Participant passed = new Participant("b", 25, 0, false, true);
        assertTrue(failed.satisfiesCoursePrerequisite(false));
        assertFalse(failed.satisfiesCoursePrerequisite(true));
        assertTrue(passed.satisfiesCoursePrerequisite(false));
        assertTrue(passed.satisfiesCoursePrerequisite(true));
    }

    @Test
    void scholarshipStoresFieldsAndUsesGreaterDiscount() {
        ScholarshipParticipant low = new ScholarshipParticipant("a", 25, 1, false, false, 10, true);
        ScholarshipParticipant equal = new ScholarshipParticipant("b", 25, 1, false, false, 15, false);
        ScholarshipParticipant high = new ScholarshipParticipant("c", 25, 1, false, false, 40, false);
        assertEquals(10, low.getScholarshipPercent());
        assertTrue(low.hasPrerequisiteWaiver());
        assertFalse(equal.hasPrerequisiteWaiver());
        assertEquals(15, low.getMaximumDiscountPercent());
        assertEquals(15, equal.getMaximumDiscountPercent());
        assertEquals(40, high.getMaximumDiscountPercent());
    }

    @Test
    void scholarshipPrerequisiteCanBeSatisfiedByWaiverOrPlacement() {
        Participant waiver = new ScholarshipParticipant("a", 25, 0, false, false, 20, true);
        Participant neither = new ScholarshipParticipant("b", 25, 0, false, false, 20, false);
        Participant passed = new ScholarshipParticipant("c", 25, 0, false, true, 20, false);
        assertTrue(waiver.satisfiesCoursePrerequisite(true));
        assertFalse(neither.satisfiesCoursePrerequisite(true));
        assertTrue(neither.satisfiesCoursePrerequisite(false));
        assertTrue(passed.satisfiesCoursePrerequisite(true));
    }

    // Course construction and registration

    @Test
    void constructorCapacityAndPriceBoundaries() {
        assertThrows(IllegalArgumentException.class, () -> new CourseEnrollment(-1, PRICE, false));
        assertThrows(IllegalArgumentException.class, () -> new CourseEnrollment(0, PRICE, false));
        assertEquals(1, new CourseEnrollment(1, PRICE, false).getCapacity());
        assertEquals(2, new CourseEnrollment(2, PRICE, false).getCapacity());
        assertThrows(IllegalArgumentException.class, () -> new CourseEnrollment(1, -1, false));
        assertEquals(0L, new CourseEnrollment(1, 0, false).calculatePayableAmount(regular("a")));
        assertEquals(1L, new CourseEnrollment(1, 1, false).calculatePayableAmount(regular("a")));
    }

    @Test
    void nullParticipantIsRejectedWithoutCreatingRecord() {
        CourseEnrollment c = course(1);
        assertThrows(NullPointerException.class, () -> c.register(null, NOW));
        assertThrows(NullPointerException.class, () -> c.calculatePayableAmount(null));
        assertTrue(c.getAuditLog().isEmpty());
        registerPending(c, "a");
    }

    @Test
    void blankIdsAreRejected() {
        for (String id : List.of("", "   ", "\u2003")) {
            assertRejected(course(1), regular(id), "EMPTY_ID");
        }
    }

    @Test
    void ageBoundaries() {
        for (int age : new int[]{15, 16, 17, 99, 100, 101}) {
            CourseEnrollment c = course(1);
            Participant p = new Participant("a", age, 0, false, false);
            if (age == 15 || age == 101) {
                assertRejected(c, p, "AGE_OUT_OF_RANGE");
            } else {
                assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(p, NOW), "age=" + age);
                assertEquals(Status.PENDING_PAYMENT, c.getStatus("a"));
            }
        }
    }

    @Test
    void blacklistedParticipantIsRejected() {
        assertRejected(course(1), new Participant("a", 25, 0, true, false), "BLACKLISTED");
    }

    @Test
    void historyBoundaries() {
        assertRejected(course(1), new Participant("a", 25, -1, false, false), "INVALID_HISTORY");
        for (int completed : new int[]{0, 1}) {
            CourseEnrollment c = course(1);
            assertEquals(RegistrationResult.PAYMENT_REQUIRED,
                    c.register(new Participant("a", 25, completed, false, false), NOW));
            assertEquals(completed == 0 ? 950L : 850L, c.getPayableAmount("a"));
        }
    }

    @Test
    void advancedCourseRegistrationChecksPrerequisites() {
        assertRejected(new CourseEnrollment(1, PRICE, true), regular("a"), "PREREQUISITE");
        CourseEnrollment c = new CourseEnrollment(3, PRICE, true);
        assertEquals(RegistrationResult.PAYMENT_REQUIRED,
                c.register(new Participant("b", 25, 0, false, true), NOW));
        assertEquals(RegistrationResult.PAYMENT_REQUIRED,
                c.register(new ScholarshipParticipant("c", 25, 0, false, false, 20, true), NOW));
        assertEquals(RegistrationResult.REJECTED,
                c.register(new ScholarshipParticipant("d", 25, 0, false, false, 20, false), NOW));
        assertEquals(Status.REJECTED, c.getStatus("d"));
        assertEquals("REJECTED:d:PREREQUISITE", c.getAuditLog().get(2));
    }

    @Test
    void scholarshipPercentBoundaries() {
        for (int percent : new int[]{-1, 0, 1, 99, 100, 101}) {
            CourseEnrollment c = course(1);
            Participant p = new ScholarshipParticipant("a", 25, 0, false, false, percent, false);
            if (percent == -1 || percent == 101) {
                assertRejected(c, p, "INVALID_SCHOLARSHIP");
            } else {
                assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(p, NOW));
                assertEquals(Status.PENDING_PAYMENT, c.getStatus("a"));
                long expected = percent <= 1 ? 950L : percent == 99 ? 10L : 0L;
                assertEquals(expected, c.getPayableAmount("a"));
            }
        }
    }

    @Test
    void rejectionUsesFirstFailingValidationRule() {
        assertRejected(new CourseEnrollment(1, PRICE, true),
                new ScholarshipParticipant(" ", 15, -1, true, false, 101, false), "EMPTY_ID");
    }

    @Test
    void validRegistrationStoresAmountAndAuditEvent() {
        CourseEnrollment c = course(1);
        assertNull(c.getStatus("a"));
        registerPending(c, "a");
        assertEquals(950L, c.getPayableAmount("a"));
        assertEquals(0, c.getFailedAttempts("a"));
        assertEquals(0L, c.getLockedUntil("a"));
        assertEquals(List.of("PAYMENT_REQUIRED:a:950:100"), c.getAuditLog());
    }

    @Test
    void capacityBoundaryAndWaitlistOrder() {
        CourseEnrollment c = course(2);
        registerPending(c, "a"); // active count before registration: 0
        registerPending(c, "b"); // active count before registration: capacity - 1
        assertEquals(RegistrationResult.WAITLISTED, c.register(regular("c"), NOW));
        assertEquals(RegistrationResult.WAITLISTED, c.register(regular("d"), NOW));
        assertEquals(Status.WAITLISTED, c.getStatus("c"));
        assertEquals(Status.WAITLISTED, c.getStatus("d"));
        assertEquals(950L, c.getPayableAmount("c"));
        assertEquals(List.of("c", "d"), c.getWaitlistSnapshot());
        assertEquals(List.of("PAYMENT_REQUIRED:a:950:100", "PAYMENT_REQUIRED:b:950:100",
                "WAITLISTED:c", "WAITLISTED:d"), c.getAuditLog());
    }

    @Test
    void rejectedParticipantDoesNotOccupyCapacity() {
        CourseEnrollment c = course(1);
        assertRejected(c, new Participant("a", 15, 0, false, false), "AGE_OUT_OF_RANGE");
        registerPending(c, "b");
        assertEquals(RegistrationResult.REJECTED,
                c.register(new Participant("c", 15, 0, false, false), NOW));
        assertTrue(c.getWaitlistSnapshot().isEmpty());
    }

    @Test
    void duplicateRegistrationPreservesOriginalRecordInEveryStoredStatus() {
        CourseEnrollment c = course(4);
        registerPending(c, "pending");
        registerPending(c, "enrolled");
        assertEquals(PaymentResult.PAID, c.pay("enrolled", true, NOW));
        lock(c, "locked");
        registerPending(c, "cancelled");
        assertEquals(CancelResult.CANCELLED, c.cancel("cancelled"));
        registerPending(c, "filler");
        assertEquals(RegistrationResult.WAITLISTED, c.register(regular("waiting"), NOW));
        assertEquals(RegistrationResult.REJECTED,
                c.register(new Participant("rejected", 15, 0, false, false), NOW));
        List<String> before = List.copyOf(c.getAuditLog());
        String[] ids = {"pending", "enrolled", "locked", "cancelled", "waiting", "rejected"};
        Status[] statuses = {Status.PENDING_PAYMENT, Status.ENROLLED, Status.LOCKED,
                Status.CANCELLED, Status.WAITLISTED, Status.REJECTED};
        for (int i = 0; i < ids.length; i++) {
            Participant replacement = new Participant(" " + ids[i] + " ", 40, 4, false, true);
            assertEquals(RegistrationResult.ALREADY_PROCESSED, c.register(replacement, NOW + 20));
            assertEquals(statuses[i], c.getStatus(ids[i]));
            assertEquals(statuses[i] == Status.REJECTED ? 0L : 950L, c.getPayableAmount(ids[i]));
        }
        assertEquals(before, c.getAuditLog());
        assertEquals(List.of("waiting"), c.getWaitlistSnapshot());
    }

    // Pricing

    @Test
    void regularPricingAndLoyaltyConditions() {
        CourseEnrollment c = course(1);
        assertEquals(950L, c.calculatePayableAmount(new Participant("a", 25, 0, false, true)));
        assertEquals(850L, c.calculatePayableAmount(new Participant("b", 25, 1, false, false)));
        assertEquals(750L, c.calculatePayableAmount(new Participant("c", 25, 1, false, true)));
        assertEquals(850L, c.calculatePayableAmount(new Participant("d", 31, 1, false, true)));
    }

    @Test
    void ageThirtyIsInclusiveForRegularLoyaltyDiscount() {
        CourseEnrollment c = course(1);
        assertEquals(750L, c.calculatePayableAmount(new Participant("a", 29, 1, false, true)));
        assertEquals(750L, c.calculatePayableAmount(new Participant("b", 30, 1, false, true)));
        assertEquals(850L, c.calculatePayableAmount(new Participant("c", 31, 1, false, true)));
    }

    @Test
    void scholarshipPricingUsesHigherDiscountAndAllowsLoyaltyAboveAgeThirty() {
        CourseEnrollment c = course(1);
        assertEquals(850L, c.calculatePayableAmount(new ScholarshipParticipant("a", 40, 1, false, false, 10, false)));
        assertEquals(600L, c.calculatePayableAmount(new ScholarshipParticipant("b", 40, 1, false, false, 40, false)));
        assertEquals(500L, c.calculatePayableAmount(new ScholarshipParticipant("c", 40, 1, false, true, 40, false)));
        assertEquals(750L, c.calculatePayableAmount(new ScholarshipParticipant("d", 40, 1, false, true, 10, false)));
        assertEquals(600L, c.calculatePayableAmount(new ScholarshipParticipant("e", 40, 0, false, true, 40, false)));
    }

    @Test
    void loyaltyDiscountCapsAtOneHundred() {
        CourseEnrollment c = course(1);
        assertEquals(10L, c.calculatePayableAmount(new ScholarshipParticipant("a", 25, 1, false, true, 89, false)));
        assertEquals(0L, c.calculatePayableAmount(new ScholarshipParticipant("b", 25, 1, false, true, 90, false)));
        assertEquals(0L, c.calculatePayableAmount(new ScholarshipParticipant("c", 25, 1, false, true, 91, false)));
    }

    @Test
    void priceUsesIntegerDivisionAndDirectPricingDoesNotValidateRegistration() {
        CourseEnrollment c = new CourseEnrollment(1, 101, false);
        assertEquals(96L, c.calculatePayableAmount(regular("a")));
        CourseEnrollment normal = course(1);
        Participant invalid = new ScholarshipParticipant("b", 25, 0, false, false, 101, false);
        assertEquals(0L, normal.calculatePayableAmount(invalid));
        assertRejected(normal, invalid, "INVALID_SCHOLARSHIP");
    }

    // Payment and lock handling

    @Test
    void acceptedPaymentEnrollsParticipantAndResetsFailureCount() {
        CourseEnrollment c = course(1);
        registerPending(c, "a");
        assertEquals(PaymentResult.FAILED, c.pay("a", false, NOW));
        assertEquals(1, c.getFailedAttempts("a"));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus("a"));
        assertEquals(PaymentResult.PAID, c.pay("a", true, NOW + 1));
        assertEquals(Status.ENROLLED, c.getStatus("a"));
        assertEquals(0, c.getFailedAttempts("a"));
        assertEquals(List.of("PAYMENT_REQUIRED:a:950:100", "PAYMENT_FAILED:a:1", "PAYMENT_ACCEPTED:a"), c.getAuditLog());
    }

    @Test
    void thirdFailureLocksAndEarlierFailuresRemainPending() {
        CourseEnrollment c = course(1);
        registerPending(c, "a");
        for (int i = 1; i <= 2; i++) {
            assertEquals(PaymentResult.FAILED, c.pay("a", false, NOW + i - 1));
            assertEquals(i, c.getFailedAttempts("a"));
            assertEquals(Status.PENDING_PAYMENT, c.getStatus("a"));
            assertEquals(0L, c.getLockedUntil("a"));
        }
        assertEquals(PaymentResult.LOCKED, c.pay("a", false, NOW + 2));
        assertEquals(3, c.getFailedAttempts("a"));
        assertEquals(Status.LOCKED, c.getStatus("a"));
        assertEquals(117L, c.getLockedUntil("a"));
        assertEquals(List.of("PAYMENT_REQUIRED:a:950:100", "PAYMENT_FAILED:a:1", "PAYMENT_FAILED:a:2",
                "PAYMENT_FAILED:a:3", "LOCKED:a:117"), c.getAuditLog());
    }

    @Test
    void paymentBeforeLockExpiryHasNoSideEffects() {
        CourseEnrollment c = course(1);
        lock(c, "a");
        List<String> before = List.copyOf(c.getAuditLog());
        assertEquals(PaymentResult.LOCKED, c.pay("a", true, 116));
        assertEquals(PaymentResult.LOCKED, c.pay("a", false, 116));
        assertEquals(Status.LOCKED, c.getStatus("a"));
        assertEquals(3, c.getFailedAttempts("a"));
        assertEquals(117L, c.getLockedUntil("a"));
        assertEquals(before, c.getAuditLog());
    }

    @Test
    void acceptedPaymentAtOrAfterExpiryUnlocksAndEnrolls() {
        for (long time : new long[]{117, 118}) {
            CourseEnrollment c = course(1);
            lock(c, "a");
            assertEquals(PaymentResult.PAID, c.pay("a", true, time));
            assertEquals(Status.ENROLLED, c.getStatus("a"));
            assertEquals(0, c.getFailedAttempts("a"));
            assertEquals(117L, c.getLockedUntil("a")); // stored timestamp is not cleared
            assertEquals(List.of("UNLOCKED:a", "PAYMENT_ACCEPTED:a"), c.getAuditLog().subList(5, 7));
        }
    }

    @Test
    void failedPaymentAtExpiryImmediatelyRelocksWithRetainedCounter() {
        CourseEnrollment c = course(1);
        lock(c, "a");
        assertEquals(PaymentResult.LOCKED, c.pay("a", false, 117));
        assertEquals(Status.LOCKED, c.getStatus("a"));
        assertEquals(4, c.getFailedAttempts("a"));
        assertEquals(132L, c.getLockedUntil("a"));
        assertEquals(List.of("UNLOCKED:a", "PAYMENT_FAILED:a:4", "LOCKED:a:132"), c.getAuditLog().subList(5, 8));
    }

    @Test
    void paymentNotAllowedInOtherStatesOrForUnknownId() {
        CourseEnrollment c = course(2);
        registerPending(c, "enrolled");
        assertEquals(PaymentResult.PAID, c.pay("enrolled", true, NOW));
        registerPending(c, "cancelled");
        assertEquals(CancelResult.CANCELLED, c.cancel("cancelled"));
        registerPending(c, "filler");
        assertEquals(RegistrationResult.WAITLISTED, c.register(regular("waiting"), NOW));
        assertEquals(RegistrationResult.REJECTED,
                c.register(new Participant("rejected", 15, 0, false, false), NOW));
        List<String> before = List.copyOf(c.getAuditLog());
        String[] ids = {"enrolled", "cancelled", "waiting", "rejected", "unknown", null};
        Status[] states = {Status.ENROLLED, Status.CANCELLED, Status.WAITLISTED, Status.REJECTED, null, null};
        for (int i = 0; i < ids.length; i++) {
            assertEquals(PaymentResult.NOT_PAYABLE, c.pay(ids[i], true, NOW));
            assertEquals(PaymentResult.NOT_PAYABLE, c.pay(ids[i], false, NOW));
            assertEquals(states[i], c.getStatus(ids[i]));
        }
        assertEquals(before, c.getAuditLog());
    }

    @Test
    void lockedAndEnrolledRecordsContinueToOccupyCapacity() {
        CourseEnrollment c = course(2);
        lock(c, "locked");
        registerPending(c, "enrolled");
        assertEquals(PaymentResult.PAID, c.pay("enrolled", true, NOW));
        assertEquals(RegistrationResult.WAITLISTED, c.register(regular("waiting"), 118));
        assertEquals(Status.LOCKED, c.getStatus("locked")); // time alone does not unlock
        assertEquals(List.of("waiting"), c.getWaitlistSnapshot());
    }

    // Cancellation and waitlist promotion

    @Test
    void cancellingPendingDoesNotPromoteAndNewRegistrationCanTakeSeat() {
        CourseEnrollment c = course(1);
        registerPending(c, "a");
        assertEquals(RegistrationResult.WAITLISTED, c.register(regular("b"), NOW));
        assertEquals(CancelResult.CANCELLED, c.cancel("a"));
        assertEquals(Status.CANCELLED, c.getStatus("a"));
        assertEquals(Status.WAITLISTED, c.getStatus("b"));
        assertEquals(List.of("b"), c.getWaitlistSnapshot());
        assertEquals("CANCELLED:a", c.getAuditLog().get(2));
        registerPending(c, "c");
        assertEquals(Status.WAITLISTED, c.getStatus("b"));
    }

    @Test
    void cancellingWaitlistedRemovesOnlyThatParticipant() {
        CourseEnrollment c = course(1);
        registerPending(c, "a");
        c.register(regular("b"), NOW);
        c.register(regular("c"), NOW);
        assertEquals(CancelResult.CANCELLED, c.cancel("b"));
        assertEquals(Status.CANCELLED, c.getStatus("b"));
        assertEquals(Status.WAITLISTED, c.getStatus("c"));
        assertEquals(List.of("c"), c.getWaitlistSnapshot());
        assertEquals("CANCELLED:b", c.getAuditLog().get(3));
        assertEquals(PaymentResult.PAID, c.pay("a", true, NOW));
        assertEquals(CancelResult.REFUNDED, c.cancel("a"));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus("c"));
    }

    @Test
    void refundPromotesExactlyOneWaitlistedParticipantInFifoOrder() {
        CourseEnrollment c = course(1);
        registerPending(c, "a");
        assertEquals(PaymentResult.PAID, c.pay("a", true, NOW));
        Participant b = new ScholarshipParticipant("b", 25, 0, false, false, 50, false);
        assertEquals(RegistrationResult.WAITLISTED, c.register(b, NOW));
        assertEquals(RegistrationResult.WAITLISTED, c.register(regular("c"), NOW));
        assertEquals(CancelResult.REFUNDED, c.cancel("a"));
        assertEquals(Status.CANCELLED, c.getStatus("a"));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus("b"));
        assertEquals(500L, c.getPayableAmount("b"));
        assertEquals(Status.WAITLISTED, c.getStatus("c"));
        assertEquals(List.of("c"), c.getWaitlistSnapshot());
        assertEquals(List.of("REFUNDED:a", "PROMOTED:b"), c.getAuditLog().subList(4, 6));
        assertEquals(PaymentResult.PAID, c.pay("b", true, NOW + 1));
        assertEquals(CancelResult.REFUNDED, c.cancel("b"));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus("c"));
        assertTrue(c.getWaitlistSnapshot().isEmpty());
    }

    @Test
    void refundWithEmptyWaitlistFreesSeat() {
        CourseEnrollment c = course(1);
        registerPending(c, "a");
        assertEquals(PaymentResult.PAID, c.pay("a", true, NOW));
        assertEquals(CancelResult.REFUNDED, c.cancel("a"));
        assertEquals(Status.CANCELLED, c.getStatus("a"));
        assertTrue(c.getWaitlistSnapshot().isEmpty());
        assertEquals(List.of("PAYMENT_REQUIRED:a:950:100", "PAYMENT_ACCEPTED:a", "REFUNDED:a"), c.getAuditLog());
        registerPending(c, "b");
    }

    @Test
    void cancellationIsNotAllowedForLockedRejectedCancelledOrUnknown() {
        CourseEnrollment c = course(2);
        lock(c, "locked");
        registerPending(c, "cancelled");
        assertEquals(CancelResult.CANCELLED, c.cancel("cancelled"));
        assertEquals(RegistrationResult.REJECTED,
                c.register(new Participant("rejected", 15, 0, false, false), NOW));
        List<String> before = List.copyOf(c.getAuditLog());
        String[] ids = {"locked", "cancelled", "rejected", "unknown", null};
        Status[] states = {Status.LOCKED, Status.CANCELLED, Status.REJECTED, null, null};
        for (int i = 0; i < ids.length; i++) {
            assertEquals(CancelResult.NOT_CANCELLABLE, c.cancel(ids[i]));
            assertEquals(states[i], c.getStatus(ids[i]));
        }
        assertEquals(before, c.getAuditLog());
    }

    // Public queries and collection contracts

    @Test
    void unknownParticipantQueriesReturnDocumentedByCodeDefaults() {
        CourseEnrollment c = course(1);
        assertNull(c.getStatus("unknown"));
        assertEquals(0, c.getFailedAttempts("unknown"));
        assertEquals(0L, c.getLockedUntil("unknown"));
        assertThrows(IllegalArgumentException.class, () -> c.getPayableAmount("unknown"));
    }

    @Test
    void lookupIdsAreNotTrimmedAgain() {
        CourseEnrollment c = course(1);
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(regular(" a "), NOW));
        assertNull(c.getStatus(" a "));
        assertEquals(PaymentResult.NOT_PAYABLE, c.pay(" a ", true, NOW));
        assertEquals(CancelResult.NOT_CANCELLABLE, c.cancel(" a "));
        assertEquals(Status.PENDING_PAYMENT, c.getStatus("a"));
    }

    @Test
    void waitlistIsImmutableSnapshotAndAuditIsUnmodifiableLiveView() {
        CourseEnrollment c = course(1);
        registerPending(c, "a");
        c.register(regular("b"), NOW);
        List<String> snapshot = c.getWaitlistSnapshot();
        List<String> audit = c.getAuditLog();
        assertThrows(UnsupportedOperationException.class, () -> snapshot.add("x"));
        assertThrows(UnsupportedOperationException.class, () -> audit.add("x"));
        assertEquals(CancelResult.CANCELLED, c.cancel("b"));
        assertEquals(List.of("b"), snapshot);
        assertTrue(c.getWaitlistSnapshot().isEmpty());
        assertEquals("CANCELLED:b", audit.get(audit.size() - 1));
    }
}
