package com.roysitumorang.busify.models;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rules of bus types, documents, services and spare parts that need no database. */
class AssetRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2027, 6, 2);

    @Test
    @DisplayName("MST-03: seats count from the front, letters from the left")
    void seatPlan() {
        SeatPlan plan = new SeatPlan(2, 2, 1, 4, List.of("2C"));
        assertEquals(List.of("1A", "1B", "1C", "2A", "2B", "3A", "3B", "3C", "3D"), plan.seatNumbers());
        assertEquals(List.of("9Z"), new SeatPlan(2, 2, 1, 4, List.of("9Z", "1A")).unknownRemovedSeats());
    }

    @Test
    @DisplayName("AST-04: STNK, KIR and insurance must all be valid on the day, the last day included")
    void documents() {
        Map<BusDocument.Type, LocalDate> expiries = new HashMap<>(Map.of(
                BusDocument.Type.STNK, TODAY, BusDocument.Type.KIR, TODAY.minusDays(1)));
        assertEquals(
                List.of(BusDocument.Type.KIR, BusDocument.Type.INSURANCE), BusDocument.missingOn(TODAY, expiries));
        expiries.put(BusDocument.Type.KIR, TODAY.plusDays(1));
        expiries.put(BusDocument.Type.INSURANCE, TODAY);
        assertEquals(List.of(), BusDocument.missingOn(TODAY, expiries));
    }

    private static ServiceSchedule.Due due(int odometerKm, Integer nextKm, LocalDate nextOn) {
        return new ServiceSchedule(
                null, null, "", "", null, null, 0, TODAY, nextKm, nextOn, odometerKm, null, null)
                .dueOn(TODAY, 1_000, 30);
    }

    @Test
    @DisplayName("MNT-01: due by distance or by date, whichever comes first")
    void serviceDue() {
        assertEquals(ServiceSchedule.Due.NOT_DUE, due(3_999, 5_000, TODAY.plusDays(31)));
        assertEquals(ServiceSchedule.Due.DUE_SOON, due(4_000, 5_000, TODAY.plusDays(31)));
        assertEquals(ServiceSchedule.Due.DUE_SOON, due(0, 5_000, TODAY.plusDays(30)));
        assertEquals(ServiceSchedule.Due.OVERDUE, due(5_000, 5_000, null));
        assertEquals(ServiceSchedule.Due.OVERDUE, due(0, null, TODAY));
    }

    @Test
    @DisplayName("MNT-03: which status follows which")
    void workOrderStatus() {
        assertTrue(WorkOrder.Status.PLANNED.canBecome(WorkOrder.Status.IN_PROGRESS));
        assertFalse(WorkOrder.Status.PLANNED.canBecome(WorkOrder.Status.COMPLETED));
        assertTrue(WorkOrder.Status.IN_PROGRESS.canBecome(WorkOrder.Status.CANCELLED));
        for (WorkOrder.Status next : WorkOrder.Status.values()) {
            assertFalse(WorkOrder.Status.COMPLETED.canBecome(next));
            assertFalse(WorkOrder.Status.CANCELLED.canBecome(next));
        }
    }

    private static SparePart part(int stock, int minimum, long averageCost) {
        return new SparePart(null, "", "", "", stock, minimum, averageCost, null, null);
    }

    @Test
    @DisplayName("MNT-08, MNT-09: the average cost, and when the stock is low")
    void spareParts() {
        assertEquals(1_500, part(10, 0, 1_000).averageCostAfterPurchase(10, 2_000));
        assertEquals(700, part(0, 0, 9_999).averageCostAfterPurchase(3, 700));
        assertEquals(1_333, part(2, 0, 1_000).averageCostAfterPurchase(1, 2_000));
        assertFalse(part(10, 5, 0).fallsBelowMinimum(5));
        assertTrue(part(10, 5, 0).fallsBelowMinimum(6));
        // already low: said before
        assertFalse(part(4, 5, 0).fallsBelowMinimum(1));
    }
}
