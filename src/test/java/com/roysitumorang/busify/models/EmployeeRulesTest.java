package com.roysitumorang.busify.models;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rules of employees, licences, attendance and leaves that need no database. */
class EmployeeRulesTest {
    private static final LocalDate DATE = LocalDate.of(2027, 6, 2);

    @Test
    @DisplayName("HR-04: an employee works from the first to the last working day")
    void employment() {
        Employee employee = new Employee(null, null, null, null, null, null, null, null, null, null,
                DATE, DATE.plusDays(1), null, null);
        assertFalse(employee.worksOn(DATE.minusDays(1)));
        assertTrue(employee.worksOn(DATE));
        assertTrue(employee.worksOn(DATE.plusDays(1)));
        assertFalse(employee.worksOn(DATE.plusDays(2)));
    }

    private static DrivingLicence licence(DrivingLicence.LicenceClass licenceClass, LocalDate expiresOn) {
        return new DrivingLicence(null, null, null, licenceClass, "", expiresOn, null, null);
    }

    @Test
    @DisplayName("HR-05: a bus needs a valid B1 Umum or B2 Umum")
    void licences() {
        assertTrue(DrivingLicence.allowBusOn(DATE, List.of(licence(DrivingLicence.LicenceClass.B1_UMUM, DATE))));
        assertTrue(DrivingLicence.allowBusOn(DATE, List.of(
                licence(DrivingLicence.LicenceClass.A, DATE), licence(DrivingLicence.LicenceClass.B2_UMUM, DATE))));
        assertFalse(DrivingLicence.allowBusOn(DATE, List.of(
                licence(DrivingLicence.LicenceClass.B1, DATE.plusYears(1)),
                licence(DrivingLicence.LicenceClass.B1_UMUM, DATE.minusDays(1)))));
        assertFalse(DrivingLicence.allowBusOn(DATE, List.of()));
    }

    @Test
    @DisplayName("ATT-02: within the tolerance nobody is late, past it every minute counts")
    void lateness() {
        Instant start = Instant.parse("2027-06-02T01:00:00Z");
        assertEquals(0, Shift.lateMinutes(start, 10, start.minusSeconds(3_600)));
        assertEquals(0, Shift.lateMinutes(start, 10, start.plusSeconds(600)));
        assertEquals(11, Shift.lateMinutes(start, 10, start.plusSeconds(660)));
        assertEquals(480, Shift.workedMinutes(start, start.plusSeconds(8 * 3_600)));
    }

    @Test
    @DisplayName("LEV-01, LEV-03: the quota, and which status follows which")
    void leaves() {
        assertEquals(1, new Leave.Input(Leave.Type.SICK, DATE, DATE, "flu").dayCount());
        assertEquals(29, new Leave.Input(Leave.Type.SICK, DATE, DATE.plusWeeks(4), "surgery").dayCount());
        assertTrue(Leave.fitsQuota(10, 2, 12));
        assertFalse(Leave.fitsQuota(10, 3, 12));
        assertTrue(Leave.Status.PENDING.canBecome(Leave.Status.APPROVED));
        assertTrue(Leave.Status.APPROVED.canBecome(Leave.Status.CANCELLED));
        assertFalse(Leave.Status.APPROVED.canBecome(Leave.Status.REJECTED));
        assertFalse(Leave.Status.REJECTED.canBecome(Leave.Status.APPROVED));
    }
}
