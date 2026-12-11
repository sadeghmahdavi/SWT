package edu.university.enrollment.whitebox;

import edu.university.enrollment.CourseEnrollment;
import edu.university.enrollment.CourseEnrollment.RegistrationResult;
import edu.university.enrollment.Participant;
import edu.university.enrollment.ScholarshipParticipant;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WhiteboxStructuralTest {

    private static final long NOW = 100L;
    private static final long BASE_PRICE = 1000L;

    // =========================================================================
    // Part 2-1: Edge-Pair Coverage for validateParticipant (TARGET: CFG)
    // =========================================================================

    @Test
    void tp1_emptyId_coversStart_N1_R1() {
        // Path: Start -> N1 -> R1
        // Edge-Pairs: [Start, N1, R1]
        CourseEnrollment c = new CourseEnrollment(1, BASE_PRICE, false);
        Participant p = new Participant("   ", 25, 0, false, false);
        assertEquals(RegistrationResult.REJECTED, c.register(p, NOW));
        assertEquals("REJECTED::EMPTY_ID", c.getAuditLog().get(0));
    }

    @Test
    void tp2_ageOutOfRange_coversN1_N2_R2() {
        // Path: Start -> N1 -> N2 -> R2
        // Edge-Pairs: [Start, N1, N2], [N1, N2, R2]
        CourseEnrollment c = new CourseEnrollment(1, BASE_PRICE, false);
        Participant p = new Participant("p2", 15, 0, false, false);
        assertEquals(RegistrationResult.REJECTED, c.register(p, NOW));
        assertEquals("REJECTED:p2:AGE_OUT_OF_RANGE", c.getAuditLog().get(0));
    }

    @Test
    void tp3_blacklisted_coversN1_N2_N3_R3() {
        // Path: Start -> N1 -> N2 -> N3 -> R3
        // Edge-Pairs: [N1, N2, N3], [N2, N3, R3]
        CourseEnrollment c = new CourseEnrollment(1, BASE_PRICE, false);
        Participant p = new Participant("p3", 25, 0, true, false);
        assertEquals(RegistrationResult.REJECTED, c.register(p, NOW));
        assertEquals("REJECTED:p3:BLACKLISTED", c.getAuditLog().get(0));
    }

    @Test
    void tp4_invalidHistory_coversN2_N3_N4_R4() {
        // Path: Start -> N1 -> N2 -> N3 -> N4 -> R4
        // Edge-Pairs: [N2, N3, N4], [N3, N4, R4]
        CourseEnrollment c = new CourseEnrollment(1, BASE_PRICE, false);
        Participant p = new Participant("p4", 25, -1, false, false);
        assertEquals(RegistrationResult.REJECTED, c.register(p, NOW));
        assertEquals("REJECTED:p4:INVALID_HISTORY", c.getAuditLog().get(0));
    }

    @Test
    void tp5_prerequisiteFailed_coversN3_N4_N5_R5() {
        // Path: Start -> N1 -> N2 -> N3 -> N4 -> N5 -> R5
        // Edge-Pairs: [N3, N4, N5], [N4, N5, R5]
        CourseEnrollment c = new CourseEnrollment(1, BASE_PRICE, true);
        Participant p = new Participant("p5", 25, 0, false, false);
        assertEquals(RegistrationResult.REJECTED, c.register(p, NOW));
        assertEquals("REJECTED:p5:PREREQUISITE", c.getAuditLog().get(0));
    }

    @Test
    void tp6_validRegular_coversN4_N5_N6_Rnull() {
        // Path: Start -> N1 -> N2 -> N3 -> N4 -> N5 -> N6 -> R_null
        // Edge-Pairs: [N4, N5, N6], [N5, N6, R_null]
        CourseEnrollment c = new CourseEnrollment(1, BASE_PRICE, false);
        Participant p = new Participant("p6", 25, 0, false, false);
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(p, NOW));
    }

    @Test
    void tp7_invalidScholarship_coversN5_N6_N7_R6() {
        // Path: Start -> N1 -> N2 -> N3 -> N4 -> N5 -> N6 -> N7 -> R6
        // Edge-Pairs: [N5, N6, N7], [N6, N7, R6]
        CourseEnrollment c = new CourseEnrollment(1, BASE_PRICE, false);
        Participant p = new ScholarshipParticipant("p7", 25, 0, false, false, -1, false);
        assertEquals(RegistrationResult.REJECTED, c.register(p, NOW));
        assertEquals("REJECTED:p7:INVALID_SCHOLARSHIP", c.getAuditLog().get(0));
    }

    @Test
    void tp8_validScholarship_coversN6_N7_Rnull() {
        // Path: Start -> N1 -> N2 -> N3 -> N4 -> N5 -> N6 -> N7 -> R_null
        // Edge-Pairs: [N6, N7, R_null]
        CourseEnrollment c = new CourseEnrollment(1, BASE_PRICE, false);
        Participant p = new ScholarshipParticipant("p8", 25, 0, false, false, 50, false);
        assertEquals(RegistrationResult.PAYMENT_REQUIRED, c.register(p, NOW));
    }

    // =========================================================================
    // Part 2-2: CACC for calculatePayableAmount (TARGET: CACC)
    // =========================================================================

    @Test
    void caccClauseA_completedCourses() {
        CourseEnrollment c = new CourseEnrollment(1, BASE_PRICE, false);
        Participant aTrue = new Participant("aT", 25, 1, false, true);
        Participant aFalse = new Participant("aF", 25, 0, false, true);

        assertEquals(750L, c.calculatePayableAmount(aTrue));
        assertEquals(950L, c.calculatePayableAmount(aFalse));
    }

    @Test
    void caccClauseB_placementTest() {
        CourseEnrollment c = new CourseEnrollment(1, BASE_PRICE, false);
        Participant bTrue = new Participant("bT", 25, 1, false, true);
        Participant bFalse = new Participant("bF", 25, 1, false, false);

        assertEquals(750L, c.calculatePayableAmount(bTrue));
        assertEquals(850L, c.calculatePayableAmount(bFalse));
    }

    @Test
    void caccClauseC_ageAtMostThirty() {
        CourseEnrollment c = new CourseEnrollment(1, BASE_PRICE, false);
        Participant cTrue = new Participant("cT", 30, 1, false, true);
        Participant cFalse = new Participant("cF", 31, 1, false, true);

        assertEquals(750L, c.calculatePayableAmount(cTrue));
        assertEquals(850L, c.calculatePayableAmount(cFalse));
    }

    @Test
    void caccClauseD_scholarshipParticipant() {
        CourseEnrollment c = new CourseEnrollment(1, BASE_PRICE, false);
        Participant dTrue = new ScholarshipParticipant("dT", 31, 1, false, true, 10, false);
        Participant dFalse = new Participant("dF", 31, 1, false, true);

        assertEquals(750L, c.calculatePayableAmount(dTrue));
        assertEquals(850L, c.calculatePayableAmount(dFalse));
    }
    @Test
    void tp9_upperAgeBoundary_shortCircuit() {
        CourseEnrollment c =
                new CourseEnrollment(1, BASE_PRICE, false);

        Participant p =
                new Participant("p9", 101, 0, false, false);

        assertEquals(
                RegistrationResult.REJECTED,
                c.register(p, NOW)
        );

        assertEquals(
                "REJECTED:p9:AGE_OUT_OF_RANGE",
                c.getAuditLog().get(0)
        );
    }

    @Test
    void tp10_upperScholarshipBoundary_shortCircuit() {
        CourseEnrollment c =
                new CourseEnrollment(1, BASE_PRICE, false);

        Participant p = new ScholarshipParticipant(
                "p10", 25, 0, false, false, 101, false
        );

        assertEquals(
                RegistrationResult.REJECTED,
                c.register(p, NOW)
        );

        assertEquals(
                "REJECTED:p10:INVALID_SCHOLARSHIP",
                c.getAuditLog().get(0)
        );
    }
}