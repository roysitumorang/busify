package com.roysitumorang.busify.models;

import java.util.ArrayList;
import java.util.List;

/**
 * The seats of a bus type. Rows count from the front, letters from the left:
 *
 * <pre>
 * 2 left, 2 right, 3 rows, 5 in the back row, 3D taken out:
 *   1A 1B    1C 1D
 *   2A 2B    2C 2D
 *   3A 3B    3C
 *   4A 4B 4C 4D 4E
 * </pre>
 */
public record SeatPlan(int rowCount, int leftSeats, int rightSeats, int backRowSeats, List<String> removedSeats) {

    /** Every seat for sale, front to back and left to right. */
    public List<String> seatNumbers() {
        List<String> seats = new ArrayList<>();
        for (int row = 1; row <= rowCount; row++) {
            addRow(seats, row, leftSeats + rightSeats);
        }
        addRow(seats, rowCount + 1, backRowSeats);
        seats.removeAll(removedSeats);
        return seats;
    }

    /** The seats in {@code removedSeats} that the plan doesn't have, for the error message. */
    public List<String> unknownRemovedSeats() {
        List<String> all = new SeatPlan(rowCount, leftSeats, rightSeats, backRowSeats, List.of()).seatNumbers();
        return removedSeats.stream().filter(seat -> !all.contains(seat)).toList();
    }

    private static void addRow(List<String> seats, int row, int seatCount) {
        for (int index = 0; index < seatCount; index++) {
            seats.add(row + String.valueOf((char) ('A' + index)));
        }
    }
}
