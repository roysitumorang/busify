package com.roysitumorang.busify.models;

/** What a user may do. Each route lists its roles; docs/specs/01-users.md has the table. */
public enum Role implements TextValue {
    /** Everything, including users, settings, routes and fares. */
    OWNER,
    /** Trips and bookings. */
    TICKETING,
    /** Buses, documents, work orders and spare parts. */
    MECHANIC,
    /** Employees, attendance, leaves and payroll. */
    HR,
    /** Their own trips, boarding, attendance, leaves and payslips. */
    DRIVER
}
