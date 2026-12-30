package com.roysitumorang.busify.sanitizers;

import com.roysitumorang.busify.models.SparePart;
import com.roysitumorang.busify.models.SparePartMovement;
import com.roysitumorang.busify.router.RequestBody;

/** Reads the bodies of the spare part routes. */
public final class SparePartSanitizer {
    private static final int MAXIMUM_QUANTITY = 1_000_000;

    private SparePartSanitizer() {
    }

    public static SparePart.Input sparePart(RequestBody body) {
        SparePart.Input input = new SparePart.Input(
                body.text("sku", 50),
                body.text("name", 100),
                body.text("unit", 20),
                body.integer("minimum_quantity", 0, MAXIMUM_QUANTITY));
        body.finish();
        return input;
    }

    public static SparePartMovement.Input movement(RequestBody body) {
        SparePartMovement.Type type = body.choice("movement_type", SparePartMovement.Type.class);
        boolean isPurchase = type == SparePartMovement.Type.PURCHASE;
        body.require(
                type == null || isPurchase || type == SparePartMovement.Type.ADJUSTMENT,
                "movement_type",
                "must be purchase or adjustment; work orders make the others");
        SparePartMovement.Input input = new SparePartMovement.Input(
                type,
                body.integer("quantity", isPurchase ? 1 : -MAXIMUM_QUANTITY, MAXIMUM_QUANTITY),
                isPurchase ? body.number("unit_cost", 0, 1_000_000_000) : 0,
                null,
                isPurchase ? body.optionalText("note", 500) : body.text("note", 500));
        body.require(isPurchase || input.quantity() != 0, "quantity", "must not be 0");
        body.finish();
        return input;
    }
}
