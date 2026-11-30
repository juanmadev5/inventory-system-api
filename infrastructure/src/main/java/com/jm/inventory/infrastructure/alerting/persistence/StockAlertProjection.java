package com.jm.inventory.infrastructure.alerting.persistence;

import java.util.UUID;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * The JPQL constructor-expression target for {@code StockAlertSpringDataRepository} - field
 * order must match the {@code select new ...(...)} argument order exactly.
 * {@code quantityOnHand} is boxed/nullable because the query's {@code left join} leaves it
 * {@code null} when no {@code StockLevel} row exists yet for the pair - the adapter, not
 * this class, decides that means zero.
 */
@Getter
@RequiredArgsConstructor
public class StockAlertProjection {

    private final UUID id;
    private final UUID productId;
    private final UUID warehouseId;
    private final Integer quantityOnHand;
    private final int reorderPoint;
    private final int reorderQuantity;
}
